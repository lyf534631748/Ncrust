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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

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

    @Test fun fmDislikeAdvancesOnlyAfterConfirmedSuccess() {
        for (code in listOf(200, 500)) {
            val feedback = HeldResponse("""{"code":$code}""")
            withPlayableHome(fmBody = FM_SONGS, feedback = feedback) {
                tapText(zhCN.fmRadioTitleGeneric)
                val original = awaitSelection(FIRST_FM_ID)
                awaitPlayable(FIRST_FM_ID)
                tapText(zhCN.playerActions.dislike)
                tapText(zhCN.playerActions.fmDislike)
                feedback.awaitEntered(paths)
                assertEquals(original, PlaybackStateManager.latestSession)
                feedback.releaseAndAwait()
                if (code == 200) {
                    val advanced = awaitSelection(SECOND_FM_ID)
                    assertEquals("反馈成功不直接修改本地队列", original.queue, advanced.queue)
                } else {
                    assertRemainsSelected(original)
                }
                assertEquals(1, paths.count { it == FM_TRASH_PATH })
            }
        }
    }

    @Test fun aLateFmDislikeCannotAdvancePastANewerSelection() {
        val feedback = HeldResponse("""{"code":200}""")
        withPlayableHome(fmBody = FM_SONGS, feedback = feedback) {
            tapText(zhCN.fmRadioTitleGeneric)
            awaitSelection(FIRST_FM_ID)
            awaitPlayable(FIRST_FM_ID)
            tapText(zhCN.playerActions.dislike)
            tapText(zhCN.playerActions.fmDislike)
            feedback.awaitEntered(paths)
            tapText(zhCN.nextButton)
            val newerSelection = awaitSelection(SECOND_FM_ID)
            awaitPlayable(SECOND_FM_ID)
            feedback.releaseAndAwait()
            assertRemainsSelected(newerSelection)
            assertEquals(1, paths.count { it == FM_TRASH_PATH })
        }
    }

    @Test fun ordinaryTracksAndFmDailyFallbackOnlyOfferASingleSkip() {
        for (fallback in listOf(false, true)) {
            withPlayableHome(fmBody = """{"code":200,"data":[]}""") {
                tapText(if (fallback) zhCN.fmRadioTitleGeneric else novel.name)
                val id = if (fallback) 900_743L else novel.id
                awaitSelection(id)
                awaitPlayable(id)
                tapText(zhCN.playerActions.dislike)
                await("仅跳过操作出现") { visibleLabel(zhCN.playerActions.skipOnce) }
                assertFalse(visibleLabel(zhCN.playerActions.fmDislike))
                tapText(zhCN.playerActions.skipOnce)
                if (fallback) {
                    await("FM 日推兜底可以尝试续播") { paths.count { it == FM_PATH } >= 2 }
                } else {
                    awaitSelection(initial.id)
                }
                assertTrue("仅跳过不发送 FM 反馈：$paths", FM_TRASH_PATH !in paths)
                assertTrue("仅跳过不改动收藏：$paths", paths.none { it.endsWith("/radio/like") })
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

    private fun awaitPlayable(id: Long) = await("曲目 $id 进入真实播放器") {
        var playing = false
        instrumentation.runOnMainSync {
            playing = PlaybackService.instance?.let { it.currentSongId() == id && it.player.isPlaying } == true
        }
        playing
    }

    private fun withPlayableHome(fmBody: String, feedback: HeldResponse? = null, body: () -> Unit) {
        SilentAudioServer().use { audio ->
            withHome(
                heldPath = if (feedback == null) null else FM_TRASH_PATH,
                held = feedback,
                fmBody = fmBody,
                audioUrl = audio.url,
                body = body,
            )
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

    private fun withHome(
        heldPath: String? = null,
        held: HeldResponse? = null,
        fmBody: String = "",
        audioUrl: String? = null,
        body: () -> Unit,
    ) {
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
                URL_PATH -> if (audioUrl != null) """{"code":200,"data":[{"code":200,"url":"$audioUrl"}]}"""
                    else """{"code":200,"data":[]}"""
                else -> """{"code":200,"data":[]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(responseBody.toResponseBody("application/json".toMediaType())).build().also {
                    if (path == heldPath) requireNotNull(held).returned.countDown()
                }
        }.build()
        val originalCookie = RetrofitClient.getCookie()
        transport.set(null, lazyOf(fake))
        paths.clear()
        try {
            if (audioUrl != null) instrumentation.runOnMainSync { RetrofitClient.updateCookie("MUSIC_U=fm_feedback_fixture") }
            val epoch = RetrofitClient.sessionEpoch()
            ContentCache.putHomeProfile(epoch, PlaylistApi.UserProfile(initial.id, "", ""))
            ContentCache.putHomeDailySongs(epoch, listOf(novel))
            ContentCache.putHomeRecommendPlaylists(epoch, emptyList())
            ContentCache.markHomeWarmed(epoch)
            ContentCache.homeNewSongs = emptyList()
            runBlocking { for (id in initial.id..900_746L) LyricsCache.put(context, id, "", "") }
            PlaybackStateManager.saveSession(context, PlaybackStateManager.PlaybackSession(listOf(initial), 0, QueueModes.SHUFFLE,
                shuffledIndices = listOf(0)))
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.enableEdgeToEdge()
                    activity.setContent {
                        NcrustTheme(themeIndex = 0, isDark = true) {
                            CompositionLocalProvider(LocalStrings provides zhCN) {
                                Scaffold {
                                    MainScreen(externalLink = incoming.value, onExternalLinkConsumed = { incoming.value = null })
                                }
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
                if (audioUrl != null) RetrofitClient.updateCookie(originalCookie)
            }
            transport.set(null, original)
        }
    }

    private class SilentAudioServer : AutoCloseable {
        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/fixture.wav"
        private val wav = ByteBuffer.allocate(44 + 8_000 * 2 * 120).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(capacity() - 8).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(capacity() - 44)
        }.array()
        private val worker = thread(name = "fm-audio-loopback", isDaemon = true) {
            try {
                while (true) socket.accept().use { connection ->
                    try {
                        connection.soTimeout = 2_000
                        val input = connection.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val headers = generateSequence { input.readLine()?.takeIf(String::isNotEmpty) }.toList()
                        val range = headers.firstOrNull { it.startsWith("Range: bytes=", ignoreCase = true) }
                        val start = range?.substringAfter('=')?.substringBefore('-')?.toIntOrNull()?.coerceIn(0, wav.lastIndex) ?: 0
                        val status = if (range == null) "200 OK" else "206 Partial Content"
                        val contentRange = if (range == null) "" else "Content-Range: bytes $start-${wav.lastIndex}/${wav.size}\r\n"
                        val response = "HTTP/1.1 $status\r\nContent-Type: audio/wav\r\n${contentRange}" +
                            "Content-Length: ${wav.size - start}\r\nConnection: close\r\n\r\n"
                        connection.getOutputStream().apply {
                            write(response.toByteArray(Charsets.US_ASCII))
                            write(wav, start, wav.size - start)
                        }
                    } catch (_: IOException) {
                        // Seeking or stopping can close the socket before the body is drained.
                    }
                }
            } catch (e: SocketException) {
                if (!socket.isClosed) throw e
            }
        }
        override fun close() { socket.close(); worker.join(3_000) }
    }

    private companion object {
        const val FM_PATH = "/eapi/v1/radio/get"
        const val FM_TRASH_PATH = "/eapi/radio/trash/add"
        const val DAILY_PATH = "/eapi/v2/discovery/recommend/songs"
        const val DETAIL_PATH = "/eapi/v3/song/detail"
        const val URL_PATH = "/eapi/song/enhance/player/url/v1"
        const val LINK_SONG = """{"code":200,"songs":[{"id":900744,"name":"分享夹具","dt":180000}]}"""
        const val FIRST_FM_ID = 900_742L
        const val SECOND_FM_ID = 900_745L
        const val FM_SONGS = """{"code":200,"data":[{"id":900742,"name":"FM 夹具一"},{"id":900745,"name":"FM 夹具二"},{"id":900746,"name":"FM 夹具三"}]}"""
    }

    private fun visit(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(visit(it)) }
    }

    private fun visibleLabel(label: String): Boolean = instrumentation.uiAutomation.rootInActiveWindow?.let(::visit)?.any {
        it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
    } == true

    private fun tapText(label: String): Rect {
        val automation = instrumentation.uiAutomation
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
