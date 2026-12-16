package com.takahashirinta.ncrust.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark

@Composable
fun PlayerCardOverlay(
    song: SongItem?,
    isPlaying: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    collapsedOffsetY: Float,
    screenHeightPx: Float,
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
    onMoveInQueue: (List<SongItem>, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    onTogglePlayMode: () -> Unit = {},
    onPlayNothing: () -> Unit = {},
    onSongInfoClick: () -> Unit = {},
    onClearQueue: () -> Unit = {},
    onSavePlaylist: () -> Unit = {},
    onSkipCurrent: (() -> Unit)? = null,
    onFmDislike: (() -> Unit)? = null,
    fmDislikePending: Boolean = false,
) {
    val viewportOrigin = remember { mutableStateOf(Offset.Zero) }
    val viewportOffset = remember { { viewportOrigin.value } }
    Box(Modifier.fillMaxSize().onGloballyPositioned { viewportOrigin.value = it.positionInRoot() }) {
        // 背景覆盖整个视口，不继承卡片的竖直位移。
        if (song != null) {
            ThresholdScope(condition = { progress.value > 0.02f }) { visible ->
                if (visible) BlurredArtworkBackground(song.album?.picUrl, LocalNcrustIsDark.current, progress)
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = collapsedOffsetY * (1f - progress.value) }) {
            PlayerCard(
                song = song,
                isPlaying = isPlaying,
                screenHeightPx = screenHeightPx,
                progress = progress,
                collapsedOffsetY = collapsedOffsetY,
                viewportOffset = viewportOffset,
                totalDragDistancePx = totalDragDistancePx,
                playbackQueue = playbackQueue,
                currentQueueIndex = currentQueueIndex,
                playMode = playMode,
                onPlayPause = onPlayPause,
                onDismiss = onDismiss,
                onPlayPrevious = onPlayPrevious,
                onPlayNext = onPlayNext,
                onRemoveFromQueue = onRemoveFromQueue,
                onPlayFromQueue = onPlayFromQueue,
                onMoveInQueue = onMoveInQueue,
                onTogglePlayMode = onTogglePlayMode,
                onPlayNothing = onPlayNothing,
                onSongInfoClick = onSongInfoClick,
                onClearQueue = onClearQueue,
                onSavePlaylist = onSavePlaylist,
                onSkipCurrent = onSkipCurrent,
                onFmDislike = onFmDislike,
                fmDislikePending = fmDislikePending,
            )
        }
    }
}
