package com.takahashirinta.ncrust.ui.components

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

// Ordered from most to least restrictive for nested viewports.
internal enum class ArtworkLoadMode { Hidden, CacheOnly, Online }

internal const val ARTWORK_SCROLL_SETTLE_MS = 80L

internal fun itemIntersectsViewport(offset: Int, size: Int, start: Int, end: Int): Boolean =
    size > 0 && end > start && offset < end && offset + size > start

/** A completed painter keeps its image; only unfinished requests react to a mode change. */
internal fun artworkPainterMode(requested: ArtworkLoadMode, loaded: ArtworkLoadMode?): ArtworkLoadMode =
    loaded ?: requested

/** First layout is not debounced; only a return from motion needs a quiet interval. */
internal suspend fun Flow<Boolean>.observeArtworkScrollSettled(
    initiallySettled: Boolean,
    publish: (Boolean) -> Unit,
) {
    var waitingToSettle = !initiallySettled
    collectLatest { scrolling ->
        if (scrolling) {
            waitingToSettle = true
            publish(false)
        } else if (waitingToSettle) {
            delay(ARTWORK_SCROLL_SETTLE_MS)
            waitingToSettle = false
            publish(true)
        }
    }
}
