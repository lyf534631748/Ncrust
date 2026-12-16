package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.formatDuration
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.pow

@Immutable
data class LyricPanelEntry(
    val timeMs: Long,
    val primary: String,
    val translation: String? = null,
)

/** 自然跟手滚动；释放时吸附到中线所预览的行。播放位置由调用方按需推进。 */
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
    edgeFadeHeight: Dp = 56.dp,
) {
    if (!isVisible) {
        Box(modifier.fillMaxSize())
        return
    }
    if (lines.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize().padding(horizontal = NcrustSpacing.Xxl),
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

    // 显式定位重置列表状态，同时结束旧列表上的触摸滚动事务。
    val listState = key(lines, forcedScrollTrigger) { rememberLazyListState() }
    val canInteract = enabled
    val scrub = remember(listState) { LyricsScrub() }
    val positionLatest by rememberUpdatedState(positionMs)
    val onSeekLatest by rememberUpdatedState(onSeek)
    val onUserScrolledLatest by rememberUpdatedState(onUserScrolled)
    val motion = LocalMotion.current
    val motionLatest by rememberUpdatedState(motion)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var positioned by remember(scrub, viewport) { mutableStateOf(false) }

    val playbackIndex by remember(lines) {
        derivedStateOf(structuralEqualityPolicy()) { findActiveLyricIndex(lines, positionLatest) }
    }
    val scrubIndex by remember(scrub, listState) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (scrub.drag == null) -1 else listState.layoutInfo.closestLyricIndex()
        }
    }
    val currentIndex = scrub.seek?.index ?: playbackIndex
    val focusIndex = scrubIndex.takeIf { it >= 0 } ?: currentIndex
    val visualFocus = key(scrub) {
        animateFloatAsState(
            targetValue = focusIndex.toFloat(),
            animationSpec = motion.tween(MotionTransition.ItemPlacement),
            label = "Lyric scale focus",
        )
    }

    fun seekToLine(index: Int) {
        // 等调用方回报目标，避免 seek 后旧播放帧先把列表拉回原行。
        scrub.seek = LyricSeek(index)
        onSeekLatest(lines[index].timeMs)
    }

    LaunchedEffect(scrub, canInteract) {
        if (!canInteract) {
            if (scrub.drag != null) scrub.endDrag()
            return@LaunchedEffect
        }
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    scrub.drag = interaction
                    onUserScrolledLatest()
                }
                is DragInteraction.Stop -> if (scrub.drag === interaction.start) {
                    val target = listState.layoutInfo.closestLyricIndex()
                    val current = scrub.seek?.index ?: playbackIndex
                    // 消费本次释放，再走回调；Cancel、旧 Stop 和程序滚动都不提交 seek。
                    scrub.endDrag()
                    if (target in lines.indices && lines[target].timeMs != lines.getOrNull(current)?.timeMs) {
                        seekToLine(target)
                    }
                }
                is DragInteraction.Cancel -> if (scrub.drag === interaction.start) {
                    scrub.endDrag()
                }
            }
        }
    }

    val seek = scrub.seek
    LaunchedEffect(scrub, seek) {
        if (seek == null) return@LaunchedEffect
        withTimeoutOrNull(SEEK_FEEDBACK_TIMEOUT_MS) {
            val targetTime = lines[seek.index].timeMs
            snapshotFlow { playbackIndex }.first { lines.getOrNull(it)?.timeMs == targetTime }
        }
        if (scrub.seek === seek) scrub.seek = null
    }

    LaunchedEffect(scrub, scrub.drag, haptic) {
        if (scrub.drag == null) return@LaunchedEffect
        var previous = -1
        snapshotFlow { scrubIndex }.collect { index ->
            if (index >= 0 && previous >= 0 && index != previous) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            previous = index
        }
    }

    // 首尾各让出半屏，任何真实行高都有足够行程让它的中点到达视口中线。
    val beforePx = viewport.height / 2
    val afterPx = viewport.height - beforePx
    val beforePadding = with(density) { beforePx.toDp() }
    val afterPadding = with(density) { afterPx.toDp() }
    // 一路控制定位：切歌 / 打开 / 尺寸变化立即定位，播放跨行或松手则平滑定位。
    val textMetrics = listOf(primaryFontSize, primaryLineHeight, translationFontSize, translationLineHeight)
    LaunchedEffect(scrub, viewport, density, textMetrics) {
        if (viewport.height <= 0) return@LaunchedEffect
        // onSizeChanged 后先等使用新版 padding 的布局，避免首帧拿无 padding 的旧几何定位。
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.viewportSize == viewport && layout.beforeContentPadding == beforePx &&
                layout.afterContentPadding == afterPx && layout.visibleItemsInfo.isNotEmpty()
        }.first { it }
        var initial = true
        var settledReleaseCount = 0
        snapshotFlow {
            if (scrub.drag != null) null else LyricLocation(scrub.seek?.index ?: playbackIndex, scrub.releaseCount)
        }.collectLatest { location ->
            if (location == null) return@collectLatest
            val released = location.releaseCount != settledReleaseCount
            if (released) {
                // LazyColumn 在 Stop 后还有一次无惯性的滚动事务，别与它竞争滚动锁。
                withFrameNanos { }
            }
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            if (scrub.drag != null) return@collectLatest
            val transition = if (released) MotionTransition.GestureSettle else MotionTransition.ItemPlacement
            listState.centerLyric(location.index, animation = if (initial) null else motionLatest.tween(transition))
            settledReleaseCount = location.releaseCount
            initial = false
            positioned = true
        }
    }

    val colors = MiuixTheme.colorScheme
    val blurEffects = remember(density) {
        listOf(null, 1.25.dp, 2.75.dp, 4.5.dp).map { radius ->
            radius?.let {
                val px = with(density) { it.toPx() }
                BlurEffect(px, px, TileMode.Decal)
            }
        }
    }
    val edgeFadePx = with(density) { edgeFadeHeight.toPx() }
    Box(modifier.fillMaxSize().onSizeChanged { viewport = it }) {
        LazyColumn(
            state = listState,
            userScrollEnabled = canInteract,
            flingBehavior = LyricReleaseFling,
            overscrollEffect = null,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = NcrustSpacing.Lg,
                end = NcrustSpacing.Lg,
                top = beforePadding,
                bottom = afterPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Lg),
        ) {
            itemsIndexed(lines, key = { index, item -> "${index}_${item.timeMs}" }) { index, entry ->
                val highlight = index == focusIndex
                val baseAlpha = when {
                    highlight -> 1f
                    scrub.drag != null && index == currentIndex -> 0.72f
                    scrub.drag == null && index < currentIndex -> NcrustAlpha.Muted
                    else -> NcrustAlpha.Secondary
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NcrustRadius.Md))
                        .clickable(
                            enabled = canInteract,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { if (scrub.drag == null) seekToLine(index) }
                        .semantics { selected = highlight }
                        .padding(vertical = NcrustSpacing.Xs)
                        .graphicsLayer {
                            // 模糊仅作用在离焦的已挂载歌词行；边缘淡出随滚动在绘制阶段更新。
                            renderEffect = blurEffects.getOrNull(lyricBlurStep(index, focusIndex))
                            alpha = when {
                                !positioned -> 0f
                                highlight -> baseAlpha
                                else -> baseAlpha * listState.layoutInfo.lyricEdgeOpacity(index, edgeFadePx)
                            }
                            // 保持左缘和行中线，文字缩放不改变排版或触摸热区。
                            scaleX = 0.66f + 0.34f * 0.72f.pow(abs(index - visualFocus.value))
                            scaleY = scaleX
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
                ) {
                    // 高亮只改绘制，不改排版高度，以免换行时基准线在两行之间来回跳。
                    Text(
                        text = entry.primary,
                        color = colors.onSurface,
                        fontSize = primaryFontSize,
                        lineHeight = primaryLineHeight,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!entry.translation.isNullOrBlank()) {
                        Spacer(Modifier.height(NcrustSpacing.Xs))
                        Text(
                            text = entry.translation,
                            color = if (highlight) colors.primary else colors.onSurfaceVariantSummary,
                            fontSize = translationFontSize,
                            lineHeight = translationLineHeight,
                            fontWeight = FontWeight.Normal,
                        )
                    }
                }
            }
        }

        if (canInteract) {
            AnimatedVisibility(
                visible = scrubIndex in lines.indices,
                enter = fadeIn(motion.tween(MotionTransition.ItemEnter)),
                exit = fadeOut(motion.tween(MotionTransition.ItemExit)),
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = NcrustSpacing.Md),
            ) {
                // 消隐期间保留最后预览的时间，不重新读取列表布局或闪成 0:00。
                var lastPreview by remember { mutableIntStateOf(scrubIndex) }
                val preview = scrubIndex.takeIf { it in lines.indices } ?: lastPreview
                SideEffect { lastPreview = preview }
                lines.getOrNull(preview)?.let { entry ->
                    LyricScrubIndicator(entry.timeMs, entry.timeMs == lines.getOrNull(currentIndex)?.timeMs)
                }
            }
        }
    }
}

@Composable
private fun LyricScrubIndicator(timeMs: Long, aligned: Boolean) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(if (aligned) colors.primary.copy(alpha = 0.45f) else colors.onSurface.copy(alpha = 0.22f)),
        )
        Spacer(Modifier.width(NcrustSpacing.Sm))
        Box(
            Modifier.clip(RoundedCornerShape(NcrustRadius.Pill))
                .background(colors.surfaceContainerHigh.copy(alpha = 0.88f))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(
                text = formatDuration(timeMs),
                color = if (aligned) colors.primary else colors.onSurface,
                style = NcrustTypographyTokens.tabular(MiuixTheme.textStyles.footnote1),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

internal fun lyricBlurStep(index: Int, focusIndex: Int): Int = abs(index - focusIndex).coerceAtMost(3)

private fun LazyListLayoutInfo.lyricEdgeOpacity(index: Int, fadePx: Float): Float {
    if (fadePx <= 0f) return 1f
    val item = visibleItemsInfo.firstOrNull { it.index == index } ?: return 0f
    val center = item.offset + item.size / 2f
    val distance = minOf(center - viewportStartOffset, viewportEndOffset - center)
    val fade = minOf(fadePx, (viewportEndOffset - viewportStartOffset) * 0.24f)
    return if (fade > 0f) (distance / fade).coerceIn(0f, 1f) else 1f
}

private class LyricsScrub {
    var drag by mutableStateOf<DragInteraction.Start?>(null)
    var seek by mutableStateOf<LyricSeek?>(null)
    var releaseCount by mutableIntStateOf(0)
        private set

    fun endDrag() {
        drag = null
        // 极短手势的 Start/Stop 可能落在一个快照内；同一行也要显式再吸附一次。
        releaseCount++
    }
}

private class LyricSeek(val index: Int)
private data class LyricLocation(val index: Int, val releaseCount: Int)

private const val SEEK_FEEDBACK_TIMEOUT_MS = 1_000L

// 释放时只吸附到用户最后预览的行，速度再大也不让自由惯性改写选择或把速度传给父层。
private object LyricReleaseFling : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float = 0f
}

private val LazyListLayoutInfo.viewportCenter: Float
    get() = (viewportStartOffset + viewportEndOffset) / 2f

private fun LazyListLayoutInfo.closestLyricIndex(): Int {
    val center = viewportCenter
    return visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - center) }?.index ?: -1
}

private suspend fun LazyListState.centerLyric(index: Int, animation: AnimationSpec<Float>?) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
        // 远处目标先进入视口，精确居中用实际行高，不串联另一段默认弹簧动画。
        scrollToItem(index)
    }
    val layout = layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val delta = item.offset + item.size / 2f - layout.viewportCenter
    if (abs(delta) <= 0.5f) return
    if (animation == null) scrollBy(delta) else animateScrollBy(delta, animation)
}

private fun findActiveLyricIndex(lines: List<LyricPanelEntry>, positionMs: Long): Int {
    var lo = 0
    var hi = lines.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs) lo = mid + 1 else hi = mid - 1
    }
    return hi.coerceAtLeast(0)
}
