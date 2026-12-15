package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takahashirinta.ncrust.lyric.LrcLine
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.components.LyricPanelEntry
import com.takahashirinta.ncrust.ui.components.LyricsPanel
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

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
) {
    val strings = LocalStrings.current
    val heightClass = LocalHeightClass.current
    if (lyrics.isEmpty()) {
        if (!isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = strings.noLyrics,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body1,
                )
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

    val positionState = positionFlow.collectAsStateWithLifecycle()
    val displayPosition = remember { mutableLongStateOf(positionState.value) }
    val anchor = remember {
        PositionAnchor().apply {
            anchorPosMs = positionState.value
            anchorNanos = System.nanoTime()
        }
    }

    val timestamps = remember(lyrics) { LongArray(lyrics.size) { lyrics[it].timeMs } }

    LaunchedEffect(Unit) {
        snapshotFlow { positionState.value }.collect { pos ->
            anchor.anchorPosMs = pos
            anchor.anchorNanos = System.nanoTime()
            // 进度条回拉或大幅跳转时立即同步显示位置，避免滞后。
            if (abs(pos - displayPosition.longValue) > 1_200L) {
                displayPosition.longValue = pos
            }
        }
    }

    LaunchedEffect(isPlaying, isVisible, timestamps) {
        if (!isPlaying || !isVisible) {
            displayPosition.longValue = positionState.value
            return@LaunchedEffect
        }
        while (true) {
            val nowMs = anchor.anchorPosMs + (System.nanoTime() - anchor.anchorNanos) / 1_000_000L
            val next = nextLineBoundaryAfter(timestamps, nowMs)
            if (next == null) {
                delay(500)
                continue
            }
            val waitMs = next - nowMs
            if (waitMs > 0) delay(waitMs.coerceAtMost(1_000L))
            val extrapolated = anchor.anchorPosMs + (System.nanoTime() - anchor.anchorNanos) / 1_000_000L
            if (extrapolated >= next && extrapolated > displayPosition.longValue) {
                displayPosition.longValue = extrapolated
            }
        }
    }

    val typeSpec = NcrustTypographyTokens.lyricSpec(heightClass)
    LyricsPanel(
        lines = panelLines,
        positionMs = displayPosition.longValue,
        onSeek = { ms ->
            anchor.anchorPosMs = ms
            anchor.anchorNanos = System.nanoTime()
            displayPosition.longValue = ms
            onSeekToMs(ms)
        },
        emptyText = strings.noLyrics,
        primaryFontSize = typeSpec.primarySize,
        primaryLineHeight = typeSpec.primaryLineHeight,
        translationFontSize = typeSpec.translationSize,
        translationLineHeight = typeSpec.translationLineHeight,
        enabled = enabled,
        isVisible = isVisible,
        forcedScrollTrigger = forcedLocateTrigger,
        onUserScrolled = onUserScrolled,
        modifier = Modifier.fillMaxSize(),
    )
}

private class PositionAnchor {
    var anchorPosMs: Long = 0L
    var anchorNanos: Long = 0L
}

private fun nextLineBoundaryAfter(timestamps: LongArray, positionMillis: Long): Long? {
    if (timestamps.isEmpty() || positionMillis >= timestamps.last()) return null
    var lo = 0
    var hi = timestamps.size - 1
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (timestamps[mid] <= positionMillis) lo = mid + 1 else hi = mid
    }
    return timestamps[lo]
}
