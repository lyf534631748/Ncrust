package com.takahashirinta.ncrust.player

import androidx.media3.common.PlaybackException

/**
 * 单曲加载/播放失败后的重试与超时自动切歌策略（纯逻辑，可独立 JVM 单测）。
 *
 * 设计要点：
 * - 同时受「最大重试次数 ([maxRetries])」与「总耗时预算 ([maxElapsedMs])」双阈值约束，
 *   任意一项触发即返回 [RetryDecision.GiveUpAndSkip]，由上层自动切换下一首；
 * - 区分「网络/IO 抖动 ([FailureKind.NETWORK_OR_IO])」与「解码/音轨故障 ([FailureKind.DECODER_OR_FORMAT])」：
 *   - 网络抖动先在同音质退避重试（重新取链绕过失效 CDN URL），末次重试再尝试降一档；
 *   - 解码/AudioSink 故障立即沿音质阶梯降档，到 standard 仍失败直接跳歌；
 * - 歌曲真正进入健康播放态后调用 [onPlaybackHealthy] 重置计数，避免播放数分钟后的偶发断网直接放弃。
 */
class PlaybackRetryPolicy(
    val maxRetries: Int = DEFAULT_MAX_RETRIES,
    val maxElapsedMs: Long = DEFAULT_MAX_ELAPSED_MS,
    val baseBackoffMs: Long = DEFAULT_BASE_BACKOFF_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    enum class FailureKind {
        NETWORK_OR_IO,
        DECODER_OR_FORMAT,
    }

    enum class SkipReason {
        MAX_RETRIES_EXCEEDED,
        TIMEOUT_EXCEEDED,
        NO_LOWER_QUALITY,
    }

    sealed interface RetryDecision {
        data class Retry(
            val nextLevel: String,
            val delayMs: Long,
            val attemptNumber: Int,
            val evictCache: Boolean,
        ) : RetryDecision

        data class GiveUpAndSkip(val reason: SkipReason) : RetryDecision
    }

    private var activeSongId: Long = -1L
    private var startedAtMs: Long = 0L
    private var retryCount: Int = 0
    private var lastAttemptedLevel: String = ""

    /** 用户/队列开始加载一首新歌时调用，开启全新重试次数与耗时窗口。 */
    @Synchronized
    fun beginSong(songId: Long, initialLevel: String) {
        activeSongId = songId
        startedAtMs = clockMs()
        retryCount = 0
        lastAttemptedLevel = initialLevel
    }

    /** 歌曲进入稳定可播状态（非缓冲且正在播放）时重置状态。 */
    @Synchronized
    fun onPlaybackHealthy(songId: Long) {
        if (songId == activeSongId) {
            retryCount = 0
            startedAtMs = clockMs()
        }
    }

    /** 清除当前追踪态（如主动停止播放）。 */
    @Synchronized
    fun reset() {
        activeSongId = -1L
        startedAtMs = 0L
        retryCount = 0
        lastAttemptedLevel = ""
    }

    @Synchronized
    fun currentRetryCount(songId: Long): Int = if (songId == activeSongId) retryCount else 0

    /**
     * 记录一次加载/播放失败并给出下一步动作：继续重试（附目标音质与退避时延）或放弃并自动切歌。
     */
    @Synchronized
    fun onFailure(songId: Long, level: String, kind: FailureKind): RetryDecision {
        val now = clockMs()
        if (songId != activeSongId) {
            activeSongId = songId
            startedAtMs = now
            retryCount = 0
            lastAttemptedLevel = level
        }

        val elapsed = (now - startedAtMs).coerceAtLeast(0L)
        if (elapsed >= maxElapsedMs) {
            return RetryDecision.GiveUpAndSkip(SkipReason.TIMEOUT_EXCEEDED)
        }
        if (retryCount >= maxRetries) {
            return RetryDecision.GiveUpAndSkip(SkipReason.MAX_RETRIES_EXCEEDED)
        }

        val effectiveLevel = level.ifBlank { lastAttemptedLevel.ifBlank { "lossless" } }
        val nextLevel = when (kind) {
            FailureKind.DECODER_OR_FORMAT -> {
                nextLowerQuality(effectiveLevel)
                    ?: return RetryDecision.GiveUpAndSkip(SkipReason.NO_LOWER_QUALITY)
            }
            FailureKind.NETWORK_OR_IO -> {
                // 前两次在同档重取新直链应对 CDN/网络瞬断；最后一次尝试降一档规避单档位坏节点。
                if (retryCount >= maxRetries - 1) {
                    nextLowerQuality(effectiveLevel) ?: effectiveLevel
                } else {
                    effectiveLevel
                }
            }
        }

        val delayMs = when (kind) {
            FailureKind.DECODER_OR_FORMAT -> 0L
            FailureKind.NETWORK_OR_IO -> baseBackoffMs * (retryCount + 1)
        }

        if (elapsed + delayMs >= maxElapsedMs) {
            return RetryDecision.GiveUpAndSkip(SkipReason.TIMEOUT_EXCEEDED)
        }

        retryCount++
        lastAttemptedLevel = nextLevel
        return RetryDecision.Retry(
            nextLevel = nextLevel,
            delayMs = delayMs,
            attemptNumber = retryCount,
            evictCache = true,
        )
    }

    companion object {
        const val DEFAULT_MAX_RETRIES = 3
        const val DEFAULT_MAX_ELAPSED_MS = 15_000L
        const val DEFAULT_BASE_BACKOFF_MS = 600L
        const val DEFAULT_LOAD_STALL_TIMEOUT_MS = 10_000L
        const val MAX_CONSECUTIVE_AUTO_SKIPS = 8

        val QUALITY_RETRY_LADDER = listOf(
            "dolby",
            "jyeffect",
            "hires",
            "lossless",
            "exhigh",
            "higher",
            "standard",
        )

        fun nextLowerQuality(level: String): String? {
            val idx = QUALITY_RETRY_LADDER.indexOf(level)
            return when {
                idx in 0 until QUALITY_RETRY_LADDER.lastIndex -> QUALITY_RETRY_LADDER[idx + 1]
                idx < 0 -> "lossless"
                else -> null
            }
        }

        /** 将 ExoPlayer 错误码分类为「解码/格式故障」或「网络/IO 故障」。 */
        fun classifyExoErrorCode(errorCode: Int): FailureKind = when (errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> FailureKind.DECODER_OR_FORMAT
            else -> FailureKind.NETWORK_OR_IO
        }
    }
}
