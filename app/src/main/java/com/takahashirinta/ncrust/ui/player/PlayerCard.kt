package com.takahashirinta.ncrust.ui.player

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MoreHoriz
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.SleepTimer
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.ui.HeightClass
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.components.LocalOverlayBackdrop
import com.takahashirinta.ncrust.ui.components.LocalPageBackdrop
import com.takahashirinta.ncrust.ui.components.rememberOverlayDismissFinished
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import com.takahashirinta.ncrust.ui.tokens.mapRangeClamped
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 悬浮玻璃 MiniPlayer + 模糊封面全屏播放器卡片。
 *
 * - 展开/折叠完全由单一 [progress]（`0f` 折叠 -> `1f` 展开）在 graphicsLayer 中驱动，零逐帧重组；
 * - 折叠态时，浮窗之外区域完全透明且不挂接全屏 pointerInput，不拦截下层列表滚动与导航栏点击；
 * - 封面、标题、播放键和进度轨道独立于端点淡入淡出层，几何读发生在布局、绘制或 graphicsLayer；
 * - 歌词、队列及全屏辅助操作继续按阈值管理输入，折叠态不更新位置文案，只绘制同一条进度轨道。
 */
@Composable
internal fun PlayerCard(
    song: SongItem?,
    isPlaying: Boolean,
    screenHeightPx: Float,
    progress: Animatable<Float, AnimationVector1D>,
    collapsedOffsetY: Float,
    viewportOffset: () -> Offset,
    totalDragDistancePx: Float,
    playbackQueue: List<SongItem> = emptyList(),
    currentQueueIndex: Int = -1,
    playMode: Int = 0,
    onPlayPause: () -> Unit,
    onDismiss: () -> Unit,
    onPlayPrevious: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onPlayFromQueue: (Int) -> Unit = {},
    onMoveInQueue: (List<SongItem>, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    onTogglePlayMode: () -> Unit = {},
    onPlayNothing: () -> Unit = {},
    onSongInfoClick: () -> Unit = {},
    onClearQueue: () -> Unit = {},
    onSavePlaylist: () -> Unit = {},
    onSkipCurrent: (() -> Unit)? = null,
    onFmDislike: (() -> Unit)? = null,
    fmDislikePending: Boolean = false,
    playerViewModel: PlayerViewModel = viewModel(),
) {
    val strings = LocalStrings.current
    val motion by rememberUpdatedState(LocalMotion.current)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = MiuixTheme.colorScheme
    val pageBackdrop = LocalPageBackdrop.current
    val transition = LocalPlayerCoverTransition.current
    val artworkFlight = { transition?.flight?.takeIf { it.source.songId == song?.id } }

    val rawLyrics by playerViewModel.lyrics.collectAsState()
    val translatedLyrics by playerViewModel.translatedLyrics.collectAsState()
    val lyricsSongId by playerViewModel.lyricsSongId.collectAsState()
    val noLyricsSongId by playerViewModel.lyricsNoContentSongId.collectAsState()
    val playingSongId by playerViewModel.currentSongId.collectAsState()
    val lyricsLoading by playerViewModel.lyricsLoading.collectAsState()
    val showTranslation by playerViewModel.showLyricsTranslation.collectAsState()
    val lyrics = rawLyrics.takeIf { lyricsSongId == song?.id }.orEmpty()
    val waitingForLyrics = song != null && (lyricsLoading || (playingSongId != null && playingSongId != song.id))
    val retryLyrics = if (song != null && playingSongId == song.id && noLyricsSongId != song.id) {
        playerViewModel::retryLyrics
    } else null

    val isExpandedFlowActive by remember { derivedStateOf { progress.value >= 0.01f } }
    val gatedPositionFlow = rememberGatedFlow(playerViewModel.currentPosition, isExpandedFlowActive)

    var isInLibrary by remember(song?.id) {
        mutableStateOf(song?.let { LibraryManager.isSongSaved(context, it.id) } ?: false)
    }

    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showQualityPicker by remember(song?.id) { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    val offersFmDislike = onFmDislike != null
    var showFmDislike by remember(song?.id, offersFmDislike) { mutableStateOf(false) }
    val openFmDislike = { showFmDislike = true }
    val openQualityPicker = { if (progress.value > 0.9f) showQualityPicker = true }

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
            animationSpec = motion.tween(MotionTransition.PanelEnter),
        )
    }

    val panelOpen = showLyrics || showQueue

    LaunchedEffect(panelOpen, isWideScreen) {
        val target = if (!isWideScreen && panelOpen) 1f else 0f
        if (target == 1f) {
            lyricAnimProgress.animateTo(
                1f,
                motion.tween(MotionTransition.PanelEnter),
            )
        } else {
            lyricAnimProgress.animateTo(0f, motion.tween(MotionTransition.PanelExit, FastOutSlowInEasing))
        }
    }

    LaunchedEffect(showQueue) {
        queueSlideProgress.animateTo(
            targetValue = if (showQueue) 1f else 0f,
            animationSpec = motion.tween(MotionTransition.PanelEnter),
        )
    }

    val toggleLyrics: () -> Unit = {
        showQueue = false
        showLyrics = !showLyrics
    }
    val showCover: () -> Unit = { showLyrics = false }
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
    var cardCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val cardSize = remember { mutableStateOf(IntSize.Zero) }
    val fullTitle = remember { PlayerSharedAnchor() }
    val panelTitle = remember { PlayerSharedAnchor() }
    val fullPlayMode = remember { PlayerSharedAnchor() }
    val fullPlay = remember { PlayerSharedAnchor() }
    val fullNext = remember { PlayerSharedAnchor() }
    val fullSeek = remember { PlayerSharedAnchor() }
    val artist = song?.artists?.joinToString(" / ") { it.name }.orEmpty()
    val styles = MiuixTheme.textStyles
    val titleStyle = if (isShortNarrow) styles.title4 else styles.title3
    val titleGap = 2.dp
    val narrowContentSize = remember { mutableStateOf(IntSize.Zero) }
    val readProgress = { progress.value.coerceIn(0f, 1f) }
    val sheetOffset = { collapsedOffsetY * (1f - readProgress()) }
    fun miniGeometry() = with(density) { miniPlayerGeometry(cardSize.value, statusBarPx) }
    fun Rect.toExpandedViewport() = translate(Offset(0f, collapsedOffsetY))
    fun sharedBounds(mini: Rect, full: PlayerSharedAnchor): Rect =
        lerp(mini.toExpandedViewport(), full.or(mini.toExpandedViewport()), readProgress())
    val narrowTopBarHeightPx = remember { mutableFloatStateOf(0f) }
    val narrowTitleHeightPx = remember { mutableFloatStateOf(0f) }
    val narrowControlsHeightPx = remember { mutableFloatStateOf(0f) }
    val wideCoverBoxSize = remember { mutableStateOf(IntSize.Zero) }
    val wideCoverBoxPos = remember { mutableStateOf(Offset.Zero) }
    val panelBoundsInCard = remember { mutableStateOf(Rect.Zero) }
    val coverDragBottomPx = remember { mutableFloatStateOf(0f) }

    var isDraggingPlayer by remember { mutableStateOf(false) }
    var isDraggingMini by remember { mutableStateOf(false) }
    val attachRootDrag by remember(progress, hasSong) {
        derivedStateOf { hasSong && (progress.value > 0.01f || isDraggingPlayer) }
    }

    val showLyricsRef by rememberUpdatedState(showLyrics)
    val showQueueRef by rememberUpdatedState(showQueue)
    val dragDistRef by rememberUpdatedState(dragDist)

    val wideScreenRef by rememberUpdatedState(isWideScreen)
    val currentSongId by rememberUpdatedState(song?.id)
    val topDragLimitRef by rememberUpdatedState(statusBarPx + with(density) { 56.dp.toPx() })
    fun Modifier.playerVerticalDrag(fromMiniBar: Boolean): Modifier = pointerInput(fromMiniBar) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = progress.value
            if (fromMiniBar && start >= 0.26f || !fromMiniBar && start < 0.5f) return@awaitEachGesture
            if (!fromMiniBar) {
                val panelOpenNow = showLyricsRef || showQueueRef
                val panel = panelBoundsInCard.value
                val bottom = if (panelOpenNow && !wideScreenRef) topDragLimitRef else coverDragBottomPx.floatValue
                if (down.position.y > bottom || (panelOpenNow && panel.contains(down.position))) {
                    return@awaitEachGesture
                }
            }

            var next = start
            var returnGeneration: Long? = null
            fun moveBy(delta: Float) {
                next = (next - delta / dragDistRef).coerceIn(0f, 1f)
                val target = next
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { progress.snapTo(target) }
            }
            val slop = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                if ((fromMiniBar && overSlop < 0f) || (!fromMiniBar && overSlop > 0f)) {
                    change.consume()
                    isDraggingPlayer = true
                    isDraggingMini = fromMiniBar
                    next = progress.value
                    if (!fromMiniBar) returnGeneration = transition?.beginReturn(currentSongId)
                    moveBy(overSlop)
                }
            } ?: return@awaitEachGesture
            val completed = verticalDrag(slop.id) { change ->
                val dy = change.positionChange().y
                change.consume()
                moveBy(dy)
            }
            val shouldExpand = if (!completed) !fromMiniBar else if (fromMiniBar) next > 0.25f else next > 0.85f
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    progress.animateTo(
                        if (shouldExpand) 1f else 0f,
                        if (shouldExpand) motion.tween(MotionTransition.PlayerExpand)
                        else motion.tween(MotionTransition.PlayerCollapse, FastOutSlowInEasing),
                    )
                } finally {
                    returnGeneration?.let { transition?.clear(it, keepReturn = progress.value == 1f) }
                    isDraggingPlayer = false
                    isDraggingMini = false
                }
            }
        }
    }

    val miniCardShape = remember { GlassShape(NcrustRadius.GlassCard) }
    val miniFallbackShape = remember { RoundedCornerShape(NcrustRadius.GlassCard) }
    val miniBarAlpha = { (1f - progress.value * 4f).coerceIn(0f, 1f) }
    val chromeFlight = Modifier.playerDepthFlight(readProgress, sheetOffset, travel = 32.dp)
    val panelFlight = Modifier.playerDepthFlight(readProgress, sheetOffset, travel = 72.dp, minScale = 0.72f)
    val progressVisible by remember(progress) { derivedStateOf { progress.value > 0.12f } }
    val fullControlsEnabled by remember(progress) { derivedStateOf { progress.value > 0.9f } }
    val openMiniPlayer: () -> Unit = {
        coroutineScope.launch { progress.animateTo(1f, motion.tween(MotionTransition.PlayerExpand)) }
    }

    val playModeIcon = when (playMode) {
        QueueModes.SINGLE -> Icons.Rounded.RepeatOne
        QueueModes.SHUFFLE -> Icons.Rounded.Shuffle
        QueueModes.LINE -> Icons.Rounded.TrendingFlat
        QueueModes.INFINITY -> Icons.Rounded.AllInclusive
        else -> Icons.Rounded.Repeat
    }
    val fullControls: @Composable () -> Unit = {
        FullPlayerControls(
            showQueue = showQueue,
            positionFlow = gatedPositionFlow, durationFlow = playerViewModel.duration,
            qualityIndexFlow = playerViewModel.currentQualityIndex, qualityOptions = strings.qualityOptions,
            trialFlow = playerViewModel.currentIsTrial, onPlayPrevious = onPlayPrevious,
            onToggleQueue = toggleQueue,
            onAddToLibrary = onToggleLibrary, isInLibrary = isInLibrary, onOpenQualityPicker = openQualityPicker,
            onOpenSleepTimer = { showSleepTimer = true },
            onSkipOrDislike = if (offersFmDislike) openFmDislike else onSkipCurrent,
            offersFmDislike = offersFmDislike,
            previousEnabled = playMode != QueueModes.INFINITY,
            compact = isShortNarrow, tiny = isTinyNarrow, landscape = isWideScreen,
            enabled = fullControlsEnabled && !isDraggingPlayer,
            chromeFlight = chromeFlight,
            cardCoordinates = { cardCoordinates }, fullPlayMode = fullPlayMode,
            fullPlay = fullPlay, fullNext = fullNext, fullSeek = fullSeek,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { cardSize.value = it }
            .onGloballyPositioned { cardCoordinates = it }
            .then(if (attachRootDrag) Modifier.playerVerticalDrag(fromMiniBar = false) else Modifier),
    ) {
        // 2. 全屏展开内容层（窄屏 / 宽屏双栏）
        if (hasSong) {
            if (isWideScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .layout { measurable, constraints ->
                                val width = (constraints.maxWidth * (1f - 0.52f * wideSplit.value)).roundToInt()
                                val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                layout(width, child.height) { child.place(0, 0) }
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = NcrustSpacing.Md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerCollapseButton(progress, chromeFlight, onDismiss)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .onSizeChanged { wideCoverBoxSize.value = it }
                                .onGloballyPositioned { coords ->
                                    val card = cardCoordinates?.takeIf { it.isAttached }
                                    if (card != null) wideCoverBoxPos.value = card.localPositionOf(coords, Offset.Zero)
                                },
                        )

                        PlayerTitleSlot(song.name, artist, titleStyle, styles.body2, titleGap,
                            Modifier.fillMaxWidth().padding(horizontal = NcrustSpacing.Xl)
                                .then(fullTitle.capture { cardCoordinates }))
                        Spacer(Modifier.height(NcrustSpacing.Md))

                        fullControls()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                val card = cardCoordinates?.takeIf { it.isAttached }
                                if (card != null) panelBoundsInCard.value = card.localBoundingBoxOf(coords, clipBounds = false)
                            }
                            .graphicsLayer {
                                alpha = mapRangeClamped(wideSplit.value, 0.2f, 1f, 0f, 1f)
                            },
                    ) {
                        PlayerSidePanels(
                            modifier = panelFlight,
                            lyrics = lyrics,
                            translatedLyrics = translatedLyrics,
                            showTranslation = showTranslation,
                            lyricsLoading = waitingForLyrics,
                            onRetryLyrics = retryLyrics,
                            onShowCover = showCover,
                            positionFlow = gatedPositionFlow,
                            isPlaying = isPlaying,
                            progress = progress,
                            retainDuringDrag = isDraggingPlayer,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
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
                        .onSizeChanged { narrowContentSize.value = it },
                ) {
                    // 顶栏（歌词/队列展开时显示歌名，左侧留 60dp 给停靠的小封面）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .align(Alignment.TopStart)
                            .onSizeChanged { narrowTopBarHeightPx.floatValue = it.height.toFloat() }
                            .padding(horizontal = NcrustSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerTitleSlot(song.name, artist, styles.headline2, styles.footnote1, 0.dp,
                            Modifier.weight(1f).padding(start = 60.dp, end = NcrustSpacing.Sm)
                                .then(panelTitle.capture { cardCoordinates }))

                        PlayerCollapseButton(progress, chromeFlight, onDismiss)
                    }

                    // 中间面板：歌词 / 播放队列
                    val topBarDp = with(density) { narrowTopBarHeightPx.floatValue.toDp().coerceAtLeast(56.dp) }
                    val controlsDp = with(density) { narrowControlsHeightPx.floatValue.toDp().coerceAtLeast(180.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topBarDp, bottom = controlsDp)
                            .onGloballyPositioned { coords ->
                                val card = cardCoordinates?.takeIf { it.isAttached }
                                if (card != null) panelBoundsInCard.value = card.localBoundingBoxOf(coords, clipBounds = false)
                            }
                            .graphicsLayer {
                                alpha = mapRangeClamped(lyricAnimProgress.value, 0.2f, 1f, 0f, 1f)
                            },
                    ) {
                        PlayerSidePanels(
                            modifier = panelFlight,
                            lyrics = lyrics,
                            translatedLyrics = translatedLyrics,
                            showTranslation = showTranslation,
                            lyricsLoading = waitingForLyrics,
                            onRetryLyrics = retryLyrics,
                            onShowCover = showCover,
                            positionFlow = gatedPositionFlow,
                            isPlaying = isPlaying,
                            progress = progress,
                            retainDuringDrag = isDraggingPlayer,
                            showLyrics = showLyrics,
                            showQueue = showQueue,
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
                        )
                    }

                    // 底部区：歌曲信息 + 播放控制
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                    ) {
                        PlayerTitleSlot(song.name, artist, titleStyle, styles.body2, titleGap,
                            Modifier.fillMaxWidth()
                                .onSizeChanged { narrowTitleHeightPx.floatValue = it.height.toFloat() }
                                .padding(
                                    horizontal = if (isShortNarrow) NcrustSpacing.Lg else NcrustSpacing.Xxl,
                                    vertical = if (isShortNarrow) NcrustSpacing.Xs else NcrustSpacing.Md,
                                ).then(fullTitle.capture { cardCoordinates }))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { narrowControlsHeightPx.floatValue = it.height.toFloat() },
                        ) {
                            fullControls()
                        }
                    }
                }
            }
        }

        // 透明图层仍会参与命中测试；全屏时移除 MiniPlayer 手势节点和玻璃采样。
        ThresholdScope(condition = { progress.value < 0.26f || isDraggingPlayer }) { renderMini ->
        if (renderMini) Box(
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
                        .widthIn(max = NcrustSize.MiniPlayerWideMaxWidth)
                        .fillMaxWidth()
                        .height(NcrustSize.MiniPlayerHeight)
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
                            if (hasSong) openMiniPlayer() else onPlayNothing()
                        },
                ) {
                    if (hasSong) {
                        // Only a return to a real list card needs a second mini artwork. That
                        // flight must land on the source card rather than teleport to the mini bar.
                        artworkFlight()?.takeIf { it.returning }?.let { returning ->
                            Image(returning.source.preview, null, Modifier.align(Alignment.CenterStart)
                                .padding(start = NcrustSpacing.Md).size(NcrustSize.ArtworkMini)
                                .clip(RoundedCornerShape(NcrustRadius.MiniArtwork)), contentScale = ContentScale.Crop)
                        }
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

        }

        if (song != null) {
            val transport = fullTransportSizes(isShortNarrow, isWideScreen)
            val miniDrag = Modifier.playerVerticalDrag(fromMiniBar = true)
            val miniTitleScale = (styles.body2.fontSize.value / titleStyle.fontSize.value).coerceIn(.5f, .85f)
            val fallbackTitleHeight = with(density) { 48.dp.toPx() }
            SlimProgressBar(
                progressFlow = playerViewModel.progress,
                durationFlow = playerViewModel.duration,
                isBufferingFlow = playerViewModel.isBuffering,
                onSeek = { ratio ->
                    val dur = playerViewModel.duration.value
                    if (dur > 0) playerViewModel.seekTo((ratio * dur).toLong())
                },
                modifier = Modifier.zIndex(2f).placePlayerElement({ sharedBounds(miniGeometry().seek, fullSeek) }, sheetOffset),
                horizontalPadding = 0.dp,
                isProgressVisible = progressVisible,
                seekEnabled = fullControlsEnabled,
                expansion = readProgress,
            )
            ThresholdScope(condition = { progress.value < .26f || isDraggingMini }) { miniInput ->
                val miniGesture = if (miniInput) miniDrag else Modifier
                SharedPlayerTitle(
                    title = song.name, artist = artist, titleStyle = titleStyle, artistStyle = styles.body2, gap = titleGap,
                    progress = readProgress, onSongInfoClick = onSongInfoClick, onOpenMini = openMiniPlayer,
                    canOpenInfo = { progress.value > .9f && (isWideScreen || !panelOpen) && artworkFlight()?.returning != true },
                    canOpenMini = {
                        val flight = artworkFlight()
                        progress.value < .05f && flight?.returning != true && flight?.source?.labelBounds == null
                    },
                    miniDrag = miniGesture,
                    trialFlow = playerViewModel.currentIsTrial,
                    placement = { p ->
                        val full = fullTitle.bounds
                        playerTitlePlacement(p, miniGeometry().title.toExpandedViewport(), full, panelTitle.bounds,
                            if (isWideScreen) 0f else lyricAnimProgress.value, miniTitleScale,
                            full.height.takeIf { it > 0f } ?: fallbackTitleHeight, artworkFlight(), viewportOffset())
                    },
                    sheetOffset = sheetOffset,
                    modifier = Modifier.zIndex(6f),
                )
                SharedTransportButton(
                    image = playModeIcon, label = strings.playModeButton,
                    miniIconSize = NcrustSize.IconSm, fullIconSize = NcrustSize.IconMd,
                    progress = readProgress, bounds = { sharedBounds(miniGeometry().playMode, fullPlayMode) },
                    sheetOffset = sheetOffset, onClick = onTogglePlayMode, miniDrag = miniGesture,
                    modifier = Modifier.zIndex(7f), stateLabel = strings.playModeLabels.getOrNull(playMode),
                    interactionEnabled = !isDraggingPlayer,
                )
                SharedTransportButton(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (isPlaying) strings.pauseButton else strings.playButton, 26.dp, transport.playIcon, readProgress,
                    { sharedBounds(miniGeometry().play, fullPlay) }, sheetOffset, onPlayPause, miniGesture,
                    modifier = Modifier.zIndex(7f), primary = true)
                SharedTransportButton(Icons.Rounded.SkipNext, strings.nextButton, 24.dp, transport.sideIcon, readProgress,
                    { sharedBounds(miniGeometry().next, fullNext) }, sheetOffset, onPlayNext, miniGesture,
                    modifier = Modifier.zIndex(7f))
            }
        }

        // 4. 共享元素封面图层（GPU 零重组缩放 + 同心圆角平滑插值，始终居于前景层）
        if (hasSong) {
            val miniSizePx = with(density) { NcrustSize.ArtworkMini.roundToPx().toFloat() }
            val topBarCoverStartPx = with(density) { NcrustSpacing.Lg.toPx() }
            val topBarCenterYPx = statusBarPx + with(density) { 28.dp.toPx() }
            val narrowSideInsetPx = with(density) { NcrustSpacing.Xxl.toPx() }
            val miniCornerPx = with(density) { NcrustRadius.MiniArtwork.toPx() }
            val largeCornerPx = with(density) { NcrustRadius.Card.toPx() }

            fun coverGeometry(): CoverGeometry = if (isWideScreen) {
                val boxSize = wideCoverBoxSize.value
                val boxPos = wideCoverBoxPos.value
                CoverGeometry(
                    sizePx = (minOf(boxSize.width, boxSize.height) - narrowSideInsetPx * 2f).coerceAtLeast(miniSizePx),
                    centerXPx = boxPos.x + boxSize.width / 2f,
                    centerYPx = boxPos.y + boxSize.height / 2f,
                )
            } else {
                val content = narrowContentSize.value
                val innerW = (content.width.toFloat() - narrowSideInsetPx * 2f).coerceAtLeast(miniSizePx)
                val topBarBottom = narrowTopBarHeightPx.floatValue.coerceAtLeast(with(density) { 56.dp.toPx() })
                val geo = narrowCoverGeometry(
                    availableWidthPx = innerW,
                    contentHeightPx = content.height.toFloat(),
                    topBarBottomPx = topBarBottom,
                    controlsHeightPx = narrowControlsHeightPx.floatValue,
                    titleReservePx = narrowTitleHeightPx.floatValue,
                    minGapPx = with(density) { (if (isShortNarrow) 8.dp else 16.dp).toPx() },
                    preferredCenterYPx = topBarBottom + with(density) { 16.dp.toPx() } + innerW / 2f,
                )
                CoverGeometry(geo.sizePx.coerceAtLeast(miniSizePx), narrowSideInsetPx + geo.centerXPx, statusBarPx + geo.centerYPx)
            }

            val previewUrl = CoverUrls.small(song.album?.picUrl)
            PlayerArtwork(
                url = CoverUrls.large(song.album?.picUrl),
                previewUrl = previewUrl,
                selectedPreview = transition?.previewFor(song.id, previewUrl),
                flight = artworkFlight(),
                expanded = { progress.value >= 1f },
                contentDescription = song.name,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val geo = coverGeometry()
                        val side = geo.sizePx.roundToInt().coerceIn(1, minOf(constraints.maxWidth, constraints.maxHeight).coerceAtLeast(1))
                        val child = measurable.measure(Constraints.fixed(side, side))
                        coverDragBottomPx.floatValue = geo.centerYPx + side / 2f
                        layout(side, side) { child.place(0, 0) }
                    }
                    .zIndex(5f)
                    .graphicsLayer {
                        val geo = coverGeometry()
                        val largeSizePx = size.width.coerceAtLeast(1f)
                        val p = progress.value.coerceIn(0f, 1f)
                        val l = if (isWideScreen) 0f else lyricAnimProgress.value.coerceIn(0f, 1f)

                        val mini = miniGeometry().artworkCenter
                        val topBarCx = topBarCoverStartPx + miniSizePx / 2f

                        val miniScale = (miniSizePx / largeSizePx).coerceIn(0.05f, 1f)
                        val expandedCx = geo.centerXPx + (topBarCx - geo.centerXPx) * l
                        val expandedCy = geo.centerYPx + (topBarCenterYPx - geo.centerYPx) * l
                        val expandedScale = 1f + (miniScale - 1f) * l

                        val flight = artworkFlight()
                        val origin = flight?.boundsAt(p)
                        val t = flight?.fraction(p) ?: p
                        val viewport = viewportOffset()
                        val cardOffsetY = sheetOffset()
                        val sourceCx = origin?.let { it.center.x - viewport.x } ?: mini.x
                        val sourceCy = origin?.let { it.center.y - viewport.y } ?: mini.y + collapsedOffsetY
                        val curCx = sourceCx + (expandedCx - sourceCx) * t
                        val curCy = sourceCy + (expandedCy - sourceCy) * t - cardOffsetY
                        val sourceScale = origin?.let { it.width / largeSizePx } ?: miniScale
                        val curScale = sourceScale + (expandedScale - sourceScale) * t

                        val expandedCornerPx = largeCornerPx + (miniCornerPx - largeCornerPx) * l
                        val sourceCornerPx = flight?.cornerAt(p) ?: miniCornerPx
                        val visualCornerPx = sourceCornerPx + (expandedCornerPx - sourceCornerPx) * t
                        val unscaledCornerPx = (visualCornerPx / curScale.coerceAtLeast(0.01f))
                            .coerceAtMost(largeSizePx / 2f)

                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        scaleX = curScale
                        scaleY = curScale
                        translationX = curCx - largeSizePx / 2f
                        translationY = curCy - largeSizePx / 2f
                        clip = true
                        shape = RoundedCornerShape(unscaledCornerPx)
                    }
                    .then(if (fullControlsEnabled && !isDraggingPlayer) Modifier.clickable(
                        interactionSource = null, indication = null, role = Role.Button,
                        onClickLabel = if (showLyrics) strings.playerActions.showCover else strings.playerActions.showLyrics,
                    ) {
                        if (progress.value > 0.9f && artworkFlight()?.returning != true) toggleLyrics()
                    } else Modifier),
            )
        }
    }

    val qualityBackdrop = LocalOverlayBackdrop.current
    val finishQualityDismiss = rememberOverlayDismissFinished(showQualityPicker)
    GlassDialog(
        show = showQualityPicker,
        backdrop = qualityBackdrop,
        title = strings.qualitySectionTitle,
        onDismissRequest = { showQualityPicker = false },
        onDismissFinished = finishQualityDismiss,
    ) {
        val qualityIndex by playerViewModel.currentQualityIndex.collectAsStateWithLifecycle()
        strings.qualityOptions.forEachIndexed { index, label ->
            RadioButtonPreference(title = label, selected = index == qualityIndex, onClick = {
                showQualityPicker = false
                if (index != qualityIndex) playerViewModel.switchCurrentSongQuality(index)
            })
        }
    }
    PlayerSleepTimerDialog(showSleepTimer, { showSleepTimer = false }) { playerViewModel.pausePlayback() }
    PlayerFmDislikeDialog(
        show = showFmDislike && hasSong && offersFmDislike,
        onDismiss = { showFmDislike = false },
        onSkip = onSkipCurrent,
        onFmDislike = onFmDislike?.takeUnless { fmDislikePending },
    )
}

@Composable
private fun PlayerSleepTimerDialog(show: Boolean, onDismiss: () -> Unit, onFinish: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    GlassDialog(
        show = show,
        backdrop = LocalOverlayBackdrop.current,
        title = strings.sleepTimer,
        onDismissRequest = onDismiss,
        onDismissFinished = rememberOverlayDismissFinished(show),
    ) {
        val minutes by SleepTimer.selectedMinutes.collectAsStateWithLifecycle()
        if (minutes > 0) {
            val remaining by SleepTimer.remainingMs.collectAsStateWithLifecycle()
            Text(strings.sleepTimerActive(SleepTimer.formatRemaining(remaining)),
                color = colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.body2)
        }
        (listOf(0) + SleepTimer.minuteOptions).forEach { option ->
            RadioButtonPreference(
                title = if (option == 0) strings.sleepTimerOff else strings.sleepTimerMinutes(option),
                selected = option == minutes,
                onClick = {
                    if (option == 0) SleepTimer.cancel() else SleepTimer.start(option, onFinish)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun PlayerFmDislikeDialog(show: Boolean, onDismiss: () -> Unit, onSkip: (() -> Unit)?, onFmDislike: (() -> Unit)?) {
    val strings = LocalStrings.current
    GlassDialog(
        show = show,
        backdrop = LocalOverlayBackdrop.current,
        title = strings.playerActions.dislike,
        summary = if (onFmDislike != null) strings.playerActions.fmDislikeSummary else strings.playerActions.skipSummary,
        onDismissRequest = onDismiss,
        onDismissFinished = rememberOverlayDismissFinished(show),
    ) {
        val pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f)
        Column(verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm)) {
            if (onFmDislike != null) {
                GlassDialogButton(
                    onClick = { onDismiss(); onFmDislike() },
                    modifier = Modifier.fillMaxWidth(),
                    pressedColor = pressedColor,
                ) {
                    Text(strings.playerActions.fmDislike, style = MiuixTheme.textStyles.button)
                }
            }
            if (onSkip != null) {
                GlassDialogButton(
                    onClick = { onDismiss(); onSkip() },
                    modifier = Modifier.fillMaxWidth(),
                    pressedColor = pressedColor,
                ) {
                    Text(strings.playerActions.skipOnce, style = MiuixTheme.textStyles.button)
                }
            }
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), pressedColor = pressedColor) {
                Text(strings.cancel, style = MiuixTheme.textStyles.button)
            }
        }
    }
}

/**
 * 缓存预模糊的小图，避免每帧对全屏图层做模糊。
 */
@Composable
internal fun BlurredArtworkBackground(
    picUrl: String?,
    isDark: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val context = LocalContext.current
    val bitmap = key(picUrl, context) {
        val current by produceState(initialValue = ArtworkBlurCache.peek(picUrl)) {
            if (value == null && !picUrl.isNullOrBlank()) value = ArtworkBlurCache.loadOrBlur(context, picUrl)
        }
        current
    }
    val initialBitmap = remember(picUrl, context) { bitmap }
    val artworkOpacity = remember(picUrl, context) { Animatable(if (initialBitmap != null) 1f else 0f) }
    val motion = LocalMotion.current
    LaunchedEffect(artworkOpacity, bitmap) {
        if (bitmap != null && bitmap !== initialBitmap) {
            artworkOpacity.animateTo(1f, motion.tween(MotionTransition.ContentFade))
        }
    }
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

    Box(Modifier.fillMaxSize().drawWithCache {
        val output = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val crop = bitmap?.takeIf { output.width > 0 && output.height > 0 }?.let { image ->
            val scale = maxOf(output.width.toFloat() / image.width, output.height.toFloat() / image.height)
            IntSize((output.width / scale).roundToInt().coerceIn(1, image.width),
                (output.height / scale).roundToInt().coerceIn(1, image.height))
        }
        val offset = if (bitmap == null || crop == null) IntOffset.Zero
            else IntOffset((bitmap.width - crop.width) / 2, (bitmap.height - crop.height) / 2)
        onDrawBehind {
            // 先画主题底，再调制小图与遮罩透明度，不分配全屏离屏缓冲。
            val surfaceOpacity = mapRangeClamped(progress.value, 0.02f, 0.85f, 0f, 1f)
            drawRect(surfaceColor, alpha = surfaceOpacity)
            if (bitmap != null && crop != null) {
                val imageOpacity = surfaceOpacity * artworkOpacity.value
                if (imageOpacity > 0f) {
                    drawImage(bitmap, srcOffset = offset, srcSize = crop, dstSize = output, alpha = imageOpacity)
                    drawRect(scrimBrush, alpha = imageOpacity)
                }
            }
        }
    })
}

private const val FULL_PLAYER_FLIGHT_START = 0.22f

private fun Modifier.playerDepthFlight(
    expansion: () -> Float,
    sheetOffset: () -> Float,
    travel: Dp,
    minScale: Float = 0.78f,
): Modifier = graphicsLayer {
    val depth = mapRangeClamped(expansion(), FULL_PLAYER_FLIGHT_START, 1f, 1f, 0f)
    val retreat = depth * depth * (3f - 2f * depth)
    // Cancel the sheet's downward motion so exclusive elements retreat upward in the viewport.
    translationY = -sheetOffset() - travel.toPx() * retreat
    scaleX = 1f - (1f - minScale) * retreat
    scaleY = scaleX
    alpha = 1f - retreat
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

@Composable
private fun PlayerCollapseButton(
    progress: Animatable<Float, AnimationVector1D>,
    flight: Modifier,
    onDismiss: () -> Unit,
) {
    ThresholdScope(condition = { progress.value > 0.7f }) { enabled ->
        IconButton(onClick = onDismiss, enabled = enabled, modifier = flight) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = LocalStrings.current.collapsePlayer,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(NcrustSize.IconLg),
            )
        }
    }
}

@Composable
private fun PlayerSidePanels(
    modifier: Modifier,
    lyrics: List<com.takahashirinta.ncrust.lyric.LrcLine>,
    translatedLyrics: List<com.takahashirinta.ncrust.lyric.LrcLine>,
    showTranslation: Boolean,
    lyricsLoading: Boolean,
    onRetryLyrics: (() -> Unit)?,
    onShowCover: () -> Unit,
    positionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    retainDuringDrag: Boolean,
    showLyrics: Boolean,
    showQueue: Boolean,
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
    onMoveInQueue: (List<SongItem>, Int, Int, Int) -> Unit,
) {
    val strings = LocalStrings.current
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val expanded by remember(progress) { derivedStateOf { progress.value > 0f } }
    // Keep scroll state even if a held gesture reaches zero and then reverses.
    if (!expanded && !retainDuringDrag) return
    Box(modifier = Modifier.fillMaxSize().then(modifier)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val q = queueSlideProgress.value
                    alpha = (1f - q * 2f).coerceIn(0f, 1f)
                    translationX = -28f * q
                },
        ) {
            if (showLyrics) {
                ThresholdScope(condition = { progress.value > 0.9f && queueSlideProgress.value <= 0.2f }) { expandedForTouch ->
                    val active = expandedForTouch && !retainDuringDrag && !showQueue
                    // 子级先消费歌词行点击或滚动；未命中的轻点交给背景。保留独立歌词行的语义节点。
                    Box(Modifier.fillMaxSize().then(if (active) Modifier.clickable(
                        interactionSource = null, indication = null, role = Role.Button,
                        onClickLabel = strings.playerActions.showCover,
                        onClick = { if (progress.value > 0.9f && queueSlideProgress.value <= 0.2f) onShowCover() },
                    ).semantics { contentDescription = strings.playerActions.showCover } else Modifier)) {
                        LyricsView(
                            lyrics = lyrics,
                            translatedLyrics = translatedLyrics,
                            showTranslation = showTranslation,
                            positionFlow = positionFlow,
                            isPlaying = isPlaying,
                            isVisible = true,
                            onSeekToMs = onSeekToMs,
                            enabled = active,
                            isLoading = lyricsLoading,
                            onRetry = onRetryLyrics,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val q = queueSlideProgress.value
                alpha = mapRangeClamped(q, 0.2f, 1f, 0f, 1f)
                translationX = 28f * (1f - q)
            },
        ) {
            // Wait until the queue has entered the viewport before placing its semantic nodes.
            ThresholdScope(condition = { queueSlideProgress.value > 0.25f }) { visible ->
                if (!visible) return@ThresholdScope
                ThresholdScope(condition = { progress.value > 0.7f && showQueue }) { queueActive ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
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
                            enabled = queueActive,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onTogglePlayMode()
                            },
                        ) {
                            Icon(
                                imageVector = playModeIcon,
                                contentDescription = strings.playModeLabels.getOrElse(playMode) { strings.playModeButton },
                                tint = colorScheme.primary,
                                modifier = Modifier.size(NcrustSize.IconMd),
                            )
                        }
                        if (playbackQueue.isNotEmpty()) {
                            QueueActions(queueActive, onSavePlaylist = onSavePlaylist, onClearQueue = onClearQueue)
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
                            isActive = showQueue,
                            interactive = queueActive,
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
private fun QueueActions(active: Boolean, onSavePlaylist: () -> Unit, onClearQueue: () -> Unit) {
    val strings = LocalStrings.current
    val canSave by PlaylistManager.enabled.collectAsStateWithLifecycle()
    val backdrop = LocalOverlayBackdrop.current
    var showMenu by remember(active) { mutableStateOf(false) }
    var confirmClear by remember(active) { mutableStateOf(false) }
    var afterMenu by remember(active) { mutableStateOf<(() -> Unit)?>(null) }
    Box {
        IconButton(enabled = active, onClick = { if (afterMenu == null) showMenu = true }) {
            Icon(Icons.Rounded.MoreHoriz, contentDescription = "${strings.queueTitle} · ${strings.playlists.manage}")
        }
        OverlayCascadingListPopup(
            show = showMenu,
            entries = listOf(DropdownEntry(buildList {
                if (canSave) add(DropdownItem(strings.saveAsPlaylist, onClick = {
                    afterMenu = onSavePlaylist
                    showMenu = false
                }))
                add(DropdownItem(strings.clearQueue, onClick = {
                    afterMenu = { confirmClear = true }
                    showMenu = false
                }))
            })),
            onDismissRequest = { showMenu = false },
            // 退场的菜单仍占据根浮层，移除后才把输入交给下一层。
            onDismissFinished = rememberOverlayDismissFinished(showMenu) {
                val action = afterMenu
                afterMenu = null
                if (active) action?.invoke()
            },
            alignment = PopupPositionProvider.Align.End,
            surface = glassSurface(backdrop, GlassPopupDefaults.visuals()),
        )
    }
    GlassDialog(
        show = confirmClear,
        backdrop = backdrop,
        title = strings.clearQueue,
        onDismissRequest = { confirmClear = false },
        onDismissFinished = rememberOverlayDismissFinished(confirmClear),
    ) {
        val pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm)) {
            GlassDialogButton(
                onClick = { confirmClear = false },
                modifier = Modifier.weight(1f),
                pressedColor = pressedColor,
            ) {
                Text(strings.cancel, style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    confirmClear = false
                    onClearQueue()
                },
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f),
                pressedColor = pressedColor,
            ) {
                Text(strings.clearQueue, style = MiuixTheme.textStyles.button)
            }
        }
    }
}

/**
 * 将阈值 derivedStateOf 隔离到最小作用域，穿越阈值时只重组叶子而不波及整个 PlayerCard。
 */
@Composable
internal fun ThresholdScope(
    condition: () -> Boolean,
    content: @Composable (Boolean) -> Unit,
) {
    val latestCondition by rememberUpdatedState(condition)
    val active by remember { derivedStateOf { latestCondition() } }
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

/** 折叠时使用列表预览；展开后再请求大图，不额外复制解码后的 Bitmap。 */
@Composable
private fun PlayerArtwork(
    url: String?,
    previewUrl: String?,
    selectedPreview: ImageBitmap?,
    flight: PlayerCoverFlight?,
    expanded: () -> Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var fullLoaded by remember(url) { mutableStateOf(false) }
    var thumbLoaded by remember(previewUrl) { mutableStateOf(false) }
    val cachedPreview = remember(context, previewUrl) { cachedSongArtwork(context, previewUrl) }
    val miniaturePx = with(LocalDensity.current) { (NcrustSize.ArtworkMini * 2).roundToPx() }
    val thumbRequest = remember(context, previewUrl, miniaturePx) {
        ImageRequest.Builder(context).data(previewUrl).diskCacheKey(previewUrl)
            .size(miniaturePx).crossfade(false).build()
    }
    val detailRequest = remember(context, url) {
        ImageRequest.Builder(context).data(url).diskCacheKey(url).crossfade(false).build()
    }
    Box(modifier.background(MiuixTheme.colorScheme.surfaceContainer).semantics {
        if (contentDescription != null) this.contentDescription = contentDescription
    }, contentAlignment = Alignment.Center) {
        // 已选中的预览从起飞一直保留到大图解码完成，列表卸载或缓存淘汰不影响交接。
        val preview = flight?.source?.preview ?: selectedPreview ?: cachedPreview
        val useDetail = flight == null || flight.returning
        if (!fullLoaded || !useDetail) {
            if (preview != null) {
                Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                if (flight != null || !thumbLoaded) {
                    Icon(Icons.Default.MusicNote, null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (flight == null && previewUrl != null) {
                    AsyncImage(thumbRequest, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        onSuccess = { thumbLoaded = true })
                }
            }
        }
        ThresholdScope(condition = expanded) { showDetail ->
            if (useDetail && url != null && (showDetail || fullLoaded)) {
                AsyncImage(
                    model = detailRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { fullLoaded = true },
                )
            }
        }
    }
}
