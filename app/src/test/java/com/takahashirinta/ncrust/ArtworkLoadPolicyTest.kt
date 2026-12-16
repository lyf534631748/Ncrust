package com.takahashirinta.ncrust

import android.graphics.Canvas
import androidx.compose.runtime.mutableStateOf
import coil3.Image
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.fetch.ImageFetchResult
import coil3.network.DeDupeConcurrentRequestStrategy
import com.takahashirinta.ncrust.ui.components.ARTWORK_SCROLL_SETTLE_MS
import com.takahashirinta.ncrust.ui.components.ArtworkLoadMode
import com.takahashirinta.ncrust.ui.components.ArtworkViewport
import com.takahashirinta.ncrust.ui.components.artworkPainterMode
import com.takahashirinta.ncrust.ui.components.itemIntersectsViewport
import com.takahashirinta.ncrust.ui.components.observeArtworkScrollSettled
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalCoilApi::class)
class ArtworkLoadPolicyTest {
    @Test fun firstViewportIsOnlineAndFastPassDoesNotAdmitColdItemsUntilSettled() = runTest {
        val scrolling = MutableStateFlow(false)
        val visible = mutableStateOf(setOf<Any>(0))
        val settled = mutableStateOf(true)
        val viewport = ArtworkViewport(visible, settled)
        val observer = launch { scrolling.observeArtworkScrollSettled(settled.value) { settled.value = it } }
        try {
            runCurrent()
            assertEquals(ArtworkLoadMode.Online, viewport.modeFor(0))
            assertEquals(ArtworkLoadMode.Hidden, viewport.modeFor(1))

            scrolling.value = true
            runCurrent()
            for (key in 1..20) {
                visible.value = setOf(key)
                assertEquals(ArtworkLoadMode.Hidden, viewport.modeFor(key - 1))
                assertEquals(ArtworkLoadMode.CacheOnly, viewport.modeFor(key))
                advanceTimeBy(16)
            }
            scrolling.value = false
            runCurrent()
            advanceTimeBy(ARTWORK_SCROLL_SETTLE_MS - 1)
            assertEquals(ArtworkLoadMode.CacheOnly, viewport.modeFor(20))
            // A second gesture just before the window ends must cancel the pending release.
            scrolling.value = true
            runCurrent()
            advanceTimeBy(ARTWORK_SCROLL_SETTLE_MS)
            assertEquals(ArtworkLoadMode.CacheOnly, viewport.modeFor(20))

            scrolling.value = false
            runCurrent()
            advanceTimeBy(ARTWORK_SCROLL_SETTLE_MS)
            runCurrent()
            assertEquals(ArtworkLoadMode.Online, viewport.modeFor(20))
            assertEquals(ArtworkLoadMode.Hidden, viewport.modeFor(19))
        } finally {
            observer.cancelAndJoin()
        }
    }

    @Test fun retainedOrPinnedRowsNeedActualViewportOverlap() {
        assertFalse(itemIntersectsViewport(-48, 32, -16, 104))
        assertFalse(itemIntersectsViewport(104, 32, -16, 104))
        assertFalse(itemIntersectsViewport(0, 0, -16, 104))
        assertFalse(itemIntersectsViewport(0, 32, 0, 0))
        assertTrue(itemIntersectsViewport(-47, 32, -16, 104))
        assertTrue(itemIntersectsViewport(103, 32, -16, 104))
    }

    @Test fun painterPromotesMissButDoesNotRestartACompletedArtwork() {
        assertEquals(ArtworkLoadMode.CacheOnly, artworkPainterMode(ArtworkLoadMode.CacheOnly, null))
        assertEquals(ArtworkLoadMode.Online, artworkPainterMode(ArtworkLoadMode.Online, null))
        assertEquals(ArtworkLoadMode.Hidden, artworkPainterMode(ArtworkLoadMode.Hidden, null))
        assertEquals(ArtworkLoadMode.CacheOnly, artworkPainterMode(ArtworkLoadMode.Online, ArtworkLoadMode.CacheOnly))
        assertEquals(ArtworkLoadMode.Online, artworkPainterMode(ArtworkLoadMode.CacheOnly, ArtworkLoadMode.Online))
    }

    @Test fun coilDedupWaitsForTheSameUrlAndLetsItReadTheFilledCache() = runTest {
        val strategy = DeDupeConcurrentRequestStrategy()
        val fill = CompletableDeferred<Unit>()
        val disk = mutableSetOf<String>()
        val coldFetches = mutableListOf<String>()
        val key = "https://artwork.invalid/a?param=640y640"
        suspend fun fetch(cacheKey: String) = strategy.apply(cacheKey) {
            if (cacheKey in disk) {
                imageFrom(DataSource.DISK)
            } else {
                coldFetches += cacheKey
                fill.await()
                disk += cacheKey
                imageFrom(DataSource.NETWORK)
            }
        }

        val warmup = async { fetch(key) }
        runCurrent()
        val visible = async { fetch(key) }
        runCurrent()
        assertEquals(listOf(key), coldFetches)
        assertFalse(visible.isCompleted)
        fill.complete(Unit)
        assertEquals(DataSource.NETWORK, (warmup.await() as ImageFetchResult).dataSource)
        assertEquals(DataSource.DISK, (visible.await() as ImageFetchResult).dataSource)
        assertEquals(listOf(key), coldFetches)
    }

    @Test fun coilDedupReleasesKeyWhenWarmupIsCancelled() = runTest {
        val strategy = DeDupeConcurrentRequestStrategy()
        val fill = CompletableDeferred<Unit>()
        val key = "https://artwork.invalid/b?param=640y640"
        val warmup = launch { strategy.apply(key) { fill.await(); imageFrom(DataSource.NETWORK) } }
        runCurrent()
        val visible = async { strategy.apply(key) { imageFrom(DataSource.NETWORK) } }
        runCurrent()
        assertFalse(visible.isCompleted)
        warmup.cancelAndJoin()
        assertEquals(DataSource.NETWORK, (visible.await() as ImageFetchResult).dataSource)
    }

    private fun imageFrom(source: DataSource) = ImageFetchResult(
        image = object : Image {
            override val size = 4L
            override val width = 1
            override val height = 1
            override val shareable = true
            override fun draw(canvas: Canvas) = Unit
        },
        isSampled = false,
        dataSource = source,
    )
}
