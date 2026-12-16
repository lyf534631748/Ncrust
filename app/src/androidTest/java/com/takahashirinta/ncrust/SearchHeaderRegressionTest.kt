package com.takahashirinta.ncrust

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.network.NcmApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SearchResponse
import com.takahashirinta.ncrust.network.SearchResult
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.screen.SearchScreen
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

/** Hosts the real screen and ViewModel with offline search results and no history writes. */
@RunWith(AndroidJUnit4::class)
class SearchHeaderRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun resultScrollCompactsTheFixedControlsAndAnEmptyCategoryDoesNotInheritIt() {
        val songs = List(60) { index -> SongItem(index + 1L, "$ROW_PREFIX$index", null, null, null) }
        val api = Proxy.newProxyInstance(NcmApi::class.java.classLoader, arrayOf(NcmApi::class.java)) { _, method, _ ->
            when (method.name) {
                "search" -> SearchResponse(SearchResult(songs, null, null))
                "searchAlbum" -> SearchResponse(SearchResult(null, emptyList(), null))
                else -> error("Unexpected offline search call: ${method.name}")
            }
        } as NcmApi
        val field = RetrofitClient::class.java.getDeclaredField("api\$delegate").apply { isAccessible = true }
        val original = field.get(null)
        val mounted = mutableStateOf(true)
        try {
            field.set(null, lazyOf(api))
            compose.setContent {
                if (mounted.value) {
                    NcrustTheme(themeIndex = 0, isDark = false) {
                        CompositionLocalProvider(LocalStrings provides zhCN) {
                            SearchScreen(onSongClick = {}, onAlbumClick = {}, onArtistClick = {})
                        }
                    }
                }
            }
            val searchBox = compose.onNode(hasSetTextAction())
            searchBox.performTextReplacement("offline header fixture")
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("${ROW_PREFIX}0").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            val albumTab = compose.onNodeWithText(zhCN.searchCategoryAlbums)
            val list = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )
            fun searchTop() = searchBox.getUnclippedBoundsInRoot().top.value
            fun tabTop() = albumTab.getUnclippedBoundsInRoot().top.value
            val expandedSearch = searchTop()
            val expandedTab = tabTop()

            list.performScrollToIndex(24)
            compose.waitForIdle()
            searchBox.assertIsDisplayed()
            albumTab.assertIsDisplayed()
            val compactSearch = searchTop()
            val compactTab = tabTop()
            assertTrue("Both fixed controls must move with the title", expandedSearch - compactSearch > 8f && expandedTab - compactTab > 8f)

            list.performScrollToIndex(12)
            assertEquals("Moving back without reaching the top keeps the controls compact", compactSearch, searchTop(), 1f)
            assertEquals(compactTab, tabTop(), 1f)
            list.performScrollToIndex(0)
            assertEquals(expandedSearch, searchTop(), 1f)
            assertEquals(expandedTab, tabTop(), 1f)

            list.performScrollToIndex(24)
            assertEquals(compactTab, tabTop(), 1f)
            albumTab.performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(zhCN.searchAlbumsEmpty).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("The empty album category must not inherit the track scroll position", expandedTab, tabTop(), 1f)
        } finally {
            try {
                compose.runOnUiThread { mounted.value = false }
                compose.waitForIdle()
            } finally {
                field.set(null, original)
            }
        }
    }

    private companion object {
        const val ROW_PREFIX = "Fixture Search Song "
    }
}
