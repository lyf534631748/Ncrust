package com.takahashirinta.ncrust.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import android.content.Context
import coil.imageLoader
import coil.memory.MemoryCache
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem

internal data class SongArtworkOrigin(
    val songId: Long,
    val bounds: Rect,
    val cornerRadiusPx: Float,
    val preview: ImageBitmap?,
)

internal data class PlayerCoverFlight(val source: SongArtworkOrigin, val startProgress: Float) {
    fun fraction(progress: Float): Float =
        ((progress - startProgress) / (1f - startProgress)).coerceIn(0f, 1f)
}

/** 封面来源只能由同一次点击同步触发的点播消费。 */
@Stable
internal class PlayerCoverTransitionController {
    private var offered: SongArtworkOrigin? = null
    private var generation: Long = 0L
    var flight by mutableStateOf<PlayerCoverFlight?>(null)
        private set
    var pinBackground by mutableStateOf(false)
        private set

    fun withOrigin(source: SongArtworkOrigin?, action: () -> Unit) {
        val previous = offered
        offered = source
        try {
            action()
        } finally {
            offered = previous
        }
    }

    fun canRetarget(songId: Long): Boolean = offered?.songId == songId && flight?.source?.songId != songId

    fun begin(songId: Long, progress: Float, continuing: Boolean): Long {
        flight = offered?.takeIf { it.songId == songId }?.let { PlayerCoverFlight(it, progress) }
        pinBackground = (continuing && pinBackground) || (flight != null && progress <= 0.01f)
        return ++generation
    }

    fun clear(expectedGeneration: Long = generation) {
        if (expectedGeneration != generation) return
        generation++
        flight = null
        pinBackground = false
    }
}

internal val LocalPlayerCoverTransition = staticCompositionLocalOf<PlayerCoverTransitionController?> { null }

internal class SongArtworkSource(
    private val controller: PlayerCoverTransitionController?,
    private val songId: Long,
    private val radiusPx: Float,
    private val cachedPreview: () -> ImageBitmap?,
) {
    private var coordinates: LayoutCoordinates? = null
    val modifier = if (controller == null) Modifier else Modifier.onGloballyPositioned { coordinates = it }

    fun onClick(action: () -> Unit) {
        val transition = controller ?: return action()
        val coords = coordinates?.takeIf { it.isAttached } ?: return transition.withOrigin(null, action)
        val topLeft = coords.localToRoot(Offset.Zero)
        val bottomRight = coords.localToRoot(Offset(coords.size.width.toFloat(), coords.size.height.toFloat()))
        val bounds = Rect(topLeft, bottomRight)
        val visible = coords.boundsInRoot()
        val source = if (visible.width + 1f >= bounds.width && visible.height + 1f >= bounds.height &&
            bounds.width > 1f && bounds.height > 1f
        ) {
            SongArtworkOrigin(songId, bounds, radiusPx * bounds.width / coords.size.width, cachedPreview())
        } else null
        transition.withOrigin(source, action)
    }
}

@Composable
internal fun rememberSongArtworkSource(song: SongItem, cornerRadius: Dp): SongArtworkSource {
    val controller = LocalPlayerCoverTransition.current
    val radius = with(LocalDensity.current) { cornerRadius.toPx() }
    val context = LocalContext.current
    val url = CoverUrls.small(song.album?.picUrl)
    return remember(controller, song.id, radius, context, url) {
        SongArtworkSource(controller, song.id, radius) { cachedSongArtwork(context, url) }
    }
}

internal fun cachedSongArtwork(context: Context, url: String?): ImageBitmap? =
    url?.let { context.imageLoader.memoryCache?.get(MemoryCache.Key(it))?.bitmap?.asImageBitmap() }
