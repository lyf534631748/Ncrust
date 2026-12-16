package com.takahashirinta.ncrust

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.screen.HomeCarousel
import com.takahashirinta.ncrust.ui.screen.HomeScreen
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Uses only synthetic in-memory sessions. Run on a clean, signed-out QA installation. */
@RunWith(AndroidJUnit4::class)
class HomeDailyRefreshTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val showHome = mutableStateOf(true)
    private val refreshTrigger = mutableIntStateOf(0)
    private val refreshLabel = hasContentDescription(zhCN.refreshLabel)
    private val enabledRefresh = refreshLabel and hasClickAction() and isEnabled()

    @Test fun scrollingHomeMovesAndResizesTheSameTitleAcrossIntermediateFrames() {
        val newSongs = List(60) { SongItem(100L + it, "Home fixture $it", null, null, null) }
        withHome(newSongs) {
            val grid = compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
                useUnmergedTree = true,
            )
            val title = compose.onNodeWithText(zhCN.tabHome, useUnmergedTree = true)
            val titleId = title.assertIsDisplayed().fetchSemanticsNode().id
            val daily = compose.onNodeWithText(zhCN.dailySongsTitle)
            val viewport = grid.getUnclippedBoundsInRoot()
            fun centerX(bounds: DpRect) = (bounds.left.value + bounds.right.value) / 2
            fun titleBounds(): DpRect {
                assertEquals("One visible title must persist through the transition", titleId,
                    title.assertIsDisplayed().fetchSemanticsNode().id)
                return title.getUnclippedBoundsInRoot()
            }
            fun <T> sampleFrames(sample: () -> T) = List(25) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
                sample()
            }
            val expanded = titleBounds()
            val expandedDaily = daily.getUnclippedBoundsInRoot()
            assertEquals("Expanded title aligns with the first column", expandedDaily.left.value, expanded.left.value, 1f)
            val safeTopPx = compose.runOnIdle {
                ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.getInsets(WindowInsetsCompat.Type.systemBars())?.top ?: 0
            }
            val safeTop = with(compose.density) { safeTopPx.toDp() }

            compose.mainClock.autoAdvance = false
            grid.performScrollToIndex(20)
            val collapsing = sampleFrames { titleBounds() }
            val compact = collapsing.last()
            assertEquals("Compact title centers in the safe viewport", centerX(viewport), centerX(compact), 1f)
            assertTrue("Compact title stays below the status bar", compact.top >= safeTop - 1.dp)
            assertTrue("Compact title must rise and shrink", expanded.top - compact.top > 8.dp && expanded.width > compact.width)
            assertEquals("Only the content padding moves, not the grid viewport", viewport, grid.getUnclippedBoundsInRoot())

            fun isIntermediate(bounds: DpRect) =
                centerX(bounds) > centerX(expanded) + 2f && centerX(bounds) < centerX(compact) - 2f &&
                    bounds.top > compact.top + 2.dp && bounds.top < expanded.top - 2.dp &&
                    bounds.width > compact.width && bounds.width < expanded.width
            assertTrue("Collapse must move and scale the title in the same intermediate frame: $collapsing",
                collapsing.any(::isIntermediate))

            grid.performScrollToIndex(0)
            val expanding = sampleFrames { titleBounds() to daily.getUnclippedBoundsInRoot().top }
            assertTrue("Returning must reverse the title animation", expanding.any { isIntermediate(it.first) })
            assertEquals(expanded, expanding.last().first)
            val returningDailyTops = expanding.map { it.second }
            assertTrue("Content padding must grow through intermediate positions: $returningDailyTops",
                returningDailyTops.any { it > returningDailyTops.first() + 2.dp && it < expandedDaily.top - 2.dp })
            assertEquals(expandedDaily.top.value, returningDailyTops.last().value, 1f)
        }
    }

    @Test fun narrowHomeCarouselShowsThreeFullTilesAndOnlyAPeekOfTheFourth() {
        compose.setContent {
            Box(Modifier.requiredWidth(264.dp).testTag("carousel")) {
                HomeCarousel(isWide = false) { tileWidth, _ ->
                    items(5) { index -> Box(Modifier.size(tileWidth).testTag("tile-$index")) }
                }
            }
        }
        val right = compose.onNodeWithTag("carousel").fetchSemanticsNode().boundsInRoot.right
        val fullWidth = compose.onNodeWithTag("tile-0").fetchSemanticsNode().boundsInRoot.width
        val third = compose.onNodeWithTag("tile-2").fetchSemanticsNode().boundsInRoot
        val fourth = compose.onNodeWithTag("tile-3").fetchSemanticsNode().boundsInRoot
        assertEquals("Third tile must be fully visible", fullWidth, third.width, 1f)
        assertTrue("Fourth must peek after the third tile", third.right < fourth.left && fourth.left < right)
        assertTrue("Only a small sliver of tile four should be visible", fourth.width > 0f && fourth.width < fullWidth / 3)
    }

    @Test fun refreshBypassesWarmupOnceAndFailureKeepsTheLastSuccessfulSongs() = withHome { transport ->
        assertSong(WARM_SONG)
        assertEquals("Mounting with fresh warmup must not send a daily request", 0, transport.count)

        startRefresh(transport).reply(songs(2, FRESH_SONG))
        awaitRefresh()
        assertSong(FRESH_SONG)
        compose.onNodeWithText(WARM_SONG).assertDoesNotExist()
        assertEquals("One tap must send exactly one daily request", 1, transport.count)

        startRefresh(transport).reply(FAILED)
        awaitRefresh()
        compose.onNodeWithText(zhCN.loadFailed(null)).assertIsDisplayed()
        assertSong(FRESH_SONG)
        assertEquals("Failure must not replay the request", 2, transport.count)
    }

    @Test fun lateSuccessCannotShowOldAccountSongs() = withHome { transport ->
        expectOldEpochToBeIgnored(transport, songs(3, STALE_SONG))
    }

    @Test fun oldEpoch301DoesNotExpireTheNewSessionButCurrentEpoch301Does() = withHome { transport ->
        expectOldEpochToBeIgnored(transport, LOGIN_EXPIRED)

        startRefresh(transport).reply(LOGIN_EXPIRED)
        compose.waitUntil(TIMEOUT_MS) { expiredBannerVisible() && refreshReady() }
        compose.onNodeWithText(zhCN.sessionExpiredBanner).assertIsDisplayed()
        assertEquals("Same-epoch 301 must still be reported", SessionState.Expired, SessionMonitor.state.value)
        assertEquals(4, transport.count)
    }

    private fun expectOldEpochToBeIgnored(transport: DailyTransport, reply: Reply) = runBlocking {
        val oldRefresh = startRefresh(transport)
        val oldEpoch = RetrofitClient.sessionEpoch()
        // This read is independent of HomeScreen's LaunchedEffect, so canceling that effect cannot hide a missing API guard.
        val oldRead = async(Dispatchers.Default) { PlaylistApi.getDailyRecommendSongs() }
        try {
            val oldReadRequest = awaitDailyCall(transport, "independent old-epoch read")
            compose.runOnIdle { RetrofitClient.updateCookie(ACCOUNT_B) }
            assertNotEquals(oldEpoch, RetrofitClient.sessionEpoch())

            // Let the UI refresh finish under the new epoch before delivering the login signal to the composition.
            oldRefresh.reply(reply)
            // If a stale 301 is published, it can itself recompose the page and start a new load.
            compose.waitUntil(TIMEOUT_MS) { refreshReady() || expiredBannerVisible() }
            assertSessionNotExpired()
            compose.onNodeWithText(STALE_SONG).assertDoesNotExist()

            compose.runOnIdle { refreshTrigger.intValue++ }
            awaitDailyCall(transport, "new-epoch login signal").reply(songs(4, NEW_ACCOUNT_SONG))
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText(NEW_ACCOUNT_SONG).fetchSemanticsNodes().isNotEmpty()
            }
            assertSong(NEW_ACCOUNT_SONG)

            // A second old reply arrives after the new account's songs have rendered. Observe the API's result as well as the UI.
            oldReadRequest.reply(reply)
            assertEquals(
                "The API must not return songs from a previous epoch",
                emptyList<SongItem>(),
                withTimeout(TIMEOUT_MS) { oldRead.await() },
            )
            assertSessionNotExpired()
            assertSong(NEW_ACCOUNT_SONG)
            compose.onNodeWithText(WARM_SONG).assertDoesNotExist()
            compose.onNodeWithText(STALE_SONG).assertDoesNotExist()
            assertEquals(3, transport.count)
        } finally {
            // Release the blocking OkHttp reply before runBlocking waits for its child on failure.
            if (!oldRead.isCompleted) transport.close()
        }
    }

    private fun assertSessionNotExpired() {
        assertEquals(SessionState.LoggedOut, SessionMonitor.state.value)
        compose.onNodeWithText(zhCN.sessionExpiredBanner).assertDoesNotExist()
    }

    private fun startRefresh(transport: DailyTransport): DailyCall {
        val refresh = compose.onNode(enabledRefresh).assertIsDisplayed()
        val buttonInRoot = refresh.fetchSemanticsNode().boundsInRoot
        val iconInRoot = compose.onAllNodes(refreshLabel, useUnmergedTree = true).fetchSemanticsNodes()
            .singleOrNull()?.boundsInRoot
        val touch = tapRefresh("iconInRoot=$iconInRoot; buttonInRoot=$buttonInRoot")
        return awaitDailyCall(transport, "refresh tap: $touch") {
            val errorVisible = compose.onAllNodesWithText(zhCN.loadFailed(null)).fetchSemanticsNodes().isNotEmpty()
            "; refreshReadyAfterTap=${refreshReady()}; loadErrorAfterTap=$errorVisible"
        }.also { compose.onNode(refreshLabel).assertDoesNotExist() }
    }

    private fun tapRefresh(composeBounds: String): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val appPackage = instrumentation.targetContext.packageName
        var windowPackage: String? = null
        var target: RefreshTarget? = null
        var stableSince = 0L
        try {
            // The description belongs to the glyph. Use the visible, clickable button's screen bounds.
            compose.waitUntil(TIMEOUT_MS) {
                val root = automation.rootInActiveWindow
                windowPackage = root?.packageName?.toString()
                val current = root?.takeIf { windowPackage == appPackage }?.let(::findRefreshTarget)
                val now = SystemClock.uptimeMillis()
                if (current != target) {
                    target = current
                    stableSince = now
                }
                current != null && now - stableSince >= STABLE_HITBOX_MS
            }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("No stable refresh hitbox; window=$windowPackage; $composeBounds; lastTarget=$target", timeout)
        }
        val hit = checkNotNull(target)
        val x = hit.buttonOnScreen.exactCenterX()
        val y = hit.buttonOnScreen.exactCenterY()
        val evidence = "$composeBounds; $hit; tap=($x,$y)"
        Log.i(TAG, "Refresh touch: $evidence")
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue("Could not inject action=$action; $evidence", automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        return evidence
    }

    private fun findRefreshTarget(node: AccessibilityNodeInfo): RefreshTarget? {
        if (node.isVisibleToUser && node.contentDescription?.toString() == zhCN.refreshLabel) {
            val button = generateSequence(node) { it.parent }.firstOrNull {
                it.isVisibleToUser && it.isEnabled && it.isClickable
            }
            if (button != null) {
                val label = Rect().also(node::getBoundsInScreen)
                val hitbox = Rect().also(button::getBoundsInScreen)
                if (!label.isEmpty && !hitbox.isEmpty) return RefreshTarget(label, hitbox)
            }
        }
        return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::findRefreshTarget) }
    }

    private fun awaitDailyCall(transport: DailyTransport, source: String, uiEvidence: () -> String = { "" }): DailyCall {
        try {
            // Home starts the POST in a LaunchedEffect after recomposition, so this wait must drive the Compose clock.
            compose.waitUntil(TIMEOUT_MS) { transport.hasPendingCall }
        } catch (timeout: ComposeTimeoutException) {
            val ui = runCatching(uiEvidence).getOrDefault("; UI state unavailable")
            throw AssertionError("Expected POST $DAILY_PATH ($source); intercepted=${transport.requests}$ui", timeout)
        }
        return transport.takePendingCall()
    }

    private data class RefreshTarget(val labelOnScreen: Rect, val buttonOnScreen: Rect)

    private fun awaitRefresh() = compose.waitUntil(TIMEOUT_MS) { refreshReady() }

    private fun refreshReady() = compose.onAllNodes(enabledRefresh).fetchSemanticsNodes().isNotEmpty()

    private fun expiredBannerVisible() =
        compose.onAllNodesWithText(zhCN.sessionExpiredBanner).fetchSemanticsNodes().isNotEmpty()

    private fun assertSong(title: String) = compose.onNodeWithText(title).assertIsDisplayed()

    private fun withHome(newSongs: List<SongItem> = emptyList(), test: (DailyTransport) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val originalCookie = RetrofitClient.getCookie()
        val wasLoggedIn = context.getSharedPreferences("ncrust_settings", Context.MODE_PRIVATE)
            .getBoolean("session_was_logged_in", false)
        check(originalCookie.isNullOrBlank() && !CookieManager.hasCookie(context) && !wasLoggedIn) {
            "Use a clean, signed-out QA installation so SessionMonitor does not schedule a background account check."
        }
        val originalNewSongs = ContentCache.homeNewSongs
        val transport = DailyTransport()
        // Match the FM instrumentation test's scope: replace only the lazy delegate and restore it unconditionally.
        val field = RetrofitClient::class.java.getDeclaredField("plainClient\$delegate").apply { isAccessible = true }
        val originalDelegate = field.get(null)
        try {
            field.set(null, lazyOf(transport.client))
            compose.runOnUiThread {
                compose.activity.enableEdgeToEdge()
                // Give reportApiCode an Android context so a current-epoch 301 can update the real monitor.
                SessionMonitor.init(context)
                assertEquals(SessionState.LoggedOut, SessionMonitor.state.value)
                RetrofitClient.updateCookie(ACCOUNT_A)
                val epoch = RetrofitClient.sessionEpoch()
                ContentCache.putHomeDailySongs(epoch, listOf(SongItem(1, WARM_SONG, null, null, null)), fromWarmup = true)
                ContentCache.putHomeProfile(epoch, PlaylistApi.UserProfile(1, "", ""))
                ContentCache.putHomeRecommendPlaylists(epoch, emptyList(), fromWarmup = true)
                ContentCache.homeNewSongs = newSongs
                ContentCache.markHomeWarmed(epoch)
            }
            compose.setContent {
                if (showHome.value) {
                    NcrustTheme(themeIndex = 0, isDark = false) {
                        CompositionLocalProvider(LocalStrings provides zhCN) {
                            HomeScreen(onSongClick = {}, refreshTrigger = refreshTrigger.intValue)
                        }
                    }
                }
            }
            compose.onNode(enabledRefresh).assertIsDisplayed()
            test(transport)
        } finally {
            compose.mainClock.autoAdvance = true
            try {
                transport.close()
                compose.runOnUiThread { showHome.value = false }
                compose.waitForIdle()
            } finally {
                try {
                    compose.runOnUiThread {
                        // Advancing the epoch also makes both synthetic Home snapshots inaccessible.
                        RetrofitClient.updateCookie(originalCookie)
                        ContentCache.homeNewSongs = originalNewSongs
                        SessionMonitor.init(context)
                    }
                } finally {
                    field.set(null, originalDelegate)
                }
            }
        }
    }

    private class DailyTransport {
        private val pending = LinkedBlockingQueue<DailyCall>()
        private val all = CopyOnWriteArrayList<DailyCall>()
        private val closed = AtomicBoolean()
        val count: Int get() = all.size
        val hasPendingCall: Boolean get() = pending.isNotEmpty()
        val requests = CopyOnWriteArrayList<String>()

        // Never call chain.proceed. Even an unexpected path gets an offline response.
        val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add("${request.method} ${request.url.encodedPath}")
            val response = when (request.url.encodedPath) {
                DAILY_PATH -> {
                    val call = DailyCall(request.method)
                    all.add(call)
                    if (closed.get()) call.abort()
                    pending.add(call)
                    call.result.get(TIMEOUT_MS * 4, TimeUnit.MILLISECONDS)
                }
                "/eapi/w/nuser/account/get" -> Reply("""{"code":200,"profile":{"userId":2}}""")
                "/eapi/v1/discovery/recommend/resource" -> Reply("""{"code":200,"recommend":[]}""")
                "/api/v1/discovery/new/songs" -> Reply("""{"code":200,"data":[]}""")
                else -> FAILED
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(response.status).message("Fixture")
                .body(response.json.toResponseBody("application/json".toMediaType())).build()
        }.build()

        fun takePendingCall(): DailyCall {
            val call = checkNotNull(pending.poll())
            assertEquals("Daily request method", "POST", call.method)
            return call
        }

        fun close() {
            closed.set(true)
            all.forEach { it.abort() }
        }
    }

    private class DailyCall(val method: String) {
        val result = CompletableFuture<Reply>()
        fun reply(response: Reply) { check(result.complete(response)) }
        fun abort() { result.complete(FAILED) }
    }

    private data class Reply(val json: String, val status: Int = 200)

    private companion object {
        const val TAG = "HomeDailyRefreshTest"
        const val TIMEOUT_MS = 5_000L
        const val STABLE_HITBOX_MS = 200L
        const val DAILY_PATH = "/eapi/v2/discovery/recommend/songs"
        const val ACCOUNT_A = "MUSIC_U=home_daily_fixture_a"
        const val ACCOUNT_B = "MUSIC_U=home_daily_fixture_b"
        const val WARM_SONG = "Warm daily fixture"
        const val FRESH_SONG = "Refreshed daily fixture"
        const val STALE_SONG = "Stale daily fixture"
        const val NEW_ACCOUNT_SONG = "New account daily fixture"
        val LOGIN_EXPIRED = Reply("""{"code":301}""")
        val FAILED = Reply("""{"code":503}""", status = 503)

        fun songs(id: Long, title: String) = Reply("""{"code":200,"recommend":[{"id":$id,"name":"$title"}]}""")
    }
}
