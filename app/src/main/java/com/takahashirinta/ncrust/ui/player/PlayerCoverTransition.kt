package com.takahashirinta.ncrust.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import android.content.Context
import coil3.BitmapImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem

internal data class SongArtworkOrigin(
    val songId: Long,
    val bounds: Rect,
    val cornerRadiusPx: Float,
    val preview: ImageBitmap,
    val source: SongArtworkSource,
    val labelBounds: Rect?,
)

internal data class PlayerCoverFlight(
    val source: SongArtworkOrigin,
    val startProgress: Float,
    val returning: Boolean = false,
    val reversal: Reversal? = null,
    val labelTurn: LabelTurn? = null,
) {
    data class Reversal(val progress: Float, val fraction: Float, val from: SongArtworkOrigin)
    data class LabelTurn(val progress: Float, val fraction: Float, val sourceBounds: Rect) {
        fun miniToTurn(at: Float): Float = (at / progress).coerceIn(0f, 1f)

        fun turnToFullFraction(at: Float): Float =
            fraction + (1f - fraction) * ((at - progress) / (1f - progress)).coerceIn(0f, 1f)
    }

    fun fraction(progress: Float): Float {
        val pivot = reversal
        return if (pivot != null && progress < pivot.progress) {
            (progress.coerceAtLeast(0f) / pivot.progress) * pivot.fraction
        } else {
            ((progress - startProgress) / (1f - startProgress)).coerceIn(0f, 1f)
        }
    }

    /** 保持反向瞬间的几何不变，随后将原点移向卡片的最新坐标。 */
    private fun reversalWeight(progress: Float): Float =
        reversal?.let { (progress / it.progress).coerceIn(0f, 1f) } ?: 0f

    fun boundsAt(progress: Float): Rect = reversal?.let { lerp(source.bounds, it.from.bounds, reversalWeight(progress)) }
        ?: source.bounds

    fun cornerAt(progress: Float): Float = source.cornerRadiusPx +
        ((reversal?.from?.cornerRadiusPx ?: source.cornerRadiusPx) - source.cornerRadiusPx) * reversalWeight(progress)

    fun listLabelFraction(progress: Float): Float? {
        if (source.labelBounds == null) return null
        if (!returning) return fraction(progress)
        // The returning cover no longer owns the list label. For an interrupted entrance,
        // restore only the amount of source ink that was actually handed to the player.
        val turn = labelTurn ?: return null
        return if (progress <= turn.progress) turn.fraction * turn.miniToTurn(progress) else turn.turnToFullFraction(progress)
    }

    fun originAt(progress: Float) = source.copy(
        bounds = boundsAt(progress), cornerRadiusPx = cornerAt(progress),
    )
}

/** 封面来源只能由同一次点击同步触发的点播消费。 */
@Stable
internal class PlayerCoverTransitionController {
    private data class Preview(val songId: Long, val url: String?, val bitmap: ImageBitmap)

    private var offered: SongArtworkOrigin? = null
    private var generation: Long = 0L
    private var returnSource: SongArtworkSource? = null
    private var progress: (() -> Float)? = null
    private var landedPreview by mutableStateOf<Preview?>(null)
    var flight by mutableStateOf<PlayerCoverFlight?>(null)
        private set

    fun previewFor(songId: Long, url: String?): ImageBitmap? =
        landedPreview?.takeIf { it.songId == songId && it.url == url }?.bitmap

    fun withOrigin(source: SongArtworkOrigin?, action: () -> Unit) {
        val previous = offered
        offered = source
        try {
            action()
        } finally {
            offered = previous
        }
    }

    fun canRetarget(songId: Long): Boolean = offered?.songId == songId && flight?.source?.source !== offered?.source

    fun discardOtherSong(songId: Long?) {
        if (returnSource != null && returnSource?.songId != songId) clear()
        if (landedPreview?.songId != songId) landedPreview = null
    }

    fun begin(songId: Long, startProgress: Float, readProgress: (() -> Float)? = null): Long {
        val origin = offered?.takeIf { it.songId == songId }
        progress = readProgress
        returnSource = origin?.source
        if (origin != null) {
            // 几何飞行结束后，大图可能还未加载。只保留最近一次点播的预览，不保留列表节点。
            landedPreview = Preview(origin.songId, origin.source.url, origin.preview)
        } else if (landedPreview?.songId != songId) {
            landedPreview = null
        }
        flight = origin?.let { PlayerCoverFlight(it, startProgress) }
        return ++generation
    }

    fun labelFraction(source: SongArtworkSource): Float? {
        val active = flight?.takeIf { it.source.source === source } ?: return null
        return progress?.invoke()?.let(active::listLabelFraction)
    }

    fun beginReturn(songId: Long?): Long {
        val active = flight?.takeIf { it.source.songId == songId }
        val destination = returnSource?.capture()?.takeIf { it.songId == songId }
        val at = progress?.invoke() ?: 1f
        val labelTurn = active?.labelTurn ?: active?.takeUnless { it.returning }
            ?.takeIf { at in 0.001f..0.999f }?.let { incoming ->
                incoming.source.labelBounds?.let { PlayerCoverFlight.LabelTurn(at, incoming.fraction(at), it) }
            }
        flight = when {
            destination == null -> null
            active != null && active.source.bounds == destination.bounds &&
                active.source.labelBounds == destination.labelBounds -> active.copy(returning = true, labelTurn = labelTurn)
            active != null && at in 0.001f..0.999f -> active.copy(
                source = destination,
                returning = true,
                reversal = PlayerCoverFlight.Reversal(at, active.fraction(at), active.originAt(at)),
                labelTurn = labelTurn,
            )
            else -> PlayerCoverFlight(destination, 0f, returning = true)
        }
        return ++generation
    }

    fun clear(expectedGeneration: Long = generation, keepReturn: Boolean = false) {
        if (expectedGeneration != generation) return
        generation++
        flight = null
        if (!keepReturn) {
            returnSource = null
            progress = null
        }
    }
}

internal val LocalPlayerCoverTransition = staticCompositionLocalOf<PlayerCoverTransitionController?> { null }
internal val LocalSongArtworkVisibility = staticCompositionLocalOf<() -> Boolean> { { true } }

@Composable
internal fun SongArtworkVisibility(isVisible: () -> Boolean, content: @Composable () -> Unit) {
    val parent = LocalSongArtworkVisibility.current
    val current = rememberUpdatedState(isVisible)
    val visible = remember(parent) { { parent() && current.value() } }
    CompositionLocalProvider(LocalSongArtworkVisibility provides visible, content = content)
}

internal class SongArtworkSource(
    private val controller: PlayerCoverTransitionController?,
    val songId: Long,
    private val radiusPx: Float,
    val url: String?,
    private val isPageVisible: () -> Boolean,
) {
    private var coordinates: LayoutCoordinates? = null
    private var labelCoordinates: LayoutCoordinates? = null
    private var preview: ImageBitmap? = null
    val onPreviewChanged: ((ImageBitmap?) -> Unit)? = controller?.let { { bitmap -> preview = bitmap } }
    val modifier = if (controller == null) Modifier else Modifier
        .onGloballyPositioned { coordinates = it }
        .drawWithContent {
            // 同一曲目可在多个位置出现，只隐藏本次实际点击的封面。
            if (controller.flight?.source?.source !== this@SongArtworkSource) drawContent()
        }

    val labelModifier = if (controller == null) Modifier else Modifier
        .onGloballyPositioned { labelCoordinates = it }
        .graphicsLayer {
            val fraction = controller.labelFraction(this@SongArtworkSource)
            alpha = if (fraction == null) 1f else (1f - fraction * 5f).coerceIn(0f, 1f)
        }

    fun capture(): SongArtworkOrigin? {
        if (!isPageVisible()) return null
        val bitmap = preview ?: return null
        val coords = coordinates?.takeIf { it.isAttached } ?: return null
        val bounds = coords.fullyVisibleBounds() ?: return null
        return SongArtworkOrigin(
            songId, bounds, radiusPx * bounds.width / coords.size.width, bitmap, this,
            labelCoordinates?.fullyVisibleBounds(),
        )
    }

    fun onClick(action: () -> Unit) {
        val transition = controller ?: return action()
        transition.withOrigin(capture(), action)
    }

    private fun LayoutCoordinates.fullyVisibleBounds(): Rect? {
        if (!isAttached) return null
        val bounds = findRootCoordinates().localBoundingBoxOf(this, clipBounds = false)
        val visible = boundsInRoot()
        return bounds.takeIf {
            visible.width + 1f >= it.width && visible.height + 1f >= it.height && it.width > 1f && it.height > 1f
        }
    }
}

@Composable
internal fun rememberSongArtworkSource(song: SongItem, cornerRadius: Dp): SongArtworkSource {
    val controller = LocalPlayerCoverTransition.current
    val visible = LocalSongArtworkVisibility.current
    val radius = with(LocalDensity.current) { cornerRadius.toPx() }
    val url = CoverUrls.small(song.album?.picUrl)
    return remember(controller, song.id, radius, url, visible) { SongArtworkSource(controller, song.id, radius, url, visible) }
}

internal fun cachedSongArtwork(context: Context, url: String?): ImageBitmap? = url?.let {
    val image = context.imageLoader.memoryCache?.get(MemoryCache.Key(it))?.image
    (image as? BitmapImage)?.bitmap?.asImageBitmap()
}
