package com.takahashirinta.ncrust

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.PlaylistApi.PlaylistInfo
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.playlist.PlaylistCollection
import com.takahashirinta.ncrust.playlist.PlaylistLibrary
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.screen.LibraryScreen
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
            compose.onNodeWithText(zhCN.categoryPlaylists).performClick()
            compose.onNodeWithText("${ROW_PREFIX}0").assertIsDisplayed()
            val expanded = tabTop()
            val grid = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )

            compose.mainClock.autoAdvance = false
            grid.performScrollToIndex(24)
            val collapsing = sampleTabTops()
            val compact = collapsing.last()
            assertTrue("Tab row must move up when the list leaves the top", expanded - compact > 8f)
            assertTrue("Collapse must render an intermediate height: $collapsing", hasIntermediate(collapsing, compact, expanded))
            compose.onNodeWithText("${ROW_PREFIX}23").assertIsDisplayed() // Index 0 is the group heading.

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

    // The tab row sits below the title, so its position observes layout rather than a private animation value.
    private fun tabTop() = compose.onNodeWithText(zhCN.categoryPlaylists, useUnmergedTree = true)
        .getUnclippedBoundsInRoot().top.value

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
