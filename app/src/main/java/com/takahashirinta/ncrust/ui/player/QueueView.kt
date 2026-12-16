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
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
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
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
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
 *   INFINITY（FM）模式下不提供排序；
 * - 拖动过程被拖行 1:1 跟随手指，中间行使用临界阻尼弹簧让位，手指抬起后落位提交。
 */
@Composable
fun QueueView(
    queue: List<SongItem>,
    currentIndex: Int,
    playMode: Int = QueueModes.CYCLE,
    isActive: Boolean = false,
    interactive: Boolean = true,
    onPlayIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onMove: (queue: List<SongItem>, currentIndex: Int, from: Int, to: Int) -> Unit,
) {
    val strings = LocalStrings.current
    val infinityActive = playMode == QueueModes.INFINITY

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
    val dragSettleScope = rememberCoroutineScope()
    var settleJob by remember { mutableStateOf<Job?>(null) }

    fun resetDrag() {
        autoScrollDir = 0f
        draggingQueueIndex = -1
        dragTargetQueueIndex = -1
        hiddenQueueIndex = -1
        overlayVisible = false
        draggedSongSnapshot = null
        overlayTop = 0f
    }

    LaunchedEffect(queue, currentIndex, playMode, interactive) {
        settleJob?.cancel()
        resetDrag()
    }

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
    val nowSongVisualRow = if (nowVisualRow in 0 until rows.lastIndex) nowVisualRow + 1 else -1
    // The first drawable frame starts at the current song, even before the viewport has been measured.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = nowSongVisualRow.coerceAtLeast(0))

    fun centerScrollOffset(target: Int): Int {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return 0
        val viewportHeight = info.viewportEndOffset - info.viewportStartOffset
        return -((viewportHeight - item.size) / 2).coerceAtLeast(0)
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
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == target }) {
                listState.scrollToItem(target)
            }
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
    val onMoveLatest by rememberUpdatedState(onMove)
    LaunchedEffect(interactive, isActive) {
        if (!interactive || !isActive) return@LaunchedEffect
        snapshotFlow { autoScrollDir }.collectLatest { dir ->
            if (dir == 0f) return@collectLatest
            while (isActive) {
                val consumed = listState.scrollBy(dir * 16f)
                if (consumed == 0f) break
                scrollDelta += consumed
                val center = overlayTop + draggedRowHeight / 2f
                val row = itemIndexAt(listState, center)?.let { rowsRef.getOrNull(it) }
                if (row != null && row.queueIndex > currentIndexRef) dragTargetQueueIndex = row.queueIndex
                withFrameNanos { }
            }
        }
    }
    val dragGesturesModifier = if (interactive && !infinityActive) Modifier.pointerInput(queue, currentIndex, playMode, density) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (overlayVisible) return@awaitEachGesture
            val targetVisual = itemIndexAt(listState, down.position.y) ?: return@awaitEachGesture
            val row = rows.getOrNull(targetVisual) ?: return@awaitEachGesture
            val qi = row.queueIndex
            if (qi <= currentIndex) return@awaitEachGesture

            val pad = with(density) { NcrustSpacing.Lg.toPx() }
            val spacer = with(density) { NcrustSpacing.Lg.toPx() }
            val removeW = with(density) { NcrustSize.MinTouchTarget.toPx() }
            val handleW = with(density) { 36.dp.toPx() }
            val handleLeft = size.width - pad - spacer - removeW - handleW
            val handleRight = size.width - pad - spacer - removeW
            if (down.position.x !in handleLeft..handleRight) return@awaitEachGesture

            val hitInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetVisual }
            val draggedSong = queue.getOrNull(qi) ?: return@awaitEachGesture
            draggingQueueIndex = qi
            dragTargetQueueIndex = qi
            overlayVisible = true
            draggedSongSnapshot = draggedSong
            hiddenQueueIndex = qi
            slotOffset0 = hitInfo?.offset?.toFloat() ?: down.position.y
            draggedRowHeight = hitInfo?.size?.toFloat() ?: 0f
            downY = down.position.y
            scrollDelta = 0f
            overlayTop = slotOffset0
            autoScrollDir = 0f

            val completed = drag(down.id) { change ->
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
                val next = rows.getOrNull(tv)
                dragTargetQueueIndex = next?.queueIndex?.takeIf { it > currentIndex } ?: qi
            }

            autoScrollDir = 0f
            val dropTo = dragTargetQueueIndex.takeIf { completed && it in queue.indices && it > currentIndex } ?: qi
            val moving = dropTo != qi
            if (moving) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            else dragTargetQueueIndex = -1
            val startTop = overlayTop
            val vh = listState.layoutInfo.viewportEndOffset.toFloat()
            val targetTop = (slotOffset0 + (dropTo - qi) * draggedRowHeight - scrollDelta)
                .coerceIn(0f, (vh - draggedRowHeight).coerceAtLeast(0f))
            settleJob = dragSettleScope.launch {
                try {
                    Animatable(startTop).animateTo(targetTop, dampedSpring(response = if (moving) 0.16f else 0.18f)) {
                        overlayTop = value
                    }
                    if (moving) onMoveLatest(queue, currentIndex, qi, dropTo)
                } finally {
                    resetDrag()
                }
            }
        }
    } else Modifier

    val colorScheme = MiuixTheme.colorScheme
    val rowShape = remember { RoundedCornerShape(NcrustRadius.Md) }
    val highlightSpec = LocalMotion.current.tween<Color>(MotionTransition.ItemExit)

    Box(modifier = Modifier.fillMaxSize().then(dragGesturesModifier)) {
        LazyColumn(
            state = listState,
            userScrollEnabled = interactive,
            modifier = Modifier.fillMaxSize().padding(horizontal = NcrustSpacing.Lg),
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
                        )
                        val highlightColor by animateColorAsState(
                            targetValue = if (highlighted) {
                                colorScheme.onSurface.copy(alpha = 0.08f)
                            } else {
                                Color.Transparent
                            },
                            animationSpec = highlightSpec,
                            label = "queueHighlight",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(placementSpec = tween(0))
                                .graphicsLayer {
                                    alpha = if (hiddenQueueIndex == qi) 0f else 1f
                                    translationY = animatedShift.value
                                }
                                .clip(rowShape)
                                .drawBehind { drawRect(highlightColor) }
                                .onGloballyPositioned {
                                    if (qi == draggingQueueIndex) {
                                        draggedRowHeight = it.size.height.toFloat()
                                    }
                                },
                        ) {
                            SongCard(
                                song = song,
                                style = SongCardStyle.COMPACT,
                                onClick = { onPlayIndex(qi) },
                                enabled = interactive,
                                isCurrentPlaying = qi == currentIndex,
                                actions = {
                                    if (canDrag) {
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
                                        enabled = interactive,
                                        onClick = {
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
                        enabled = false,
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
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = NcrustSpacing.Md, bottom = NcrustSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.primary,
            style = MiuixTheme.textStyles.footnote1,
        )
        Spacer(Modifier.width(NcrustSpacing.Md))
        // 纯色实线分割，避免渐隐或半透明边缘造成廉价渐变观感。
        Box(
            modifier = Modifier
                .weight(1f)
                .height(0.8.dp)
                .background(colors.onSurface.copy(alpha = 0.18f)),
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
