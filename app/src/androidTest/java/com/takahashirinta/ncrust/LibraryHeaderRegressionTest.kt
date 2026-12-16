package com.takahashirinta.ncrust

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.library.PendingLikeWrites
import com.takahashirinta.ncrust.network.PlaylistApi.PlaylistInfo
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.playlist.PlaylistCollection
import com.takahashirinta.ncrust.playlist.PlaylistLibrary
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.deDE
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.screen.LibraryHeaderTag
import com.takahashirinta.ncrust.ui.screen.LibraryPlayAllGlyphTag
import com.takahashirinta.ncrust.ui.screen.LibraryScreen
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold

/** Run this class alone on a signed-out QA installation; never edits account or library preferences. */
@RunWith(AndroidJUnit4::class)
class LibraryHeaderRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun headerAnimatesWhenLeavingTheTopAndExpandsOnlyAtTheTopAgain() {
        // Host the actual LibraryScreen, not MainActivity (no app startup warmup or account check).
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(!CookieManager.hasCookie(context) && RetrofitClient.getCookie().isNullOrBlank()) {
            "Use a signed-out QA installation so the screen cannot start cloud reads."
        }
        check(LibraryManager.getLikedSongIds(context).isEmpty() &&
            LibraryManager.getSavedSongs(context).isEmpty() && LibraryManager.getSavedAlbums(context).isEmpty()) {
            "Use a clean QA installation with no other lists or track detail requests."
        }
        val epoch = RetrofitClient.sessionEpoch()
        val original = ContentCache.getLibraryPlaylists(epoch)
        val playlists = List(60) { index ->
            PlaylistInfo(index + 1L, "$ROW_PREFIX$index", "", 0, OWNER, 0, 0)
        }
        ContentCache.putLibraryPlaylists(epoch, PlaylistLibrary(OWNER, PlaylistCollection(playlists, complete = true)))
        try {
            compose.setContent {
                NcrustTheme(themeIndex = 0, isDark = false) {
                    CompositionLocalProvider(LocalStrings provides zhCN) {
                        LibraryScreen(onSongClick = {}, onAlbumClick = {}, onPlayAlbum = {})
                    }
                }
            }
            compose.onNodeWithText(zhCN.categoryPlaylists).assertDoesNotExist()
            val playlistsTab = categoryTab(zhCN.libraryPlaylistsFilter)
            playlistsTab.performClick().assertIsSelected()
            compose.onNodeWithText("${ROW_PREFIX}0").assertIsDisplayed()
            val expanded = tabTop()
            val grid = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )

            compose.mainClock.autoAdvance = false
            val target = 23
            grid.performScrollToKey(playlists[target].id)
            val collapsing = sampleTabTops()
            val compact = collapsing.last()
            assertTrue("Tab row must move up when the list leaves the top", expanded - compact > 8f)
            assertTrue("Collapse must render an intermediate height: $collapsing", hasIntermediate(collapsing, compact, expanded))
            compose.onNodeWithText("$ROW_PREFIX$target").assertIsDisplayed()

            fun scrollPosition() = grid.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val beforeReverse = scrollPosition()
            grid.performTouchInput {
                down(center)
                repeat(3) { moveBy(Offset(0f, center.y * 0.18f)) }
            }
            try {
                val reversing = sampleTabTops()
                assertTrue("Reverse drag must move the list without reaching its top", scrollPosition() in 0f..<beforeReverse)
                assertTrue("Reverse drag off the top must keep the header compact: $reversing",
                    reversing.all { it in compact - 1f..compact + 1f })
            } finally {
                grid.performTouchInput { cancel() } // Do not let a fling reach the top.
            }

            grid.performScrollToIndex(0)
            val expanding = sampleTabTops()
            assertTrue("Expansion must render an intermediate height: $expanding", hasIntermediate(expanding, compact, expanded))
            assertEquals("Returning to the top restores the expanded layout", expanded, expanding.last(), 1f)
            compose.onNodeWithText("${ROW_PREFIX}0").assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
            if (original != null) ContentCache.putLibraryPlaylists(epoch, original) else ContentCache.clearAll()
        }
    }

    @Test fun nativeTracksHeaderKeepsTouchTargetsAndDoesNotPassTapsToTracks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(!CookieManager.hasCookie(context) && RetrofitClient.getCookie().isNullOrBlank())
        check(LibraryManager.getLikedSongIds(context).isEmpty())
        val songs = List(60) { SongItem(80001L + it, "Fixture track $it", null, null, null) }
        val songsField = LibraryManager::class.java.getDeclaredField("cachedSongs").apply { isAccessible = true }
        val originalSongs = songsField.get(null)
        val mounted = mutableStateOf(true)
        var safeTop = 0f
        var playedSongId: Long? = null
        var inserted: List<SongItem>? = null
        try {
            songsField.set(null, songs.toMutableList())
            compose.setContent {
                if (mounted.value) {
                    DeviceConfigurationOverride(
                        DeviceConfigurationOverride.ForcedSize(DpSize(400.dp, 680.dp)) then
                            DeviceConfigurationOverride.FontScale(1f),
                    ) {
                        val density = LocalDensity.current
                        safeTop = with(density) { WindowInsets.systemBars.getTop(density).toDp().value }
                        NcrustTheme(themeIndex = 0, isDark = false) {
                            CompositionLocalProvider(LocalStrings provides zhCN) {
                                Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) {
                                    LibraryScreen(
                                        onSongClick = { playedSongId = it.id },
                                        onAlbumClick = {},
                                        onPlayAlbum = {},
                                        onInsertAllSongsNext = { inserted = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val title = compose.onNodeWithText(zhCN.tabLibrary)
            fun titleBounds() = title.assertIsDisplayed().getUnclippedBoundsInRoot().also {
                assertTrue("The title must clear the system bar: $it", it.top.value >= safeTop - 1f)
            }
            val tabs = listOf(zhCN.categoryTracks, zhCN.categoryAlbums, zhCN.libraryPlaylistsFilter).map(::categoryTab)
            val play = compose.onNode(hasText(zhCN.playAllButton) and hasClickAction())
            fun assertControlsReachable() {
                (tabs + play).forEach { control ->
                    val hit = control.assertIsDisplayed().getUnclippedBoundsInRoot()
                    assertTrue("Controls must keep 48dp hit targets: $hit",
                        hit.width.value >= 47.5f && hit.height.value >= 47.5f)
                }
                tabs.first().assertIsSelected()
                play.assert(hasText(zhCN.songCountFormat(songs.size)))
            }
            val list = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )
            val header = compose.onNodeWithTag(LibraryHeaderTag, useUnmergedTree = true)
            val playGlyph = compose.onNodeWithTag(LibraryPlayAllGlyphTag, useUnmergedTree = true)
            fun headerBottom() = header.getUnclippedBoundsInRoot().bottom.value
            assertControlsReachable()
            val expandedTitle = titleBounds()
            val expandedTabs = tabs.first().getUnclippedBoundsInRoot()
            val expandedGlyph = playGlyph.getUnclippedBoundsInRoot()
            assertEquals(36f, expandedGlyph.width.value, 1f)
            assertTrue("At the top the title, tabs and play action must be stacked",
                expandedTitle.bottom <= expandedTabs.top && expandedTabs.bottom <= play.getUnclippedBoundsInRoot().top)
            val expandedBottom = headerBottom()
            val viewportTop = list.getUnclippedBoundsInRoot().top.value
            val firstRow = compose.onNode(hasText(songs.first().name) and hasClickAction())
            assertTrue("The viewport must extend behind the glass", viewportTop < expandedBottom)
            assertTrue("The first row must start below the glass at rest",
                firstRow.getUnclippedBoundsInRoot().top.value >= expandedBottom - 1f)

            val targetIndex = 23
            list.performScrollToKey(songs[targetIndex].id)
            compose.waitForIdle()
            val compactBottom = headerBottom()
            assertEquals("Only the content inset should shrink", viewportTop, list.getUnclippedBoundsInRoot().top.value, 1f)
            assertControlsReachable()
            val compactTitle = titleBounds()
            val compactTabs = tabs.map { it.getUnclippedBoundsInRoot() }
            val compactPlay = play.getUnclippedBoundsInRoot()
            assertEquals(20f, playGlyph.getUnclippedBoundsInRoot().width.value, 1f)
            assertTrue("Category pills should get narrower on collapse", expandedTabs.width > compactTabs.first().width)
            val controls = listOf(compactTitle) + compactTabs + compactPlay
            val rowCenter = compactTitle.top.value + compactTitle.height.value / 2
            controls.forEach { bounds ->
                assertEquals("Every control must share the compact row", rowCenter,
                    bounds.top.value + bounds.height.value / 2, 1f)
            }
            assertTrue("Compact hit targets must occupy separate horizontal lanes: $controls",
                controls.sortedBy { it.left }.zipWithNext().all { (left, right) -> left.right <= right.left })
            val contentTop = header.getUnclippedBoundsInRoot().top.value + safeTop
            assertTrue("The compact header must collapse the controls, not just the title",
                compactBottom - contentTop < (expandedBottom - contentTop) / 2)

            val headerBounds = header.getUnclippedBoundsInRoot()
            val tapX = compactTitle.left + compactTitle.width / 2
            val tapY = (targetIndex - 1 downTo targetIndex - 4).firstNotNullOfOrNull { index ->
                val rows = compose.onAllNodes(hasText(songs[index].name) and hasClickAction())
                if (rows.fetchSemanticsNodes().isEmpty()) return@firstNotNullOfOrNull null
                val row = rows[0].getUnclippedBoundsInRoot()
                val overlapTop = maxOf(row.top, compactTitle.top)
                val overlapBottom = minOf(row.bottom, compactTitle.bottom)
                if (tapX in row.left..row.right && overlapTop < overlapBottom) {
                    overlapTop + (overlapBottom - overlapTop) / 2
                } else {
                    null
                }
            }
            checkNotNull(tapY) { "Expected a clickable track behind the non-interactive title area" }
            header.performTouchInput {
                click(Offset((tapX - headerBounds.left).toPx(), (tapY - headerBounds.top).toPx()))
            }
            compose.runOnIdle { assertEquals("The title area must not pass a tap to the covered track", null, playedSongId) }
            compose.onNode(hasText(songs[targetIndex].name) and hasClickAction()).performTouchInput { click() }
            compose.runOnIdle { assertEquals(songs[targetIndex].id, playedSongId) }

            fun trackScrollPosition() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val beforeSwitch = trackScrollPosition()
            tabs[1].performTouchInput { click() }
            tabs[1].assertIsSelected()
            compose.onNodeWithText(zhCN.playAllButton).assertDoesNotExist()
            tabs[0].performTouchInput { click() }
            tabs[0].assertIsSelected()
            assertEquals(compactBottom, headerBottom(), 1f)
            assertEquals("Switching categories must preserve the tracks scroll position", beforeSwitch, trackScrollPosition(), 0.001f)

            // The action must still receive a real tap near the edge, outside the small play circle.
            play.performTouchInput { click(Offset(center.x, 2.dp.toPx())) }
            compose.waitUntil(5_000) { compose.onAllNodesWithText(zhCN.insertNextTitle).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(zhCN.playNowTitle) and hasClickAction()).assertIsDisplayed()
            compose.onNode(hasText(zhCN.appendQueueTitle) and hasClickAction()).assertIsDisplayed()
            compose.onNode(hasText(zhCN.insertNextTitle) and hasClickAction()).performClick()
            compose.runOnIdle { assertEquals(songs, inserted) }
        } finally {
            try {
                compose.runOnUiThread { mounted.value = false }
                compose.waitForIdle()
            } finally {
                songsField.set(null, originalSongs)
            }
        }
    }

    @Test fun narrowLibraryWithLargeTextKeepsASeparateScrollableTabRow() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(!CookieManager.hasCookie(context) && RetrofitClient.getCookie().isNullOrBlank())
        check(LibraryManager.getLikedSongIds(context).isEmpty())
        val songs = List(30) { SongItem(81001L + it, "Fixture track $it", null, null, null) }
        val songsField = LibraryManager::class.java.getDeclaredField("cachedSongs").apply { isAccessible = true }
        val originalSongs = songsField.get(null)
        val mounted = mutableStateOf(true)
        try {
            songsField.set(null, songs.toMutableList())
            compose.setContent {
                if (mounted.value) {
                    DeviceConfigurationOverride(
                        DeviceConfigurationOverride.ForcedSize(DpSize(280.dp, 680.dp)) then
                            DeviceConfigurationOverride.FontScale(2f),
                    ) {
                        NcrustTheme(themeIndex = 0, isDark = false) {
                            CompositionLocalProvider(LocalStrings provides deDE) {
                                LibraryScreen(onSongClick = {}, onAlbumClick = {}, onPlayAlbum = {})
                            }
                        }
                    }
                }
            }
            val tracks = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )
            tracks.performScrollToKey(songs[15].id)
            val title = compose.onNodeWithText(deDE.tabLibrary).assertIsDisplayed().getUnclippedBoundsInRoot()
            val play = compose.onNode(hasText(deDE.playAllButton) and hasClickAction()).assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("Play must keep a 48dp touch target: $play", play.width.value >= 47.5f && play.height.value >= 47.5f)
            val trackTab = categoryTab(deDE.categoryTracks).assertIsSelected().getUnclippedBoundsInRoot()
            val playlistsTab = categoryTab(deDE.libraryPlaylistsFilter)
            playlistsTab.performScrollTo().assertIsDisplayed()
            val lastTab = playlistsTab.getUnclippedBoundsInRoot()
            assertTrue("Tabs must keep their own row at large text sizes", title.bottom <= lastTab.top && lastTab.bottom <= play.top)
            assertTrue("Tabs must keep a 48dp touch target: $lastTab", lastTab.width.value >= 47.5f && lastTab.height.value >= 47.5f)
            val scrolledTrackTab = categoryTab(deDE.categoryTracks).getUnclippedBoundsInRoot()
            assertTrue("The last tab must be reachable by scrolling the tab row", scrolledTrackTab.left != trackTab.left)
            playlistsTab.performTouchInput { click(Offset(center.x, 2.dp.toPx())) }.assertIsSelected()
        } finally {
            try {
                compose.runOnUiThread { mounted.value = false }
                compose.waitForIdle()
            } finally {
                songsField.set(null, originalSongs)
            }
        }
    }

    @Test fun aPendingSongHasMenuRetryButNoPageNotice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(!CookieManager.hasCookie(context) && RetrofitClient.getCookie().isNullOrBlank())
        check(LibraryManager.getLikedSongIds(context).isEmpty())
        val song = SongItem(90001L, "Pending fixture song", null, null, null)
        val songsField = LibraryManager::class.java.getDeclaredField("cachedSongs").apply { isAccessible = true }
        val pendingField = LibraryManager::class.java.getDeclaredField("cachedPendingSongs").apply { isAccessible = true }
        val originalSongs = songsField.get(null)
        val originalPending = pendingField.get(null)
        val mounted = mutableStateOf(true)
        var menuSongId: Long? = null
        var menuLabels = emptyList<String>()
        try {
            // Seed only the in-process read caches; no sign-in, write, retry or preference change.
            songsField.set(null, mutableListOf(song))
            pendingField.set(null, PendingLikeWrites(mapOf(song.id to true)))
            assertEquals(setOf(song.id), LibraryManager.getPendingSyncSongIds(context))
            compose.setContent {
                if (mounted.value) {
                    NcrustTheme(themeIndex = 0, isDark = false) {
                        CompositionLocalProvider(LocalStrings provides zhCN) {
                            LibraryScreen(onSongClick = {}, onAlbumClick = {}, onPlayAlbum = {}, onShowSongMenu = { item, actions ->
                                menuSongId = item.id
                                menuLabels = actions.map { it.label }
                            })
                        }
                    }
                }
            }
            val row = compose.onNode(hasText(song.name) and hasClickAction()).assertIsDisplayed()
            compose.onNodeWithText(zhCN.pendingSyncCount(1)).assertDoesNotExist()
            compose.onNodeWithText(zhCN.retrySync).assertDoesNotExist()
            val bounds = row.getUnclippedBoundsInRoot()
            val height = (bounds.bottom - bounds.top).value
            assertTrue("Song row must retain its touch target; height=$height dp", height >= 47.5f)
            if (context.resources.configuration.fontScale == 1f) {
                assertEquals("Standard-size song row should be compact", 56f, height, 1f)
            }
            row.performTouchInput { longClick() }
            compose.runOnIdle {
                assertEquals(song.id, menuSongId)
                assertTrue("Pending song must retain its retry action", zhCN.retrySync in menuLabels)
                assertTrue(LibraryManager.isSongPendingSync(context, song.id))
            }
        } finally {
            try {
                compose.runOnUiThread { mounted.value = false }
                compose.waitForIdle()
            } finally {
                songsField.set(null, originalSongs)
                pendingField.set(null, originalPending)
            }
        }
    }

    private fun categoryTab(label: String) = compose.onNode(
        hasText(label) and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
    )

    // Observe control placement rather than a private animation value.
    private fun tabTop() = categoryTab(zhCN.libraryPlaylistsFilter).getUnclippedBoundsInRoot().top.value

    private fun sampleTabTops(): List<Float> = List(22) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        tabTop()
    }

    private fun hasIntermediate(positions: List<Float>, compact: Float, expanded: Float) =
        positions.any { it > compact + 2f && it < expanded - 2f }

    private companion object {
        const val OWNER = 90L
        const val ROW_PREFIX = "Fixture Playlist "
    }
}
