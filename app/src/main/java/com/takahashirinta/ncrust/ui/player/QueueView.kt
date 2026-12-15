package com.takahashirinta.ncrust.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI

/**
 * 播放队列面板 —— 三区视图（过去播放 / 现在播放 / 将要播放）。
 *
 * - 拖拽排序仅限「将要播放」区（手指碰到右侧拖拽把手即开始拖动，无需长按），
 *   INFINITY（FM）模式下整个队列只读；
 * - 拖动过程被拖行 1:1 跟随手指，中间行使用临界阻尼弹簧让位，手指抬起后落位提交；
 * - 上下边缘使用离屏 DstIn Alpha 淡出，可在模糊封面背景上自然过渡。
 */
@Composable
fun QueueView(
    queue: List<SongItem>,
    currentIndex: Int,
    playMode: Int = QueueModes.CYCLE,
    isActive: Boolean = false,
    interactive: Boolean = true,
    queueHeaderHeightPx: Float = 0f,
    onPlayIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onMove: (Int, Int) -> Unit = { _, _ -> },
) {
    val strings = LocalStrings.current
    val infinityActive = playMode == QueueModes.INFINITY

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var draggingQueueIndex by remember { mutableIntStateOf(-1) }
    var dragTargetQueueIndex by remember { mutableIntStateOf(-1) }
    var overlayVisible by remember { mutableStateOf(false) }
    var draggedSongSnapshot by remember { mutableStateOf<SongItem?>(null) }
    var hiddenQueueIndex by remember { mutableIntStateOf(-1) }
    var overlayTop by remember { mutableFloatStateOf(0f) }
    var slotOffset0 by remember { mutableFloatStateOf(0f) }
    var downY by remember { mutableFloatStateOf(0f) }
    var scrollDelta by remember { mutableFloatStateOf(0f) }
    var draggedRowHeight by remember { mutableFloatStateOf(0f) }
    var autoScrollDir by remember { mutableFloatStateOf(0f) }
    val dragScrollScope = rememberCoroutineScope()
    var dragScrollJob by remember { mutableStateOf<Job?>(null) }
    val dragSettleScope = rememberCoroutineScope()

    val rows = remember(queue, currentIndex, infinityActive) {
        buildQueueRows(queue, currentIndex, infinityActive)
    }

    if (rows.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = strings.emptyQueue,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body1,
            )
        }
        return
    }

    val nowVisualRow = rows.indexOfFirst { it.kind == RowKind.NOW_HEAD }
    val nowSongVisualRow = (nowVisualRow + 1).takeIf { it < rows.size } ?: nowVisualRow

    fun centerScrollOffset(target: Int): Int {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return 0
        val desired = ((info.viewportEndOffset - item.size - queueHeaderHeightPx) / 2f)
            .toInt().coerceAtLeast(0)
        return -desired
    }

    val wasQueueOpen = remember { mutableStateOf(false) }
    LaunchedEffect(isActive, currentIndex, nowVisualRow) {
        if (!isActive) {
            wasQueueOpen.value = false
            return@LaunchedEffect
        }
        val target = nowSongVisualRow.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (!wasQueueOpen.value) {
            snapshotFlow { listState.layoutInfo.viewportEndOffset }.first { it > 0 }
            listState.scrollToItem(target)
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.index == target } }
                .first { it }
            listState.scrollToItem(target, scrollOffset = centerScrollOffset(target))
        } else {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == target }
            if (item != null) {
                listState.animateScrollToItem(target, scrollOffset = centerScrollOffset(target))
            } else {
                listState.animateScrollToItem(target)
                snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.index == target } }
                    .first { it }
                listState.animateScrollToItem(target, scrollOffset = centerScrollOffset(target))
            }
        }
        wasQueueOpen.value = true
    }

    val rowsRef by rememberUpdatedState(rows)
    val currentIndexRef by rememberUpdatedState(currentIndex)
    val infinityActiveRef by rememberUpdatedState(infinityActive)
    val queueRef by rememberUpdatedState(queue)
    val dragGesturesModifier = Modifier.pointerInput(interactive) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!interactive) return@awaitEachGesture
            val rowsNow = rowsRef
            val idxNow = currentIndexRef
            val targetVisual = itemIndexAt(listState, down.position.y) ?: return@awaitEachGesture
            val row = rowsNow.getOrNull(targetVisual) ?: return@awaitEachGesture
            val qi = row.queueIndex
            if (qi <= idxNow || infinityActiveRef) return@awaitEachGesture

            val pad = with(density) { NcrustSpacing.Lg.toPx() }
            val spacer = with(density) { NcrustSpacing.Lg.toPx() }
            val removeW = with(density) { NcrustSize.MinTouchTarget.toPx() }
            val handleW = with(density) { 36.dp.toPx() }
            val handleLeft = size.width - pad - spacer - removeW - handleW
            val handleRight = size.width - pad - spacer - removeW
            if (down.position.x !in handleLeft..handleRight) return@awaitEachGesture

            val hitInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetVisual }
            draggingQueueIndex = qi
            dragTargetQueueIndex = qi
            overlayVisible = true
            draggedSongSnapshot = queueRef.getOrNull(qi)
            hiddenQueueIndex = qi
            slotOffset0 = hitInfo?.offset?.toFloat() ?: down.position.y
            draggedRowHeight = hitInfo?.size?.toFloat() ?: 0f
            downY = down.position.y
            scrollDelta = 0f
            overlayTop = slotOffset0
            autoScrollDir = 0f

            dragScrollJob?.cancel()
            dragScrollJob = dragScrollScope.launch {
                while (isActive) {
                    val dir = autoScrollDir
                    if (dir != 0f) {
                        val consumed = listState.scrollBy(dir * 16f)
                        if (consumed != 0f) {
                            scrollDelta += consumed
                            val center = overlayTop + draggedRowHeight / 2f
                            val tv = itemIndexAt(listState, center)
                            if (tv != null) {
                                val next = rowsRef.getOrNull(tv)
                                if (next != null && next.queueIndex > idxNow) {
                                    dragTargetQueueIndex = next.queueIndex
                                }
                            }
                        }
                    }
                    withFrameNanos { }
                }
            }

            drag(down.id) { change ->
                change.consume()
                val vh = listState.layoutInfo.viewportEndOffset.toFloat()
                val rowH = draggedRowHeight
                overlayTop = (slotOffset0 + (change.position.y - downY))
                    .coerceIn(0f, (vh - rowH).coerceAtLeast(0f))
                val center = overlayTop + rowH / 2f
                val edge = with(density) { 72.dp.toPx() }
                autoScrollDir = when {
                    center < edge -> -1f
                    center > vh - edge -> 1f
                    else -> 0f
                }
                val tv = itemIndexAt(listState, center) ?: targetVisual
                val next = rowsRef.getOrNull(tv)
                dragTargetQueueIndex = next?.queueIndex?.takeIf { it > idxNow } ?: qi
            }

            dragScrollJob?.cancel()
            dragScrollJob = null
            autoScrollDir = 0f
            val from = draggingQueueIndex
            val to = dragTargetQueueIndex
            val vh = listState.layoutInfo.viewportEndOffset.toFloat()
            if (from >= 0 && to >= 0 && from == to) {
                dragTargetQueueIndex = -1
                val startTop = overlayTop
                val slotTop = (slotOffset0 - scrollDelta)
                    .coerceIn(0f, (vh - draggedRowHeight).coerceAtLeast(0f))
                dragSettleScope.launch {
                    val anim = Animatable(startTop)
                    anim.animateTo(slotTop, dampedSpring(response = 0.18f)) {
                        overlayTop = value
                    }
                    delay(150)
                    draggingQueueIndex = -1
                    dragTargetQueueIndex = -1
                    hiddenQueueIndex = -1
                    withFrameNanos { }
                    overlayVisible = false
                    draggedSongSnapshot = null
                    overlayTop = 0f
                }
            } else if (from >= 0 && to >= 0) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val startTop = overlayTop
                val targetTop = (slotOffset0 + (to - from) * draggedRowHeight - scrollDelta)
                    .coerceIn(0f, (vh - draggedRowHeight).coerceAtLeast(0f))
                val dropTo = to
                dragSettleScope.launch {
                    val anim = Animatable(startTop)
                    anim.animateTo(targetTop, dampedSpring(response = 0.16f)) {
                        overlayTop = value
                    }
                    delay(150)
                    onMove(from, dropTo)
                    hiddenQueueIndex = dropTo
                    draggingQueueIndex = -1
                    dragTargetQueueIndex = -1
                    withFrameNanos { }
                    withFrameNanos { }
                    hiddenQueueIndex = -1
                    withFrameNanos { }
                    overlayVisible = false
                    draggedSongSnapshot = null
                    overlayTop = 0f
                }
            } else {
                draggingQueueIndex = -1
                dragTargetQueueIndex = -1
                overlayVisible = false
                draggedSongSnapshot = null
                hiddenQueueIndex = -1
                overlayTop = 0f
            }
        }
    }

    val colorScheme = MiuixTheme.colorScheme
    val rowShape = remember { RoundedCornerShape(NcrustRadius.Md) }

    Box(modifier = Modifier.fillMaxSize().then(dragGesturesModifier)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NcrustSpacing.Lg)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val h = size.height
                    if (h > 1f) {
                        val fadeFraction = (24.dp.toPx() / h).coerceIn(0.01f, 0.15f)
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
            itemsIndexed(rows, key = { _, r -> r.key }) { _, row ->
                when (row.kind) {
                    RowKind.PAST_HEAD, RowKind.NOW_HEAD, RowKind.UPCOMING_HEAD -> {
                        SectionHeader(
                            title = when (row.kind) {
                                RowKind.PAST_HEAD -> strings.queueSectionPast
                                RowKind.NOW_HEAD -> strings.queueSectionNow
                                else -> strings.queueSectionUpcoming
                            },
                        )
                    }
                    RowKind.INFINITY -> InfinityPlaceholder(strings.queueInfinityPlaceholder)
                    else -> {
                        val qi = row.queueIndex
                        val song = queue.getOrNull(qi) ?: return@itemsIndexed
                        val isWillPlay = qi > currentIndex
                        val canDrag = isWillPlay && !infinityActive
                        val highlighted = qi == dragTargetQueueIndex && qi != draggingQueueIndex
                        val shiftTarget = when {
                            qi == draggingQueueIndex -> 0f
                            draggingQueueIndex >= 0 && dragTargetQueueIndex >= 0 &&
                                qi > draggingQueueIndex && qi <= dragTargetQueueIndex -> -draggedRowHeight
                            draggingQueueIndex >= 0 && dragTargetQueueIndex >= 0 &&
                                qi < draggingQueueIndex && qi >= dragTargetQueueIndex -> draggedRowHeight
                            else -> 0f
                        }
                        val animatedShift = animateFloatAsState(
                            targetValue = shiftTarget,
                            animationSpec = if (draggingQueueIndex >= 0) {
                                dampedSpring(response = 0.22f)
                            } else {
                                tween(0)
                            },
                            label = "queueRowShift",
                        ).value
                        val highlightColor by animateColorAsState(
                            targetValue = if (highlighted) {
                                colorScheme.onSurface.copy(alpha = 0.08f)
                            } else {
                                Color.Transparent
                            },
                            animationSpec = tween(120),
                            label = "queueHighlight",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(placementSpec = tween(0))
                                .graphicsLayer {
                                    alpha = if (hiddenQueueIndex == qi) 0f else 1f
                                    translationY = animatedShift
                                }
                                .clip(rowShape)
                                .background(highlightColor)
                                .onGloballyPositioned {
                                    if (qi == draggingQueueIndex) {
                                        draggedRowHeight = it.size.height.toFloat()
                                    }
                                },
                        ) {
                            SongCard(
                                song = song,
                                style = SongCardStyle.COMPACT,
                                onClick = { if (interactive) onPlayIndex(qi) },
                                isCurrentPlaying = qi == currentIndex,
                                actions = {
                                    if (canDrag && interactive) {
                                        Box(
                                            modifier = Modifier.size(36.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DragHandle,
                                                contentDescription = null,
                                                tint = colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(NcrustSize.IconSm),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (!interactive) return@IconButton
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onRemoveIndex(qi)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier.size(NcrustSize.IconSm),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (overlayVisible) {
            val draggedSong = draggedSongSnapshot
            if (draggedSong != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NcrustSpacing.Lg)
                        .zIndex(1f)
                        .graphicsLayer { translationY = overlayTop }
                        .clip(rowShape)
                        .background(colorScheme.surfaceContainerHigh)
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.65f), rowShape),
                ) {
                    SongCard(
                        song = draggedSong,
                        style = SongCardStyle.COMPACT,
                        onClick = {},
                    )
                }
            }
        }
    }
}

private fun dampedSpring(response: Float): SpringSpec<Float> {
    val omega = (2.0 * PI / response).toFloat()
    return spring(dampingRatio = 1f, stiffness = omega * omega)
}

private enum class RowKind { PAST_HEAD, NOW_HEAD, UPCOMING_HEAD, SONG, INFINITY }

private data class RowInfo(val kind: RowKind, val queueIndex: Int, val key: String)

private fun buildQueueRows(
    queue: List<SongItem>,
    currentIndex: Int,
    infinityActive: Boolean,
): List<RowInfo> {
    if (queue.isEmpty()) return emptyList()
    val rows = mutableListOf<RowInfo>()
    val cur = currentIndex.coerceIn(0, queue.size - 1)

    if (cur > 0) {
        rows += RowInfo(RowKind.PAST_HEAD, -1, "h-past")
        for (i in 0 until cur) rows += RowInfo(RowKind.SONG, i, "s-$i-${queue[i].id}")
    }
    rows += RowInfo(RowKind.NOW_HEAD, cur, "h-now")
    rows += RowInfo(RowKind.SONG, cur, "s-$cur-${queue[cur].id}")
    if (cur < queue.size - 1 || infinityActive) {
        rows += RowInfo(RowKind.UPCOMING_HEAD, -1, "h-upcoming")
        for (i in (cur + 1) until queue.size) rows += RowInfo(RowKind.SONG, i, "s-$i-${queue[i].id}")
        if (infinityActive) rows += RowInfo(RowKind.INFINITY, -1, "infinity")
    }
    return rows
}

@Composable
private fun SectionHeader(title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = NcrustSpacing.Md, bottom = NcrustSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.primary,
            style = MiuixTheme.textStyles.footnote1,
        )
        Spacer(Modifier.width(NcrustSpacing.Md))
        HorizontalDivider(
            color = MiuixTheme.colorScheme.dividerLine,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun InfinityPlaceholder(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = NcrustSpacing.Lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.AllInclusive,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(NcrustSize.IconSm),
        )
        Spacer(Modifier.width(NcrustSpacing.Sm))
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
        )
    }
}

private fun itemIndexAt(listState: LazyListState, viewportY: Float): Int? {
    return listState.layoutInfo.visibleItemsInfo
        .firstOrNull { viewportY >= it.offset && viewportY <= it.offset + it.size }
        ?.index
}
