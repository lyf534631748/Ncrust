package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy

@Stable
internal class ArtworkViewport(
    private val visibleKeys: State<Set<Any>>,
    private val networkAllowed: State<Boolean>,
) {
    fun modeFor(key: Any): ArtworkLoadMode = when {
        key !in visibleKeys.value -> ArtworkLoadMode.Hidden
        networkAllowed.value -> ArtworkLoadMode.Online
        else -> ArtworkLoadMode.CacheOnly
    }
}

internal val LocalArtworkLoadMode = compositionLocalOf<State<ArtworkLoadMode>?> { null }

@Composable
internal fun rememberArtworkViewport(
    state: LazyListState,
    isActive: () -> Boolean = { true },
    isParentScrolling: () -> Boolean = { false },
): ArtworkViewport = rememberArtworkViewport(
    state,
    isActive = isActive,
    isParentScrolling = isParentScrolling,
    isListScrolling = { state.isScrollInProgress },
    visibleKeys = {
        val layout = state.layoutInfo
        buildSet {
            layout.visibleItemsInfo.forEach { item ->
                if (itemIntersectsViewport(item.offset, item.size, layout.viewportStartOffset, layout.viewportEndOffset)) add(item.key)
            }
        }
    },
)

@Composable
internal fun rememberArtworkViewport(
    state: LazyGridState,
    isActive: () -> Boolean = { true },
    isParentScrolling: () -> Boolean = { false },
): ArtworkViewport = rememberArtworkViewport(
    state,
    isActive = isActive,
    isParentScrolling = isParentScrolling,
    isListScrolling = { state.isScrollInProgress },
    visibleKeys = {
        val layout = state.layoutInfo
        val vertical = layout.orientation == Orientation.Vertical
        buildSet {
            layout.visibleItemsInfo.forEach { item ->
                val offset = if (vertical) item.offset.y else item.offset.x
                val size = if (vertical) item.size.height else item.size.width
                if (itemIntersectsViewport(offset, size, layout.viewportStartOffset, layout.viewportEndOffset)) add(item.key)
            }
        }
    },
)

@Composable
private fun rememberArtworkViewport(
    state: Any,
    isActive: () -> Boolean,
    isParentScrolling: () -> Boolean,
    isListScrolling: () -> Boolean,
    visibleKeys: () -> Set<Any>,
): ArtworkViewport {
    val active = rememberUpdatedState(isActive)
    val parentScrolling = rememberUpdatedState(isParentScrolling)
    val scrolling = remember(state) { { isListScrolling() || parentScrolling.value() } }
    val settled = remember(state) { mutableStateOf(!scrolling()) }
    LaunchedEffect(state) {
        snapshotFlow { scrolling() }.observeArtworkScrollSettled(settled.value) { settled.value = it }
    }
    return remember(state) {
        ArtworkViewport(
            visibleKeys = derivedStateOf(structuralEqualityPolicy()) {
                if (active.value()) visibleKeys() else emptySet()
            },
            networkAllowed = derivedStateOf(structuralEqualityPolicy()) { !scrolling() && settled.value },
        )
    }
}

/** Use inside a keyed Lazy item. Nested collections also honor the enclosing item's viewport. */
@Composable
internal fun ArtworkListItem(viewport: ArtworkViewport, itemKey: Any, content: @Composable () -> Unit) {
    val parent = LocalArtworkLoadMode.current
    val mode = remember(viewport, itemKey, parent) {
        derivedStateOf(structuralEqualityPolicy()) {
            minOf(viewport.modeFor(itemKey), parent?.value ?: ArtworkLoadMode.Online)
        }
    }
    CompositionLocalProvider(LocalArtworkLoadMode provides mode, content = content)
}

internal fun <T> LazyListScope.artworkItems(
    viewport: ArtworkViewport,
    items: List<T>,
    key: (T) -> Any,
    content: @Composable LazyItemScope.(T) -> Unit,
) = artworkItemsIndexed(viewport, items, key) { _, item -> content(item) }

internal fun <T> LazyListScope.artworkItemsIndexed(
    viewport: ArtworkViewport,
    items: List<T>,
    key: (T) -> Any,
    content: @Composable LazyItemScope.(Int, T) -> Unit,
) = items(items.size, key = { key(items[it]) }) { index ->
    val item = items[index]
    ArtworkListItem(viewport, key(item)) { content(index, item) }
}

internal fun <T> LazyGridScope.artworkItems(
    viewport: ArtworkViewport,
    items: List<T>,
    key: (T) -> Any,
    content: @Composable LazyGridItemScope.(T) -> Unit,
) = items(items.size, key = { key(items[it]) }) { index ->
    val item = items[index]
    ArtworkListItem(viewport, key(item)) { content(item) }
}
