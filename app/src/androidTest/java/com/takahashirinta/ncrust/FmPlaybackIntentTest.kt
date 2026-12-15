package com.takahashirinta.ncrust

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.lyric.LyricsCache
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.PlaybackService
import com.takahashirinta.ncrust.player.PlaybackStateManager
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FmPlaybackIntentTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val novel = SongItem(900_741L, "选择的本地夹具", null, null, 180_000L)
    private val initial = SongItem(900_740L, "原队列", null, null, 180_000L)
    private val incoming = mutableStateOf<String?>(null)
    private val paths = ConcurrentLinkedQueue<String>()

    @Test fun aLateFmResponseCannotReplaceANewerManualSelection() {
        val fm = HeldResponse("""{"code":200,"data":[{"song":{"id":900742,"name":"过期 FM"}}]}""")
        withHome(heldPath = FM_PATH, held = fm) {
            tapText(zhCN.fmRadioTitleGeneric)
            fm.awaitEntered(paths)
            tapText(novel.name)
            val selection = awaitSelection(novel.id)
            fm.releaseAndAwait()
            assertRemainsSelected(selection)
            assertEquals("晚回的 FM 不能改变播放模式", QueueModes.SHUFFLE, selection.playMode)
        }
    }

    @Test fun privateFmInstallsValidSongsAndFallsBackWhenNoValidSongWasReturned() {
        for (valid in listOf(true, false)) {
            val fm = if (valid) """{"code":200,"data":[{"song":{"id":900742,"name":"FM 夹具"}},{"id":900742}]}"""
                else """{"code":200,"data":[{"song":{"name":"缺少曲目 ID"}}]}"""
            withHome(fmBody = fm) {
                tapText(zhCN.fmRadioTitleGeneric)
                val id = if (valid) 900_742L else 900_743L
                val selection = awaitSelection(id)
                assertEquals(listOf(id), selection.queue.map { it.id })
                assertEquals(QueueModes.INFINITY, selection.playMode)
                assertTrue(selection.fmMode)
                assertEquals(if (valid) 0 else 1, paths.count { it == DAILY_PATH })
            }
        }
    }

    @Test fun aShareLinkLoadsOnlyMetadataAndCannotOverwriteANewerSelection() {
        withHome {
            receiveShareLink()
            awaitSelection(900_744L)
            await("已保存分享曲目但没有起播") {
                val state = PlaybackStateManager.getState(context)
                state?.songId == 900_744L && !state.isPlaying
            }
            assertTrue("只载入分享曲目不应取音频链接：$paths", paths.none { it == URL_PATH })
        }
        val detail = HeldResponse(LINK_SONG)
        withHome(heldPath = DETAIL_PATH, held = detail) {
            receiveShareLink()
            detail.awaitEntered(paths)
            tapText(novel.name)
            val selection = awaitSelection(novel.id)
            detail.releaseAndAwait()
            assertRemainsSelected(selection)
        }
    }

    private fun receiveShareLink() = instrumentation.runOnMainSync {
        incoming.value = "https://music.163.com/song?id=900744"
    }

    private fun awaitSelection(id: Long): PlaybackStateManager.PlaybackSession {
        var matched: PlaybackStateManager.PlaybackSession? = null
        await("选择 $id；请求路径=$paths") {
            matched = PlaybackStateManager.latestSession?.takeIf { it.queue.getOrNull(it.queueIndex)?.id == id }
            matched != null
        }
        return requireNotNull(matched)
    }

    private fun await(label: String, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        do {
            instrumentation.waitForIdleSync()
            if (ready()) return
            SystemClock.sleep(20L)
        } while (SystemClock.uptimeMillis() < deadline)
        error("等待超时：$label；请求路径=$paths")
    }

    private fun assertRemainsSelected(selection: PlaybackStateManager.PlaybackSession) {
        val deadline = SystemClock.uptimeMillis() + 1_000L
        do {
            instrumentation.waitForIdleSync()
            assertEquals("迟到响应不能替换新点播", selection, PlaybackStateManager.latestSession)
            SystemClock.sleep(20L)
        } while (SystemClock.uptimeMillis() < deadline)
    }

    private class HeldResponse(val body: String) {
        private val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)

        fun awaitEntered(paths: Collection<String>) =
            assertTrue("未收到要挂起的请求；已拦截路径=$paths", entered.await(5L, TimeUnit.SECONDS))

        fun hold() {
            entered.countDown()
            check(release.await(10L, TimeUnit.SECONDS))
        }

        fun releaseAndAwait() {
            release.countDown()
            assertTrue(returned.await(5L, TimeUnit.SECONDS))
        }
    }

    private fun withHome(heldPath: String? = null, held: HeldResponse? = null, fmBody: String = "", body: () -> Unit) {
        val transport = RetrofitClient::class.java.getDeclaredField("plainClient\$delegate").apply { isAccessible = true }
        val original = transport.get(null)
        val fake = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            paths.add(path)
            if (path == heldPath) requireNotNull(held).hold()
            val responseBody = when (path) {
                heldPath -> requireNotNull(held).body
                FM_PATH -> fmBody
                DAILY_PATH -> """{"code":200,"recommend":[{"id":900743,"name":"日推夹具"}]}"""
                DETAIL_PATH -> LINK_SONG
                else -> """{"code":200,"data":[]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(responseBody.toResponseBody("application/json".toMediaType())).build().also {
                    if (path == heldPath) requireNotNull(held).returned.countDown()
                }
        }.build()
        transport.set(null, lazyOf(fake))
        paths.clear()
        try {
            val epoch = RetrofitClient.sessionEpoch()
            ContentCache.putHomeProfile(epoch, PlaylistApi.UserProfile(initial.id, "", ""))
            ContentCache.putHomeDailySongs(epoch, listOf(novel))
            ContentCache.putHomeRecommendPlaylists(epoch, emptyList())
            ContentCache.markHomeWarmed(epoch)
            ContentCache.homeNewSongs = emptyList()
            runBlocking { for (id in initial.id..900_744L) LyricsCache.put(context, id, "", "") }
            PlaybackStateManager.saveSession(context, PlaybackStateManager.PlaybackSession(listOf(initial), 0, QueueModes.SHUFFLE,
                shuffledIndices = listOf(0)))
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.enableEdgeToEdge()
                    activity.setContent {
                        NcrustTheme(themeIndex = 0, isDark = true) {
                            CompositionLocalProvider(LocalStrings provides zhCN) {
                                MainScreen(externalLink = incoming.value, onExternalLinkConsumed = { incoming.value = null })
                            }
                        }
                    }
                }
                tapText(zhCN.tabHome)
                body()
            }
        } finally {
            held?.release?.countDown()
            instrumentation.runOnMainSync {
                PlaybackService.invalidateQueueLoads()
                PlaybackService.recovery.cancel(resetFailures = true)
                PlaybackService.instance?.stopPlaybackService()
                PlaybackStateManager.clearState(context)
                ContentCache.clearAll()
            }
            transport.set(null, original)
        }
    }

    private companion object {
        const val FM_PATH = "/eapi/v1/radio/get"
        const val DAILY_PATH = "/eapi/v2/discovery/recommend/songs"
        const val DETAIL_PATH = "/eapi/v3/song/detail"
        const val URL_PATH = "/eapi/song/enhance/player/url/v1"
        const val LINK_SONG = """{"code":200,"songs":[{"id":900744,"name":"分享夹具","dt":180000}]}"""
    }

    private fun tapText(label: String): Rect {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun visit(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(visit(it)) }
        }
        val deadline = SystemClock.uptimeMillis() + 5_000L
        var previous: Rect? = null
        var since = 0L
        do {
            val bounds = automation.rootInActiveWindow?.let(::visit)?.firstNotNullOfOrNull { node ->
                if (!node.isVisibleToUser || (node.text?.toString() != label && node.contentDescription?.toString() != label)) {
                    null
                } else {
                    val clickable = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
                    Rect().also(clickable::getBoundsInScreen).takeUnless { it.isEmpty }
                }
            }
            val now = SystemClock.uptimeMillis()
            if (bounds != previous) { previous = bounds; since = now }
            if (bounds != null && now - since >= 200L) {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(automation.injectInputEvent(event, true))
                    } finally { event.recycle() }
                }
                return bounds
            }
            SystemClock.sleep(20L)
        } while (SystemClock.uptimeMillis() < deadline)
        val root = automation.rootInActiveWindow
        val labels = root?.takeIf { it.packageName == "com.takahashirinta.ncrust" }?.let(::visit)
            ?.mapNotNull { it.text ?: it.contentDescription }?.take(24)?.toList()
        error("找不到可点击的控件：$label；窗口=${root?.packageName}；控件=$labels")
    }
}
