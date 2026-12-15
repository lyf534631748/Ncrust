package com.takahashirinta.ncrust.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRetryPolicyTest {

    @Test
    fun networkFailureRetriesUpToMaxRetriesThenAutoSkips() {
        var now = 1_000L
        val policy = PlaybackRetryPolicy(
            maxRetries = 3,
            maxElapsedMs = 15_000L,
            baseBackoffMs = 600L,
            clockMs = { now },
        )
        policy.beginSong(songId = 100L, initialLevel = "lossless")

        val r1 = policy.onFailure(100L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.Retry(
                nextLevel = "lossless",
                delayMs = 600L,
                attemptNumber = 1,
                evictCache = true,
            ),
            r1,
        )

        now += 1_000L
        val r2 = policy.onFailure(100L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.Retry(
                nextLevel = "lossless",
                delayMs = 1_200L,
                attemptNumber = 2,
                evictCache = true,
            ),
            r2,
        )

        // 最后一次网络重试也不能把网络故障当成音质不受支持。
        now += 1_500L
        val r3 = policy.onFailure(100L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.Retry(
                nextLevel = "lossless",
                delayMs = 1_800L,
                attemptNumber = 3,
                evictCache = true,
            ),
            r3,
        )

        // 第 4 次失败超过最大重试次数，立即放弃并自动切下一首。
        now += 2_000L
        val skip = policy.onFailure(100L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.GiveUpAndSkip(PlaybackRetryPolicy.SkipReason.MAX_RETRIES_EXCEEDED),
            skip,
        )
    }

    @Test
    fun exceedingElapsedTimeBudgetAutoSkipsBeforeMaxRetries() {
        var now = 0L
        val policy = PlaybackRetryPolicy(
            maxRetries = 5,
            maxElapsedMs = 10_000L,
            baseBackoffMs = 600L,
            clockMs = { now },
        )
        policy.beginSong(songId = 200L, initialLevel = "higher")

        now = 9_600L
        // 9600 + 600 > 10000，已触达超时预算，直接自动切下一首。
        val decision = policy.onFailure(200L, "higher", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.GiveUpAndSkip(PlaybackRetryPolicy.SkipReason.TIMEOUT_EXCEEDED),
            decision,
        )
    }

    @Test
    fun decoderErrorDowngradesImmediatelyAndSkipsAtStandard() {
        val policy = PlaybackRetryPolicy(maxRetries = 3, maxElapsedMs = 15_000L, clockMs = { 0L })
        policy.beginSong(songId = 300L, initialLevel = "higher")

        val down = policy.onFailure(300L, "higher", PlaybackRetryPolicy.FailureKind.DECODER_OR_FORMAT)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.Retry(
                nextLevel = "standard",
                delayMs = 0L,
                attemptNumber = 1,
                evictCache = true,
            ),
            down,
        )

        val skip = policy.onFailure(300L, "standard", PlaybackRetryPolicy.FailureKind.DECODER_OR_FORMAT)
        assertEquals(
            PlaybackRetryPolicy.RetryDecision.GiveUpAndSkip(PlaybackRetryPolicy.SkipReason.NO_LOWER_QUALITY),
            skip,
        )
    }

    @Test
    fun healthyPlaybackResetsRetryBudgetAndExoClassifierSeparatesKinds() {
        var now = 0L
        val policy = PlaybackRetryPolicy(maxRetries = 2, maxElapsedMs = 10_000L, clockMs = { now })
        policy.beginSong(400L, "lossless")
        assertTrue(policy.onFailure(400L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO) is PlaybackRetryPolicy.RetryDecision.Retry)
        assertEquals(1, policy.currentRetryCount(400L))

        now = 60_000L
        policy.onPlaybackHealthy(400L)
        assertEquals(0, policy.currentRetryCount(400L))
        // 播放 1 分钟后再偶发断网，重新拥有完整重试与时长窗口。
        assertTrue(policy.onFailure(400L, "lossless", PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO) is PlaybackRetryPolicy.RetryDecision.Retry)

        assertEquals(
            PlaybackRetryPolicy.FailureKind.DECODER_OR_FORMAT,
            PlaybackRetryPolicy.classifyExoErrorCode(PlaybackException.ERROR_CODE_DECODING_FAILED),
        )
        assertEquals(
            PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO,
            PlaybackRetryPolicy.classifyExoErrorCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT),
        )
    }
}
