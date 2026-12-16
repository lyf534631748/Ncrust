package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.takahashirinta.ncrust.lyric.LrcLine
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.components.LyricPanelEntry
import com.takahashirinta.ncrust.ui.components.LyricsPanel
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌词面板播放器侧适配层，渲染委托给纯 Compose 的 [LyricsPanel]。
 *
 * - 位置外推：Service 侧按 2Hz 广播位置，这里从最近真实采样锚点做线性外推，
 *   但仅在「下一行时间戳」到来时按需唤醒并写入 displayPosition，静态期间零空转。
 * - tap-to-seek：点击任意歌词行立即更新本地锚点并回调播放器 seek。
 */
@Composable
fun LyricsView(
    lyrics: List<LrcLine>,
    translatedLyrics: List<LrcLine> = emptyList(),
    showTranslation: Boolean = true,
    positionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    isVisible: Boolean,
    forcedLocateTrigger: Int = 0,
    onSeekToMs: (Long) -> Unit,
    enabled: Boolean = true,
    onUserScrolled: () -> Unit = {},
    isLoading: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    if (!isVisible) return
    val strings = LocalStrings.current
    val heightClass = LocalHeightClass.current
    if (lyrics.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm)) {
                Text(
                    text = when {
                        isLoading -> strings.loading
                        onRetry != null -> strings.loadFailed(null)
                        else -> strings.noLyrics
                    },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body1,
                )
                if (!isLoading && onRetry != null) {
                    TextButton(strings.retry, onClick = onRetry, enabled = enabled)
                }
            }
        }
        return
    }

    val panelLines = remember(lyrics, translatedLyrics, showTranslation) {
        val tMap = if (showTranslation) translatedLyrics.associateBy { it.timeMs } else emptyMap()
        lyrics.map { line ->
            LyricPanelEntry(
                timeMs = line.timeMs,
                primary = line.text,
                translation = tMap[line.timeMs]?.text,
            )
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val displayPosition = remember(positionFlow, lyrics) { mutableLongStateOf(positionFlow.value) }
    val pendingSeek = remember(positionFlow, lyrics) { MutableStateFlow<LyricPositionSeek?>(null) }
    val timestamps = remember(lyrics) { LongArray(lyrics.size) { lyrics[it].timeMs } }

    LaunchedEffect(lifecycle, positionFlow, isPlaying, timestamps, pendingSeek) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastSample: Long? = null
            combine(positionFlow, pendingSeek) { sample, seek -> sample to seek }.collectLatest { (sample, seek) ->
                if (pendingSeek.value !== seek) return@collectLatest
                if (seek != null) {
                    // 本地 seek 和服务采样不可互作确认。等真实采样追到目标，超时才恢复跟随。
                    val wait = seek.waitForSampleMs(sample, monotonicMs())
                    if (wait > 0) delay(wait)
                    if (pendingSeek.compareAndSet(seek, null)) lastSample = null
                    // 清空待确认后让 combine 重新读取最新服务位置，不消费等候开始时的旧值。
                    return@collectLatest
                }
                val next = nextLineBoundaryAfter(timestamps, sample)
                val displayNext = nextLineBoundaryAfter(timestamps, displayPosition.longValue)
                // 普通采样落在已外推的一行之前时不回跳；暂停和实际回拉直接同步。
                if (next != displayNext && (!isPlaying || lastSample == null ||
                        sample < lastSample!! || sample >= displayPosition.longValue)
                ) {
                    displayPosition.longValue = sample
                }
                lastSample = sample
                if (!isPlaying) return@collectLatest
                val started = monotonicMs()
                var boundary = next
                while (boundary != null && boundary - sample <= POSITION_SAMPLE_GRACE_MS) {
                    val remaining = boundary - sample - (monotonicMs() - started)
                    if (remaining > 0) delay(remaining)
                    if (pendingSeek.value != null) return@collectLatest
                    if (boundary > displayPosition.longValue) displayPosition.longValue = boundary
                    boundary = nextLineBoundaryAfter(timestamps, boundary)
                }
            }
        }
    }

    val typeSpec = NcrustTypographyTokens.lyricSpec(heightClass)
    LyricsPanel(
        lines = panelLines,
        positionMs = displayPosition.longValue,
        onSeek = { ms ->
            displayPosition.longValue = ms
            pendingSeek.value = LyricPositionSeek(ms, monotonicMs())
            onSeekToMs(ms)
        },
        emptyText = strings.noLyrics,
        primaryFontSize = typeSpec.primarySize,
        primaryLineHeight = typeSpec.primaryLineHeight,
        translationFontSize = typeSpec.translationSize,
        translationLineHeight = typeSpec.translationLineHeight,
        enabled = enabled,
        forcedScrollTrigger = forcedLocateTrigger,
        onUserScrolled = onUserScrolled,
        modifier = Modifier.fillMaxSize(),
    )
}

// 超过正常 500 ms 采样间隔后不继续预测，例如音频缓冲或输出暂停。
private const val POSITION_SAMPLE_GRACE_MS = 850L
private const val SEEK_SAMPLE_TIMEOUT_MS = 1_000L

private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

internal class LyricPositionSeek(private val targetMs: Long, private val startedAtMs: Long) {
    fun waitForSampleMs(sampleMs: Long, nowMs: Long): Long {
        val elapsedMs = (nowMs - startedAtMs).coerceAtLeast(0L)
        // 确认样本必须已到目标，且不能比发起 seek 后实际可能播放的进度更远。
        if (sampleMs - targetMs in 0L..elapsedMs) return 0L
        return (SEEK_SAMPLE_TIMEOUT_MS - elapsedMs).coerceAtLeast(0L)
    }
}

internal fun nextLineBoundaryAfter(timestamps: LongArray, positionMillis: Long): Long? {
    if (timestamps.isEmpty() || positionMillis >= timestamps.last()) return null
    var lo = 0
    var hi = timestamps.size - 1
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (timestamps[mid] <= positionMillis) lo = mid + 1 else hi = mid
    }
    return timestamps[lo]
}
