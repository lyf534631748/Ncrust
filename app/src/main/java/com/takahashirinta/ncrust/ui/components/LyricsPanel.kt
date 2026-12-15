package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Immutable
data class LyricPanelEntry(
    val timeMs: Long,
    val primary: String,
    val translation: String? = null,
)

/**
 * 纯 Compose 自研左对齐双语大字歌词面板。
 *
 * 特性：
 * - 左对齐大字 + 双语译文，字号随 HeightClass 三档自适应；
 * - 黄金分割位（约 34% 处）自动平滑滚动居中；
 * - 用户手动滑动后暂停自动跟随 5 秒，结束后恢复跟随；
 * - 点击任意歌词行即时触发 seek 并立即重置跟随锚点；
 * - 上下边缘使用离屏 DstIn Alpha 遮罩淡出，可在模糊封面背景上自然透明渐隐。
 */
@Composable
fun LyricsPanel(
    lines: List<LyricPanelEntry>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    emptyText: String,
    primaryFontSize: TextUnit,
    primaryLineHeight: TextUnit,
    translationFontSize: TextUnit,
    translationLineHeight: TextUnit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isVisible: Boolean = true,
    forcedScrollTrigger: Int = 0,
    onUserScrolled: () -> Unit = {},
    edgeFadeHeight: Dp = 64.dp,
) {
    if (lines.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = NcrustSpacing.Xxl),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = emptyText,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body1,
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val onUserScrolledLatest by rememberUpdatedState(onUserScrolled)

    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var userScrollUntilMs by remember { mutableLongStateOf(0L) }
    var isUserDragging by remember { mutableStateOf(false) }
    var forceScrollSeq by remember { mutableIntStateOf(0) }

    val activeIndex = remember(lines, positionMs) {
        findActiveLyricIndex(lines, positionMs)
    }

    // 监听用户手动拖拽：拖拽期间及结束后 5 秒内暂停自动滚动跟随。
    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isUserDragging = true
                    userScrollUntilMs = System.currentTimeMillis() + MANUAL_SCROLL_PAUSE_MS
                    onUserScrolledLatest()
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    isUserDragging = false
                    userScrollUntilMs = System.currentTimeMillis() + MANUAL_SCROLL_PAUSE_MS
                }
            }
        }
    }

    // 切歌时立刻复位顶部并解除手滑暂停。
    LaunchedEffect(lines) {
        userScrollUntilMs = 0L
        isUserDragging = false
        listState.scrollToItem(0, 0)
    }

    // 播放器从折叠态拉起或外部显式请求定位时，清除手滑暂停并立即定位到当前高亮行。
    LaunchedEffect(forcedScrollTrigger) {
        if (forcedScrollTrigger <= 0) return@LaunchedEffect
        userScrollUntilMs = 0L
        isUserDragging = false
        if (activeIndex >= 0 && viewportHeightPx > 0) {
            val anchorOffset = -(viewportHeightPx * GOLDEN_ANCHOR_RATIO).roundToInt()
            runCatching { listState.scrollToItem(index = activeIndex, scrollOffset = anchorOffset) }
        } else {
            forceScrollSeq++
        }
    }

    // 当前高亮行变化或点击强制定位时，将目标行滚动到黄金分割位（距顶约 34%）。
    LaunchedEffect(activeIndex, viewportHeightPx, isVisible, forceScrollSeq) {
        if (!isVisible || activeIndex < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (isUserDragging || now < userScrollUntilMs) {
            val waitMs = (userScrollUntilMs - now).coerceAtLeast(0L)
            if (waitMs > 0L) delay(waitMs)
            if (isUserDragging || System.currentTimeMillis() < userScrollUntilMs) return@LaunchedEffect
        }
        val anchorOffset = -(viewportHeightPx * GOLDEN_ANCHOR_RATIO).roundToInt()
        runCatching {
            listState.animateScrollToItem(index = activeIndex, scrollOffset = anchorOffset)
        }
    }

    val verticalPaddingDp = with(density) {
        if (viewportHeightPx > 0) (viewportHeightPx * GOLDEN_ANCHOR_RATIO).toDp() else 120.dp
    }

    val onSurface = MiuixTheme.colorScheme.onSurface
    val primaryColor = MiuixTheme.colorScheme.primary
    val secondaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height }
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val h = size.height
                if (h > 1f) {
                    val fadeFraction = (edgeFadeHeight.toPx() / h).coerceIn(0.01f, 0.28f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            fadeFraction to Color.Black,
                            (1f - fadeFraction) to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = enabled,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = NcrustSpacing.Lg,
                end = NcrustSpacing.Lg,
                top = verticalPaddingDp,
                bottom = verticalPaddingDp,
            ),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Xl),
        ) {
            itemsIndexed(
                items = lines,
                key = { index, item -> "${index}_${item.timeMs}" },
            ) { index, entry ->
                val isCurrent = index == activeIndex
                val isPast = activeIndex >= 0 && index < activeIndex
                val targetAlpha = when {
                    isCurrent -> 1f
                    isPast -> NcrustAlpha.Muted
                    else -> NcrustAlpha.Secondary
                }
                val targetScale = if (isCurrent) 1.0f else 0.94f

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NcrustRadius.Md))
                        .clickable(
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            userScrollUntilMs = 0L
                            isUserDragging = false
                            forceScrollSeq++
                            onSeek(entry.timeMs)
                            if (viewportHeightPx > 0) {
                                val anchorOffset = -(viewportHeightPx * GOLDEN_ANCHOR_RATIO).roundToInt()
                                scope.launch {
                                    runCatching {
                                        listState.animateScrollToItem(index, anchorOffset)
                                    }
                                }
                            }
                        }
                        .padding(vertical = NcrustSpacing.Xs)
                        .graphicsLayer {
                            alpha = targetAlpha
                            scaleX = targetScale
                            scaleY = targetScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
                ) {
                    Text(
                        text = entry.primary,
                        color = onSurface,
                        fontSize = primaryFontSize,
                        lineHeight = primaryLineHeight,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    )
                    if (!entry.translation.isNullOrBlank()) {
                        Spacer(Modifier.height(NcrustSpacing.Xs))
                        Text(
                            text = entry.translation,
                            color = if (isCurrent) primaryColor else secondaryColor,
                            fontSize = translationFontSize,
                            lineHeight = translationLineHeight,
                            fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

private fun findActiveLyricIndex(lines: List<LyricPanelEntry>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var result = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            result = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return result
}

private const val MANUAL_SCROLL_PAUSE_MS = 5_000L
private const val GOLDEN_ANCHOR_RATIO = 0.34f
