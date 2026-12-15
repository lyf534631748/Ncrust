package com.takahashirinta.ncrust.ui.player

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.HeightClass
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.components.LocalPageBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import com.takahashirinta.ncrust.ui.tokens.mapRangeClamped
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private const val COVER_HOLD_MS = 400L

/**
 * 悬浮玻璃 MiniPlayer + 模糊封面全屏播放器卡片。
 *
 * - 展开/折叠完全由单一 [progress]（`0f` 折叠 -> `1f` 展开）在 graphicsLayer 中驱动，零逐帧重组；
 * - 折叠态时，浮窗之外区域完全透明且不挂接全屏 pointerInput，不拦截下层列表滚动与导航栏点击；
 * - LyricsView / QueueView / FullPlayerControls 常驻挂接，通过 graphicsLayer alpha 与阈值门控管理显隐，
 *   并在折叠态冻结高频进度/位置流。
 */
@Composable
fun PlayerCard(
    song: SongItem?,
    isPlaying: Boolean,
    screenHeightPx: Float,
    progress: Animatable<Float, AnimationVector1D>,
    totalDragDistancePx: Float = 0f,
    playbackQueue: List<SongItem> = emptyList(),
    currentQueueIndex: Int = -1,
    playMode: Int = 0,
    onPlayPause: () -> Unit,
    onDismiss: () -> Unit,
    onPlayPrevious: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onPlayFromQueue: (Int) -> Unit = {},
    onMoveInQueue: (Int, Int) -> Unit = { _, _ -> },
    onTogglePlayMode: () -> Unit = {},
    onPlayNothing: () -> Unit = {},
    onSongInfoClick: () -> Unit = {},
    onClearQueue: () -> Unit = {},
    onSavePlaylist: () -> Unit = {},
    onNavigateToUser: () -> Unit = {},
    playerViewModel: PlayerViewModel = viewModel(),
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MiuixTheme.colorScheme
    val isDark = LocalNcrustIsDark.current
    val pageBackdrop = LocalPageBackdrop.current

    val lyrics by playerViewModel.lyrics.collectAsState()
    val translatedLyrics by playerViewModel.translatedLyrics.collectAsState()
    val lyricsLoading by playerViewModel.lyricsLoading.collectAsState()
    val showTranslation by playerViewModel.showLyricsTranslation.collectAsState()

    val isExpandedFlowActive by remember { derivedStateOf { progress.value >= 0.01f } }
    val gatedProgressFlow = rememberGatedFlow(playerViewModel.progress, isExpandedFlowActive)
    val gatedPositionFlow = rememberGatedFlow(playerViewModel.currentPosition, isExpandedFlowActive)

    var isInLibrary by remember(song?.id) {
        mutableStateOf(song?.let { LibraryManager.isSongSaved(context, it.id) } ?: false)
    }

    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var lyricsLocateTrigger by remember { mutableIntStateOf(0) }

    val lyricAnimProgress = remember { Animatable(0f) }
    val queueSlideProgress = remember { Animatable(0f) }

    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp
    val isWideScreen = screenWidthDp >= 600 && screenWidthDp > screenHeightDp
    val heightClass = LocalHeightClass.current
    val isCompactNarrow = !isWideScreen && heightClass == HeightClass.Compact
    val isTinyNarrow = !isWideScreen && heightClass == HeightClass.Tiny
    val isShortNarrow = isCompactNarrow || isTinyNarrow

    val wideSplit = remember { Animatable(0f) }
    val wideActive = isWideScreen && (showLyrics || showQueue)
    LaunchedEffect(wideActive) {
        wideSplit.animateTo(
            targetValue = if (wideActive) 1f else 0f,
            animationSpec = tween(320, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
        )
    }

    val panelOpen = showLyrics || showQueue
    val widePanel = isWideScreen && panelOpen

    val lyricsReady = !lyricsLoading && lyrics.isNotEmpty()
    val lyricsUnavailable = !lyricsLoading && lyrics.isEmpty()

    LaunchedEffect(lyricsReady, isWideScreen) {
        if (lyricsReady && !showLyrics && !showQueue) {
            if (isWideScreen) showLyrics = true
        }
    }
    LaunchedEffect(song?.id, lyricsUnavailable) {
        if (lyricsUnavailable && showLyrics) {
            showLyrics = false
        }
    }

    LaunchedEffect(panelOpen, isWideScreen) {
        val target = if (!isWideScreen && panelOpen) 1f else 0f
        if (target == 1f) {
            lyricAnimProgress.animateTo(
                1f,
                tween(320, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
            )
        } else {
            lyricAnimProgress.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(showQueue) {
        queueSlideProgress.animateTo(
            targetValue = if (showQueue) 1f else 0f,
            animationSpec = tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
        )
    }

    val toggleLyrics: () -> Unit = {
        if (!lyricsUnavailable) {
            if (showLyrics) {
                showLyrics = false
            } else {
                showQueue = false
                showLyrics = true
                lyricsLocateTrigger++
            }
        }
    }
    val toggleQueue: () -> Unit = {
        if (showQueue) {
            showQueue = false
        } else {
            showLyrics = false
            showQueue = true
        }
    }
    val onToggleLibrary: () -> Unit = {
        song?.let { current ->
            if (LibraryManager.isSongSaved(context, current.id)) {
                LibraryManager.removeSong(context, current.id)
                isInLibrary = false
                Toast.makeText(context, strings.removedFromLibrary, Toast.LENGTH_SHORT).show()
            } else {
                LibraryManager.saveSong(context, current)
                isInLibrary = true
                Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val hasSong = song != null
    val statusBarPx = WindowInsets.statusBars.getTop(density).toFloat()
    val dragDist = if (totalDragDistancePx > 0f) totalDragDistancePx else (screenHeightPx * 0.85f).coerceAtLeast(1f)

    // 布局测量（仅写进 State，由 layout / graphicsLayer 按需读取，避免逐帧重组）
    val cardRootOffset = remember { mutableStateOf(Offset.Zero) }
    val miniBarBoundsInCard = remember { mutableStateOf(Rect.Zero) }
    val narrowContentSize = remember { mutableStateOf(IntSize.Zero) }
    val narrowTopBarHeightPx = remember { mutableFloatStateOf(0f) }
    val narrowTitleHeightPx = remember { mutableFloatStateOf(0f) }
    val narrowControlsHeightPx = remember { mutableFloatStateOf(0f) }
    val wideCoverBoxSize = remember { mutableStateOf(IntSize.Zero) }
    val wideCoverBoxPos = remember { mutableStateOf(Offset.Zero) }
    val panelBoundsInCard = remember { mutableStateOf(Rect.Zero) }
    val queueHeaderHeightPx = remember { mutableFloatStateOf(0f) }

    var isDraggingPlayer by remember { mutableStateOf(false) }
    val attachRootDrag by remember {
        derivedStateOf { hasSong && (progress.value > 0.01f || isDraggingPlayer) }
    }

    val showLyricsRef by rememberUpdatedState(showLyrics)
    val showQueueRef by rememberUpdatedState(showQueue)
    val dragDistRef by rememberUpdatedState(dragDist)

    fun Modifier.playerVerticalDrag(fromMiniBar: Boolean): Modifier = pointerInput(fromMiniBar) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val startProgress = progress.value
            // 歌词 / 队列面板内手势留给 LazyColumn 自己滚动（issue #23）。
            if (!fromMiniBar && startProgress > 0.5f && (showLyricsRef || showQueueRef)) {
                val rect = panelBoundsInCard.value
                if (rect != Rect.Zero && rect.contains(down.position)) {
                    return@awaitEachGesture
                }
            }
            var dragStarted = false
            var totalDx = 0f
            var totalDy = 0f

            drag(down.id) { change ->
                val dx = change.position.x - change.previousPosition.x
                val dy = change.position.y - change.previousPosition.y
                totalDx += dx
                totalDy += dy

                if (!dragStarted) {
                    if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                        if (fromMiniBar && startProgress < 0.05f && totalDy > 0f) {
                            return@drag
                        }
                        dragStarted = true
                        isDraggingPlayer = true
                        coroutineScope.launch { progress.stop() }
                    } else if (abs(totalDx) > touchSlop) {
                        return@drag
                    }
                }

                if (dragStarted) {
                    change.consume()
                    val next = (progress.value - dy / dragDistRef).coerceIn(0f, 1f)
                    coroutineScope.launch { progress.snapTo(next) }
                }
            }

            if (dragStarted) {
                val cur = progress.value
                val shouldExpand = if (startProgress < 0.5f) cur > 0.25f else cur > 0.75f
                coroutineScope.launch {
                    try {
                        if (shouldExpand) {
                            progress.animateTo(
                                1f,
                                tween(400, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                            )
                        } else {
                            progress.animateTo(
                                0f,
                                tween(260, easing = FastOutSlowInEasing),
                            )
                        }
                    } finally {
                        isDraggingPlayer = false
                    }
                }
            }
        }
    }

    val miniCardShape = remember { GlassShape(NcrustRadius.GlassCard) }
    val miniFallbackShape = remember { RoundedCornerShape(NcrustRadius.GlassCard) }
    val miniBarAlpha = { (1f - progress.value * 4f).coerceIn(0f, 1f) }
    val fullContentAlpha = { mapRangeClamped(progress.value, 0.12f, 0.55f, 0f, 1f) }

    val playModeIcon = when (playMode) {
        QueueModes.SINGLE -> Icons.Rounded.RepeatOne
        QueueModes.SHUFFLE -> Icons.Rounded.Shuffle
        QueueModes.LINE -> Icons.Rounded.TrendingFlat
        QueueModes.INFINITY -> Icons.Rounded.AllInclusive
        else -> Icons.Rounded.Repeat
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { cardRootOffset.value = it.positionInRoot() }
            .then(if (attachRootDrag) Modifier.playerVerticalDrag(fromMiniBar = false) else Modifier),
    ) {
        // 1. Melox 风格模糊专辑封面背景（折叠态 alpha == 0f，完全透明且不绘制模糊）
        if (hasSong) {
            BlurredArtworkBackground(
                picUrl = song.album?.picUrl,
                isDark = isDark,
                progress = progress,
            )
        }

        // 2. 全屏展开内容层（窄屏 / 宽屏双栏）
        if (hasSong) {
            if (isWideScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .graphicsLayer { alpha = fullContentAlpha() },
                ) {
                    val leftWeight = 1f - 0.52f * wideSplit.value
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(leftWeight),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = NcrustSpacing.Md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ThresholdScope(condition = { progress.value > 0.7f }) { enabled ->
                                IconButton(onClick = { if (enabled) onDismiss() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = strings.collapsePlayer,
                                        tint = colorScheme.onSurface,
                                        modifier = Modifier.size(NcrustSize.IconLg),
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .onSizeChanged { wideCoverBoxSize.value = it }
                                .onGloballyPositioned { coords ->
                                    wideCoverBoxPos.value =
                                        coords.positionInRoot() - cardRootOffset.value
                                },
                        )

                        ThresholdScope(condition = { progress.value > 0.9f }) { titleVisible ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NcrustSpacing.Xxl)
                                    .clickable(enabled = titleVisible, onClick = onSongInfoClick),
                            ) {
                                Text(
                                    text = song.name,
                                    color = colorScheme.onSurface,
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (titleVisible) Modifier.basicMarquee() else Modifier,
                                )
                                Spacer(Modifier.height(NcrustSpacing.Xs))
                                Text(
                                    text = song.artists?.joinToString(" / ") { it.name }.orEmpty(),
                                    color = colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(Modifier.height(NcrustSpacing.Md))

                        FullPlayerControls(
                            isPlaying = isPlaying,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
                            progressFlow = gatedProgressFlow,
                            positionFlow = gatedPositionFlow,
                            durationFlow = playerViewModel.duration,
                            qualityIndexFlow = playerViewModel.currentQualityIndex,
                            qualityOptions = strings.qualityOptions,
                            trialFlow = playerViewModel.currentIsTrial,
                            onPlayPause = onPlayPause,
                            onPlayPrevious = onPlayPrevious,
                            onPlayNext = onPlayNext,
                            onToggleLyrics = toggleLyrics,
                            onToggleQueue = toggleQueue,
                            onAddToLibrary = onToggleLibrary,
                            isInLibrary = isInLibrary,
                            isBufferingFlow = playerViewModel.isBuffering,
                            onSeek = { ratio ->
                                val dur = playerViewModel.duration.value
                                if (dur > 0) playerViewModel.seekTo((ratio * dur).toLong())
                            },
                            onNavigateToUser = onNavigateToUser,
                            lyricsUnavailable = lyricsUnavailable,
                            previousEnabled = playMode != QueueModes.INFINITY,
                            landscape = true,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                val topLeft = coords.positionInRoot() - cardRootOffset.value
                                panelBoundsInCard.value = Rect(topLeft, coords.size.toSize())
                            }
                            .graphicsLayer {
                                alpha = mapRangeClamped(wideSplit.value, 0.2f, 1f, 0f, 1f)
                            },
                    ) {
                        PlayerSidePanels(
                            lyrics = lyrics,
                            translatedLyrics = translatedLyrics,
                            showTranslation = showTranslation,
                            lyricsLoading = lyricsLoading,
                            positionFlow = gatedPositionFlow,
                            isPlaying = isPlaying,
                            progress = progress,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
                            lyricsLocateTrigger = lyricsLocateTrigger,
                            queueSlideProgress = queueSlideProgress,
                            playbackQueue = playbackQueue,
                            currentQueueIndex = currentQueueIndex,
                            playMode = playMode,
                            playModeIcon = playModeIcon,
                            onSeekToMs = { playerViewModel.seekTo(it) },
                            onTogglePlayMode = onTogglePlayMode,
                            onSavePlaylist = onSavePlaylist,
                            onClearQueue = onClearQueue,
                            onPlayFromQueue = onPlayFromQueue,
                            onRemoveFromQueue = onRemoveFromQueue,
                            onMoveInQueue = onMoveInQueue,
                            queueHeaderHeightPx = queueHeaderHeightPx.floatValue,
                            onQueueHeaderHeightMeasured = { queueHeaderHeightPx.floatValue = it },
                        )
                    }
                }
            } else {
                // 窄屏全屏播放器布局
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .onSizeChanged { narrowContentSize.value = it }
                        .graphicsLayer { alpha = fullContentAlpha() },
                ) {
                    // 顶栏（歌词/队列展开时显示歌名，左侧留 60dp 给停靠的小封面；Tiny 模式在此托管面板切换）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .align(Alignment.TopStart)
                            .onSizeChanged { narrowTopBarHeightPx.floatValue = it.height.toFloat() }
                            .padding(horizontal = NcrustSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 60.dp, end = NcrustSpacing.Sm)
                                .graphicsLayer {
                                    alpha = mapRangeClamped(lyricAnimProgress.value, 0.35f, 1f, 0f, 1f)
                                },
                        ) {
                            Text(
                                text = song.name,
                                color = colorScheme.onSurface,
                                style = MiuixTheme.textStyles.headline2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = song.artists?.joinToString(" / ") { it.name }.orEmpty(),
                                color = colorScheme.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.footnote1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (isTinyNarrow) {
                            PlayerPanelToggles(
                                showLyrics = showLyrics,
                                showQueue = showQueue,
                                isInLibrary = isInLibrary,
                                lyricsUnavailable = lyricsUnavailable,
                                onToggleLyrics = toggleLyrics,
                                onToggleQueue = toggleQueue,
                                onAddToLibrary = onToggleLibrary,
                                toggleBtn = 38.dp,
                                toggleIcon = 20.dp,
                            )
                        }

                        ThresholdScope(condition = { progress.value > 0.7f }) { dismissEnabled ->
                            IconButton(onClick = { if (dismissEnabled) onDismiss() }) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = strings.collapsePlayer,
                                    tint = colorScheme.onSurface,
                                    modifier = Modifier.size(NcrustSize.IconLg),
                                )
                            }
                        }
                    }

                    // 中间面板：歌词 / 播放队列
                    val topBarDp = with(density) { narrowTopBarHeightPx.floatValue.toDp().coerceAtLeast(56.dp) }
                    val controlsDp = with(density) { narrowControlsHeightPx.floatValue.toDp().coerceAtLeast(180.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topBarDp, bottom = controlsDp)
                            .onGloballyPositioned { coords ->
                                val topLeft = coords.positionInRoot() - cardRootOffset.value
                                panelBoundsInCard.value = Rect(topLeft, coords.size.toSize())
                            }
                            .graphicsLayer {
                                alpha = mapRangeClamped(lyricAnimProgress.value, 0.2f, 1f, 0f, 1f)
                            },
                    ) {
                        PlayerSidePanels(
                            lyrics = lyrics,
                            translatedLyrics = translatedLyrics,
                            showTranslation = showTranslation,
                            lyricsLoading = lyricsLoading,
                            positionFlow = gatedPositionFlow,
                            isPlaying = isPlaying,
                            progress = progress,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
                            lyricsLocateTrigger = lyricsLocateTrigger,
                            queueSlideProgress = queueSlideProgress,
                            playbackQueue = playbackQueue,
                            currentQueueIndex = currentQueueIndex,
                            playMode = playMode,
                            playModeIcon = playModeIcon,
                            onSeekToMs = { playerViewModel.seekTo(it) },
                            onTogglePlayMode = onTogglePlayMode,
                            onSavePlaylist = onSavePlaylist,
                            onClearQueue = onClearQueue,
                            onPlayFromQueue = onPlayFromQueue,
                            onRemoveFromQueue = onRemoveFromQueue,
                            onMoveInQueue = onMoveInQueue,
                            queueHeaderHeightPx = queueHeaderHeightPx.floatValue,
                            onQueueHeaderHeightMeasured = { queueHeaderHeightPx.floatValue = it },
                        )
                    }

                    // 底部区：歌曲信息 + 播放控制
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                    ) {
                        ThresholdScope(condition = { progress.value > 0.9f && !panelOpen }) { titleVisible ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { narrowTitleHeightPx.floatValue = it.height.toFloat() }
                                    .padding(
                                        horizontal = if (isShortNarrow) NcrustSpacing.Lg else NcrustSpacing.Xxl,
                                        vertical = if (isShortNarrow) NcrustSpacing.Xs else NcrustSpacing.Md,
                                    )
                                    .graphicsLayer {
                                        alpha = (1f - lyricAnimProgress.value * 2.5f).coerceIn(0f, 1f)
                                        translationY = -16f * lyricAnimProgress.value
                                    }
                                    .clickable(enabled = titleVisible, onClick = onSongInfoClick),
                            ) {
                                Text(
                                    text = song.name,
                                    color = colorScheme.onSurface,
                                    style = if (isShortNarrow) MiuixTheme.textStyles.title4 else MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (titleVisible) Modifier.basicMarquee() else Modifier,
                                )
                                Spacer(Modifier.height(NcrustSpacing.Xs))
                                Text(
                                    text = song.artists?.joinToString(" / ") { it.name }.orEmpty(),
                                    color = colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { narrowControlsHeightPx.floatValue = it.height.toFloat() },
                        ) {
                            FullPlayerControls(
                                isPlaying = isPlaying,
                                showLyrics = showLyrics,
                                showQueue = showQueue,
                                progressFlow = gatedProgressFlow,
                                positionFlow = gatedPositionFlow,
                                durationFlow = playerViewModel.duration,
                                qualityIndexFlow = playerViewModel.currentQualityIndex,
                                qualityOptions = strings.qualityOptions,
                                trialFlow = playerViewModel.currentIsTrial,
                                onPlayPause = onPlayPause,
                                onPlayPrevious = onPlayPrevious,
                                onPlayNext = onPlayNext,
                                onToggleLyrics = toggleLyrics,
                                onToggleQueue = toggleQueue,
                                onAddToLibrary = onToggleLibrary,
                                isInLibrary = isInLibrary,
                                isBufferingFlow = playerViewModel.isBuffering,
                                onSeek = { ratio ->
                                    val dur = playerViewModel.duration.value
                                    if (dur > 0) playerViewModel.seekTo((ratio * dur).toLong())
                                },
                                onNavigateToUser = onNavigateToUser,
                                lyricsUnavailable = lyricsUnavailable,
                                previousEnabled = playMode != QueueModes.INFINITY,
                                compact = isShortNarrow,
                                tiny = isTinyNarrow,
                                landscape = false,
                            )
                        }
                    }
                }
            }
        }

        // 3. 悬浮玻璃 MiniPlayer（位于 PlayerCard 顶部，折叠时由 PlayerCardOverlay 定位到导航栏上方 8dp）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
                .padding(horizontal = NcrustSize.MiniPlayerHorizontalMargin)
                .graphicsLayer { alpha = miniBarAlpha() },
            contentAlignment = Alignment.Center,
        ) {
            ThresholdScope(condition = { progress.value < 0.05f }) { miniClickable ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = NcrustSize.MiniPlayerWideMaxWidth)
                        .height(NcrustSize.MiniPlayerHeight)
                        .onGloballyPositioned { coords ->
                            val topLeft = coords.positionInRoot() - cardRootOffset.value
                            miniBarBoundsInCard.value = Rect(topLeft, coords.size.toSize())
                        }
                        .then(if (hasSong) Modifier.playerVerticalDrag(fromMiniBar = true) else Modifier)
                        .glassPanel(
                            backdrop = pageBackdrop,
                            shape = miniCardShape,
                            material = GlassFloatingToolbarDefaults.material(),
                            stroke = GlassFloatingToolbarDefaults.stroke(),
                            shadow = GlassShadows.Float,
                            shading = false,
                            fallback = Modifier
                                .clip(miniFallbackShape)
                                .background(colorScheme.surfaceContainer),
                        )
                        .clickable(enabled = miniClickable) {
                            if (hasSong) {
                                coroutineScope.launch {
                                    progress.animateTo(
                                        1f,
                                        tween(400, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                    )
                                }
                            } else {
                                onPlayNothing()
                            }
                        },
                ) {
                    if (hasSong) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = NcrustSpacing.Md, end = NcrustSpacing.Xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 40dp 封面占位槽（实际封面由顶层 StableCover 在 GPU 图层贴合绘制）
                            Spacer(Modifier.size(NcrustSize.ArtworkMini))
                            Spacer(Modifier.width(NcrustSpacing.Md))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = song.name,
                                        color = colorScheme.onSurface,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    TrialBadge(
                                        trialFlow = playerViewModel.currentIsTrial,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                                Text(
                                    text = song.artists?.joinToString(" / ") { it.name }.orEmpty(),
                                    color = colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.footnote1,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (!miniClickable) return@IconButton
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPlayPause()
                                },
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) strings.pauseButton else strings.playButton,
                                    tint = colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (!miniClickable) return@IconButton
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPlayNext()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = strings.nextButton,
                                    tint = colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        MiniProgressHairline(
                            progressFlow = playerViewModel.progress,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = NcrustRadius.GlassCard)
                                .height(2.dp),
                        )
                    } else {
                        // 暂无播放态：悬浮玻璃提示卡，轻点即可拉起每日推荐播放
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = NcrustSpacing.Md, end = NcrustSpacing.Xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(NcrustSize.ArtworkMini)
                                    .clip(RoundedCornerShape(NcrustRadius.MiniArtwork))
                                    .background(colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LibraryMusic,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(NcrustSpacing.Md))
                            Text(
                                text = strings.noSongPlaying,
                                color = colorScheme.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.body2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (!miniClickable) return@IconButton
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPlayNothing()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = strings.playButton,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. 共享元素封面图层（GPU 零重组缩放 + 同心圆角平滑插值，始终居于前景层）
        if (hasSong) {
            val miniSizePx = with(density) { NcrustSize.ArtworkMini.toPx() }
            val miniStartInsetPx = with(density) { NcrustSpacing.Md.toPx() }
            val miniHPadPx = with(density) { NcrustSize.MiniPlayerHorizontalMargin.toPx() }
            val miniBarHeightPx = with(density) { NcrustSize.MiniPlayerHeight.toPx() }
            val topBarCoverStartPx = with(density) { NcrustSpacing.Lg.toPx() }
            val topBarCenterYPx = statusBarPx + with(density) { 28.dp.toPx() }
            val narrowSideInsetPx = with(density) { NcrustSpacing.Xxl.toPx() }
            val miniCornerPx = with(density) { NcrustRadius.MiniArtwork.toPx() }
            val largeCornerPx = with(density) { NcrustRadius.Card.toPx() }

            val largeSizePx: Float
            val largeCenterX: Float
            val largeCenterY: Float

            if (isWideScreen) {
                val boxSize = wideCoverBoxSize.value
                val boxPos = wideCoverBoxPos.value
                val pad = with(density) { NcrustSpacing.Xxl.toPx() }
                val raw = (minOf(boxSize.width, boxSize.height) - pad * 2f).coerceAtLeast(miniSizePx)
                largeSizePx = raw
                largeCenterX = boxPos.x + boxSize.width / 2f
                largeCenterY = boxPos.y + boxSize.height / 2f
            } else {
                val content = narrowContentSize.value
                val innerW = (content.width.toFloat() - narrowSideInsetPx * 2f).coerceAtLeast(miniSizePx)
                val topBarBottom = narrowTopBarHeightPx.floatValue.coerceAtLeast(with(density) { 56.dp.toPx() })
                val preferredCenterY = topBarBottom + with(density) { 16.dp.toPx() } + innerW / 2f
                val geo = narrowCoverGeometry(
                    availableWidthPx = innerW,
                    contentHeightPx = content.height.toFloat(),
                    topBarBottomPx = topBarBottom,
                    controlsHeightPx = narrowControlsHeightPx.floatValue,
                    titleReservePx = narrowTitleHeightPx.floatValue,
                    minGapPx = with(density) { (if (isShortNarrow) 8.dp else 16.dp).toPx() },
                    preferredCenterYPx = preferredCenterY,
                )
                largeSizePx = geo.sizePx.coerceAtLeast(miniSizePx)
                largeCenterX = narrowSideInsetPx + geo.centerXPx
                largeCenterY = statusBarPx + geo.centerYPx
            }

            val largeSizeDp = with(density) { largeSizePx.toDp() }
            val coverUrl = CoverUrls.large(song.album?.picUrl)

            StableCover(
                url = coverUrl,
                contentDescription = song.name,
                modifier = Modifier
                    .size(largeSizeDp)
                    .zIndex(5f)
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        val l = if (isWideScreen) 0f else lyricAnimProgress.value.coerceIn(0f, 1f)

                        val miniRect = miniBarBoundsInCard.value
                        val miniCx = if (miniRect != Rect.Zero) {
                            miniRect.left + miniStartInsetPx + miniSizePx / 2f
                        } else {
                            miniHPadPx + miniStartInsetPx + miniSizePx / 2f
                        }
                        val miniCy = if (miniRect != Rect.Zero) {
                            miniRect.top + miniRect.height / 2f
                        } else {
                            statusBarPx + miniBarHeightPx / 2f
                        }
                        val topBarCx = topBarCoverStartPx + miniSizePx / 2f

                        val miniScale = (miniSizePx / largeSizePx).coerceIn(0.05f, 1f)
                        val expandedCx = largeCenterX + (topBarCx - largeCenterX) * l
                        val expandedCy = largeCenterY + (topBarCenterYPx - largeCenterY) * l
                        val expandedScale = 1f + (miniScale - 1f) * l

                        val curCx = miniCx + (expandedCx - miniCx) * p
                        val curCy = miniCy + (expandedCy - miniCy) * p
                        val curScale = miniScale + (expandedScale - miniScale) * p

                        val expandedCornerPx = largeCornerPx + (miniCornerPx - largeCornerPx) * l
                        val visualCornerPx = miniCornerPx + (expandedCornerPx - miniCornerPx) * p
                        val unscaledCornerPx = (visualCornerPx / curScale.coerceAtLeast(0.01f))
                            .coerceAtMost(largeSizePx / 2f)

                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        scaleX = curScale
                        scaleY = curScale
                        translationX = curCx - largeSizePx / 2f
                        translationY = curCy - largeSizePx / 2f
                        clip = true
                        shape = RoundedCornerShape(unscaledCornerPx)
                    },
            )
        }
    }
}

/**
 * Melox 风格模糊专辑封面背景层：
 * 底层以主题 surface 兜底，中层 64dp 高斯模糊放大专辑封面，顶层叠加按深/浅主题调校的垂直渐变遮罩保证对比度。
 */
@Composable
private fun BlurredArtworkBackground(
    picUrl: String?,
    isDark: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurUrl = remember(picUrl) { CoverUrls.small(picUrl) }
    val scrimBrush = remember(isDark, surfaceColor) {
        if (isDark) {
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.48f),
                0.55f to Color.Black.copy(alpha = 0.62f),
                1f to Color.Black.copy(alpha = 0.78f),
            )
        } else {
            Brush.verticalGradient(
                0f to surfaceColor.copy(alpha = 0.68f),
                0.55f to surfaceColor.copy(alpha = 0.78f),
                1f to surfaceColor.copy(alpha = 0.90f),
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = mapRangeClamped(progress.value, 0f, 0.25f, 0f, 1f)
            }
            .background(surfaceColor),
    ) {
        if (blurUrl != null) {
            Crossfade(
                targetState = blurUrl,
                animationSpec = NcrustMotion.coverFade(),
                label = "playerBlurBg",
                modifier = Modifier.fillMaxSize(),
            ) { url ->
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(url)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.25f
                            scaleY = 1.25f
                        }
                        .blur(radius = 64.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimBrush),
        )
    }
}

@Composable
private fun PlayerSidePanels(
    lyrics: List<com.takahashirinta.ncrust.lyric.LrcLine>,
    translatedLyrics: List<com.takahashirinta.ncrust.lyric.LrcLine>,
    showTranslation: Boolean,
    lyricsLoading: Boolean,
    positionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    showLyrics: Boolean,
    showQueue: Boolean,
    lyricsLocateTrigger: Int,
    queueSlideProgress: Animatable<Float, AnimationVector1D>,
    playbackQueue: List<SongItem>,
    currentQueueIndex: Int,
    playMode: Int,
    playModeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onSeekToMs: (Long) -> Unit,
    onTogglePlayMode: () -> Unit,
    onSavePlaylist: () -> Unit,
    onClearQueue: () -> Unit,
    onPlayFromQueue: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    queueHeaderHeightPx: Float,
    onQueueHeaderHeightMeasured: (Float) -> Unit,
) {
    val strings = LocalStrings.current
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    Box(modifier = Modifier.fillMaxSize()) {
        // 歌词面板（阶梯显隐避免双面板同时离屏合成）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val q = queueSlideProgress.value
                    alpha = (1f - q * 2f).coerceIn(0f, 1f)
                    translationX = -28f * q
                },
        ) {
            ThresholdScope(condition = { progress.value > 0.7f && showLyrics && !showQueue }) { active ->
                LyricsView(
                    lyrics = lyrics,
                    translatedLyrics = translatedLyrics,
                    showTranslation = showTranslation,
                    positionFlow = positionFlow,
                    isPlaying = isPlaying,
                    isVisible = active,
                    forcedLocateTrigger = lyricsLocateTrigger,
                    onSeekToMs = onSeekToMs,
                    enabled = active,
                    isLoading = lyricsLoading,
                )
            }
        }

        // 播放队列面板
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val q = queueSlideProgress.value
                    alpha = mapRangeClamped(q, 0.2f, 1f, 0f, 1f)
                    translationX = 28f * (1f - q)
                },
        ) {
            ThresholdScope(condition = { progress.value > 0.7f && showQueue }) { queueActive ->
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { onQueueHeaderHeightMeasured(it.height.toFloat()) }
                            .padding(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.queueTitle,
                            color = colorScheme.onSurface,
                            style = MiuixTheme.textStyles.headline1,
                        )
                        Spacer(Modifier.width(NcrustSpacing.Sm))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(NcrustRadius.Pill))
                                .background(colorScheme.primary.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = playbackQueue.size.toString(),
                                color = colorScheme.primary,
                                style = NcrustTypographyTokens.tabular(MiuixTheme.textStyles.footnote1),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                if (!queueActive) return@IconButton
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onTogglePlayMode()
                            },
                        ) {
                            Icon(
                                imageVector = playModeIcon,
                                contentDescription = strings.playModeButton,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(NcrustSize.IconMd),
                            )
                        }
                        if (playbackQueue.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    if (!queueActive) return@IconButton
                                    onSavePlaylist()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistAdd,
                                    contentDescription = strings.saveAsPlaylist,
                                    tint = colorScheme.onSurface,
                                    modifier = Modifier.size(NcrustSize.IconMd),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (!queueActive) return@IconButton
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClearQueue()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = strings.clearQueue,
                                tint = colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(NcrustSize.IconMd),
                            )
                        }
                    }
                    HorizontalDivider(
                        color = colorScheme.dividerLine,
                        modifier = Modifier.padding(horizontal = NcrustSpacing.Lg),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        QueueView(
                            queue = playbackQueue,
                            currentIndex = currentQueueIndex,
                            playMode = playMode,
                            isActive = queueActive,
                            interactive = queueActive,
                            queueHeaderHeightPx = queueHeaderHeightPx,
                            onPlayIndex = onPlayFromQueue,
                            onRemoveIndex = onRemoveFromQueue,
                            onMove = onMoveInQueue,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniProgressHairline(
    progressFlow: StateFlow<Float>,
    modifier: Modifier = Modifier,
) {
    val progress by progressFlow.collectAsState()
    val accent = MiuixTheme.colorScheme.primary
    val track = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(NcrustRadius.Pill))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(accent),
        )
    }
}

/**
 * 将阈值 derivedStateOf 隔离到最小作用域，穿越阈值时只重组叶子而不波及整个 PlayerCard。
 */
@Composable
private fun ThresholdScope(
    condition: () -> Boolean,
    content: @Composable (Boolean) -> Unit,
) {
    val active by remember { derivedStateOf(condition) }
    content(active)
}

/**
 * 折叠态冻结高频进度/位置流，展开恢复活跃时立刻推送最新值。
 */
@Composable
private fun <T> rememberGatedFlow(source: StateFlow<T>, active: Boolean): StateFlow<T> {
    val gated = remember(source) { MutableStateFlow(source.value) }
    LaunchedEffect(source, active) {
        if (!active) return@LaunchedEffect
        gated.value = source.value
        source.collect { gated.value = it }
    }
    return gated
}

/**
 * 切歌防闪黑封面：新图解码完成前的 [COVER_HOLD_MS] 内保留上一张已解码 Bitmap。
 */
@Composable
private fun StableCover(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var previousBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadedUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(url) {
        if (url != loadedUrl) {
            previousBitmap = currentBitmap
            delay(COVER_HOLD_MS)
            if (loadedUrl != url) {
                previousBitmap = null
            }
        }
    }

    val placeholderColor = MiuixTheme.colorScheme.surfaceContainerHigh
    Box(modifier = modifier.background(placeholderColor)) {
        val held = previousBitmap
        if (held != null && loadedUrl != url) {
            Image(
                bitmap = held.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = { result ->
                    loadedUrl = url
                    currentBitmap = runCatching { result.result.drawable.toBitmap() }.getOrNull()
                    previousBitmap = null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
