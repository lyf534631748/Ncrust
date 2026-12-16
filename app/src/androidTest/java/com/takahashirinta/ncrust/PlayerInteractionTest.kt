package com.takahashirinta.ncrust

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.lyric.LrcLine
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumItem
import com.takahashirinta.ncrust.network.model.ArtistItem
import com.takahashirinta.ncrust.player.SleepTimer
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.heightClassFor
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.player.LocalPlayerCoverTransition
import com.takahashirinta.ncrust.ui.player.PlayerCardOverlay
import com.takahashirinta.ncrust.ui.player.PlayerCoverTransitionController
import com.takahashirinta.ncrust.ui.player.SongArtworkVisibility
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold

/** 使用真实屏幕坐标验证 Compose 命中；语义 ACTION_CLICK 会绕过遮挡。 */
@RunWith(AndroidJUnit4::class)
class PlayerInteractionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val song = SongItem(25, "当前曲目 25", null, null, 120_000)
    private val flightLyric = "过渡歌词夹具"
    private val flightQueueSong = song.copy(id = 26, name = "过渡队列夹具")
    private val queue = List(49) { index ->
        if (index == 24) song else SongItem(index + 100L, "队列曲目 ${index + 1}", null, null, 120_000)
    }

    @Test
    fun holdingMiniPlayerTitleDoesNotTintItsBackground() = player(
        fixtureSong = song.copy(artists = listOf(ArtistItem(name = "测试歌手"))),
    ) { progress, showSong, _ ->
        showSong()
        tap(await("收起播放器") { it.contentDescription?.toString() == zhCN.collapsePlayer })
        awaitProgress(progress, 0f)
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val screen = checkNotNull(automation.takeScreenshot())
        val miniTop = try { screen.height - (144 * density).toInt() } finally { screen.recycle() }
        val title = await("迷你播放器歌名与歌手", stableForMs = 200) {
            it.isClickable && it.hasTextLine(song.name) && it.hasTextLine("测试歌手") &&
                Rect().also(it::getBoundsInScreen).top >= miniTop - 1
        }
        fun titlePixels(): IntArray {
            val bitmap = checkNotNull(automation.takeScreenshot())
            return try {
                IntArray(title.width() * title.height()).also {
                    bitmap.getPixels(it, 0, title.width(), title.left, title.top, title.width(), title.height())
                }
            } finally {
                bitmap.recycle()
            }
        }
        val before = titlePixels()
        assertTrue("截图应包含文字和胶囊底色", before.any { it != before.first() })
        val checkHeld = {
            SystemClock.sleep(250)
            assertTrue("按住文字不应立即展开播放器", progress.value == 0f)
            assertTrue("按住文字不应出现高亮底色", before.contentEquals(titlePixels()))
        }
        stroke(title, title, 0, beforeRelease = checkHeld, cancel = true)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(250)
        assertTrue("取消触摸应保持折叠且不残留底色", progress.value == 0f && before.contentEquals(titlePixels()))
        stroke(title, title, 0, beforeRelease = checkHeld)
        awaitProgress(progress, 1f)
    }

    @Test
    fun miniAndFullPlayerSharePlayModeWithoutTriggeringTransport() {
        var transportCalls = 0
        player(
            onPlayPause = { transportCalls++ },
            onPlayNext = { transportCalls++ },
        ) { progress, showSong, _ ->
            showSong()
            val density = instrumentation.targetContext.resources.displayMetrics.density
            val touchSize = (48 * density).toInt()
            val screen = checkNotNull(automation.takeScreenshot())
            val miniTop = try { screen.height - (144 * density).toInt() } finally { screen.recycle() }
            fun modeButton(mode: Int, mini: Boolean = false): Rect =
                await(zhCN.playModeLabels[mode], minWidthPx = touchSize - 1, stableForMs = 200) {
                    it.isClickable && it.isEnabled && it.contentDescription?.toString() == zhCN.playModeButton &&
                        it.stateDescription?.toString() == zhCN.playModeLabels[mode] &&
                        Rect().also(it::getBoundsInScreen).let { bounds ->
                            bounds.height() >= touchSize - 1 && (!mini || bounds.top >= miniTop - 1)
                        }
                }
            fun collapse() {
                tap(await("收起播放器") { it.contentDescription?.toString() == zhCN.collapsePlayer })
                awaitProgress(progress, 0f)
            }

            modeButton(QueueModes.CYCLE)
            collapse()
            tap(modeButton(QueueModes.CYCLE, mini = true))
            val miniMode = modeButton(QueueModes.SINGLE, mini = true)
            assertTrue("点迷你栏播放模式不应展开播放器", progress.value == 0f)
            val miniTitle = await("迷你播放器歌名", stableForMs = 200) {
                it.isClickable && it.hasTextLine(song.name) &&
                    Rect().also(it::getBoundsInScreen).top >= miniTop - 1
            }
            assertTrue("歌名与播放模式热区不可重叠", !Rect.intersects(miniTitle, miniMode))
            tap(miniTitle)
            awaitProgress(progress, 1f)
            tap(modeButton(QueueModes.SINGLE))
            modeButton(QueueModes.SHUFFLE)
            assertTrue("点全屏播放模式不应关闭播放器", progress.value == 1f)
            collapse()
            modeButton(QueueModes.SHUFFLE, mini = true)
            assertTrue("切换播放模式不应触发播放或下一首", transportCalls == 0)
        }
    }

    @Test
    fun playerControlsQualityQueueDragAndClearReceiveRealTouches() = player(themeIndex = 1) { state, showSong, clearCount ->
        showSong()
        val density = instrumentation.targetContext.resources.displayMetrics.density
        fun queueButtonBounds(icon: AccessibilityNodeInfo): AccessibilityNodeInfo? =
            generateSequence(icon) { it.parent }.firstOrNull { it.isVisibleToUser && it.isClickable && it.isEnabled }
        fun queueButtonMatches(node: AccessibilityNodeInfo) = node.contentDescription?.toString() == zhCN.queueButton
        fun currentRowMarker(shot: Bitmap, viewport: Rect): Rect {
            // Only the current row draws a continuous crimson bar at the left edge.
            val x = viewport.left + density.toInt()
            var start = viewport.top
            var longest = Rect()
            for (y in viewport.top..viewport.bottom) {
                val pixel = if (y < viewport.bottom) shot.getPixel(x, y) else AndroidColor.BLACK
                val red = AndroidColor.red(pixel)
                if (red > 150 && red - AndroidColor.green(pixel) > 55) continue
                if (y - start > longest.height()) longest.set(x, start, x + 1, y)
                start = y + 1
            }
            return longest.takeIf { it.height() > 22 * density } ?: Rect()
        }

        fun tapUntilProgress(label: String, expected: Float, match: (AccessibilityNodeInfo) -> Boolean) {
            repeat(3) {
                tap(await(label, stableForMs = 180, match = match))
                val deadline = SystemClock.uptimeMillis() + 1_500
                while (SystemClock.uptimeMillis() < deadline) {
                    if (state.value == expected) return
                    SystemClock.sleep(25)
                }
            }
            awaitProgress(state, expected)
        }
        fun miniTitleMatches(node: AccessibilityNodeInfo) =
            node.hasTextLine(song.name) && (node.isClickable || node.parent?.isClickable == true)

        tapUntilProgress("收起播放器", 0f) { it.contentDescription?.toString() == zhCN.collapsePlayer }
        tapUntilProgress("迷你栏标题", 1f, ::miniTitleMatches)
        // 同一个语义节点会随封面变形；等无障碍坐标完成更新后再按下。
        val cover = await("全屏封面", minWidthPx = (100 * density).toInt()) {
            it.contentDescription?.toString() == song.name
        }
        val coverEnd = Rect(cover).apply { offset(0, (height() * 0.75f).toInt()) }
        var minProgress = 1f
        stroke(cover, coverEnd, 14) { minProgress = minOf(minProgress, state.value) }
        assertTrue("封面 $cover 的下拉应推动播放器，实际最低进度 $minProgress", minProgress < 0.85f)
        awaitProgress(state, 0f)

        tapUntilProgress("迷你栏标题", 1f, ::miniTitleMatches)
        tap(await("音质胶囊", stableForMs = 200) { it.text?.toString() == zhCN.qualityOptions[3] })
        await("音质浮窗标题") { it.text?.toString() == zhCN.qualitySectionTitle }
        tap(await("较好音质选项", stableForMs = 200) { it.text?.toString() == zhCN.qualityOptions[1] })
        await("浮窗关闭后的收起按钮") { it.contentDescription?.toString() == zhCN.collapsePlayer }
        await("浮窗关闭后显示较好音质") { it.text?.toString() == zhCN.qualityOptions[1] }
        awaitProgress(state, 1f)

        tap(await("播放队列开关", stableForMs = 200, boundsFrom = ::queueButtonBounds, match = ::queueButtonMatches))
        val viewport = await("播放队列正文视口", stableForMs = 200) { it.isScrollable }
        fun queueMarker(): Rect {
            val shot = checkNotNull(automation.takeScreenshot())
            return try { currentRowMarker(shot, viewport) } finally { shot.recycle() }
        }
        val marker = queueMarker()
        assertTrue("第 25 首未绘制在队列视口中部：视口=$viewport，当前行标记=$marker",
            !marker.isEmpty && kotlin.math.abs(marker.centerY() - viewport.centerY()) <= (24 * density).toInt())
        val before = Rect(marker).apply { offset(viewport.centerX() - centerX(), 0) }
        val distance = minOf((64 * density).toInt(), (viewport.bottom - before.centerY()) * 2 / 3)
        assertTrue("队列正文没有足够的下拉空间：视口=$viewport，当前曲=$before", distance >= (24 * density).toInt())
        var minDuringDrag = 1f
        fun sampleProgress() = instrumentation.runOnMainSync { minDuringDrag = minOf(minDuringDrag, state.value) }
        val dragEnd = Rect(before).apply { offset(0, distance) }
        val beforeScroll = checkNotNull(automation.takeScreenshot())
        try {
            stroke(before, dragEnd, moves = 16, beforeRelease = {
                assertTrue("拖动中播放器应保持完全展开，实际最低进度 $minDuringDrag", minDuringDrag == 1f)
                // 停住手指再抬起，避免惯性滚动把当前行带出视口。
                SystemClock.sleep(180)
                sampleProgress()
                assertTrue("抬手前播放器应保持完全展开，实际最低进度 $minDuringDrag", minDuringDrag == 1f)
            }, onMove = ::sampleProgress)
            SystemClock.sleep(450)
            sampleProgress()
            assertTrue("竖滑后播放器仍应展开，实际最低进度 $minDuringDrag", minDuringDrag == 1f)
            assertTrue("竖滑后播放器仍应展开，实际进度 ${state.value}", state.value == 1f)
            // 该云机的辅助功能树在真实滚动后偶尔仍回报旧行坐标；直接比较正文区域像素确认画面已滚动。
            val afterScroll = checkNotNull(automation.takeScreenshot())
            try {
                var changedSamples = 0
                for (y in viewport.top until viewport.bottom step 4) {
                    for (x in viewport.left until viewport.right step 4) {
                        if (beforeScroll.getPixel(x, y) != afterScroll.getPixel(x, y)) changedSamples++
                    }
                }
                assertTrue("队列正文滚动后画面未变化（采样差异 $changedSamples）", changedSamples > 500)
            } finally {
                afterScroll.recycle()
            }
        } finally {
            beforeScroll.recycle()
        }

        val scrolledMarker = queueMarker()
        assertTrue("队列应已离开初始居中位置：$marker → $scrolledMarker",
            !scrolledMarker.isEmpty && scrolledMarker.centerY() > marker.centerY() + (24 * density).toInt())
        val collapse = await(zhCN.collapsePlayer) { it.contentDescription?.toString() == zhCN.collapsePlayer }
        val screenHeight = checkNotNull(automation.takeScreenshot()).let { shot -> shot.height.also { shot.recycle() } }
        var lowest = 1f
        stroke(collapse, Rect(collapse).apply { offset(0, (screenHeight * .73f).toInt()) },
            moves = 5, fractions = listOf(.2f, .6f, 1f, .6f, .08f)) { lowest = minOf(lowest, state.value) }
        assertTrue("应拖到迷你终点再反向展开，实际最低进度 $lowest", lowest == 0f)
        awaitProgress(state, 1f)
        val deadline = SystemClock.uptimeMillis() + 2_000
        var restoredMarker: Rect
        do {
            restoredMarker = queueMarker()
            if (closeBounds(scrolledMarker, restoredMarker, 4)) break
            SystemClock.sleep(25)
        } while (SystemClock.uptimeMillis() < deadline)
        assertTrue("反向手势不应重置队列滚动位置：$scrolledMarker → $restoredMarker",
            closeBounds(scrolledMarker, restoredMarker, 4))

        // 队列头部不随正文滚动，继续用真实触摸验证播放模式与清空队列的二次确认。
        tap(await("顺序循环", stableForMs = 200) { it.contentDescription?.toString() == zhCN.playModeLabels[0] })
        await("切换后为单曲循环") { it.contentDescription?.toString() == zhCN.playModeLabels[1] }
        val more = "${zhCN.queueTitle} · ${zhCN.playlists.manage}"
        fun openClearConfirmation(): Rect {
            tap(await("队列更多操作", stableForMs = 200) { it.contentDescription?.toString() == more })
            tap(await("清空队列菜单项", stableForMs = 200) { it.text?.toString() == zhCN.clearQueue })
            // 底部入场动画结束前，语义可见的按钮仍在移动，不能用该帧坐标注入触摸。
            return await("确认窗中的取消按钮", stableForMs = 200) { it.text?.toString() == zhCN.cancel }
        }
        tap(openClearConfirmation())
        await("取消后仍显示队列") { it.text?.toString() == zhCN.queueTitle }
        assertTrue("取消不能清空队列", clearCount() == 0)
        val cancel = openClearConfirmation()
        tap(await("确认清空") {
            val rect = Rect().also(it::getBoundsInScreen)
            it.text?.toString() == zhCN.clearQueue &&
                rect.left >= cancel.right && rect.centerY() in cancel.top..cancel.bottom
        })
        await("清空后的空队列") { it.text?.toString() == zhCN.emptyQueue }
        assertTrue("只清空一次，实际 ${clearCount()} 次", clearCount() == 1)
    }

    @Test
    fun coverAndLyricsBackgroundHaveDistinctTouchAndAccessibilityActions() = player(
        fixtureLyrics = true,
        lyricLines = listOf(LrcLine(0L, flightLyric)) + (1..12).map { LrcLine(it * 10_000L, "歌词回归第 $it 行") },
    ) { progress, showSong, _ ->
        showSong()
        fun cover() = await(zhCN.playerActions.showLyrics, stableForMs = 180) {
            it.contentDescription?.toString() == song.name && it.hasClickAction(zhCN.playerActions.showLyrics)
        }
        fun background() = await(zhCN.playerActions.showCover, stableForMs = 200) {
            it.contentDescription?.toString() == zhCN.playerActions.showCover && it.hasClickAction(zhCN.playerActions.showCover)
        }
        tap(cover())
        val panel = background()
        val line = await("可跳转的歌词行", stableForMs = 150) { it.hasTextLine("歌词回归第 1 行") && it.isClickable }
        tap(line)
        await("歌词行被选中，面板未关闭") { it.hasTextLine("歌词回归第 1 行") && it.isSelected }
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val y = panel.centerY()
        stroke(Rect(panel.left, y, panel.right, y + 1),
            Rect(panel.left, y - (56 * density).toInt(), panel.right, y - (56 * density).toInt()), moves = 12)
        background()
        assertTrue("滚动歌词不能收起播放器", progress.value == 1f)
        // 文本行的 start/end padding 属于背景；不使用语义 ACTION_CLICK 代替真触点。
        val x = panel.left + (8 * density).toInt()
        tap(Rect(x, panel.centerY(), x + 1, panel.centerY() + 1))
        cover()

        tap(cover())
        background()
        val root = checkNotNull(automation.rootInActiveWindow)
        fun returnAction(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && node.contentDescription?.toString() == zhCN.playerActions.showCover &&
                node.hasClickAction(zhCN.playerActions.showCover)
            ) return node
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::returnAction) }
        }
        assertTrue("无障碍的返回封面操作必须可执行",
            returnAction(root)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
        cover()
    }

    @Test
    fun noLyricsStateStillReturnsToCoverAndTimerCanBeStartedAndCancelled() = player(
        fixtureLyrics = true, lyricLines = emptyList(),
    ) { _, showSong, _ ->
        instrumentation.runOnMainSync { SleepTimer.cancel() }
        try {
            showSong()
            fun tapIcon(label: String) = tap(await(label, stableForMs = 180) {
                it.isClickable && it.contentDescription?.toString() == label
            })
            tapIcon(song.name)
            await(zhCN.noLyrics) { it.hasTextLine(zhCN.noLyrics) }
            val background = await(zhCN.playerActions.showCover) {
                it.isClickable && it.contentDescription?.toString() == zhCN.playerActions.showCover
            }
            tap(background)
            await(zhCN.playerActions.showLyrics) {
                it.contentDescription?.toString() == song.name && it.hasClickAction(zhCN.playerActions.showLyrics)
            }
            tapIcon(zhCN.sleepTimer)
            fun tapTimerOption(label: String) = tap(await(label, stableForMs = 200,
                boundsFrom = { node -> generateSequence(node) { it.parent }.firstOrNull { it.isClickable } },
            ) { it.hasTextLine(label) })
            tapTimerOption(zhCN.sleepTimerMinutes(15))
            instrumentation.waitForIdleSync()
            assertTrue("播放器应启动与设置页共用的定时器", SleepTimer.selectedMinutes.value == 15)
            tapIcon(zhCN.sleepTimer)
            tapTimerOption(zhCN.sleepTimerOff)
            instrumentation.waitForIdleSync()
            assertTrue("关闭应取消共用的定时器", SleepTimer.selectedMinutes.value == 0)
        } finally {
            instrumentation.runOnMainSync { SleepTimer.cancel() }
        }
    }

    @Test
    fun sharedPlayerElementsStayDrawnAndMoveWhileTheFingerIsHeld() {
        val url = "file:///ncrust-shared-player-fixture.png"
        val track = song.copy(artists = listOf(ArtistItem(name = "转场歌手")), album = AlbumItem(name = "夹具", picUrl = url))
        val cache = checkNotNull(instrumentation.targetContext.imageLoader.memoryCache)
        val key = MemoryCache.Key(url)
        cache[key] = MemoryCache.Value(Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.RED)
        }.asImage())
        try {
            var plays = 0
            var skips = 0
            player(fixtureSong = track, dragWindowFraction = .48f, themeIndex = 2, playbackProgress = .72f,
                onPlayPause = { plays++ }, onPlayNext = { skips++ }) { progress, showSong, _ ->
                showSong()
                val full = sharedFrame(track)
                tap(full.play)
                tap(full.next)
                val from = Rect(full.cover).apply { bottom = top + height() / 2 }
                val to = Rect(from).apply { offset(0, (full.screenHeight * .41f).toInt()) }
                var moves = 0
                lateinit var middle: SharedFrame
                lateinit var nearMini: SharedFrame
                val down = (1..16).map { it / 16f }
                stroke(from, to, moves = 16, fractions = down + down.subList(8, 15).reversed() + down.subList(9, 16), onMove = {
                    when (++moves) {
                        9 -> {
                            assertTrue("实际下拉没有进入中间帧：${progress.value}", progress.value in 0.40f..0.75f)
                            middle = sharedFrame(track)
                        }
                        16 -> {
                            assertTrue("手指未到达靠近迷你栏的过渡帧：${progress.value}", progress.value in 0.10f..0.35f)
                            nearMini = sharedFrame(track)
                        }
                        23 -> {
                            val reversed = sharedFrame(track)
                            for ((before, after) in listOf(middle.cover to reversed.cover, middle.title to reversed.title,
                                middle.artist to reversed.artist, middle.play to reversed.play, middle.next to reversed.next,
                                middle.track to reversed.track)) {
                                assertTrue("反向拖回同一位置不应跳帧：$before → $after", closeBounds(before, after, 4))
                            }
                        }
                    }
                })
                awaitProgress(progress, 0f)
                val mini = sharedFrame(track)
                tap(mini.play)
                tap(mini.next)
                instrumentation.runOnMainSync {
                    assertTrue("展开和迷你两端的播放、下一首都必须响应触摸：$plays/$skips", plays == 2 && skips == 2)
                }
                for ((label, frames) in listOf(
                    "封面宽度" to listOf(full.cover, middle.cover, nearMini.cover, mini.cover).map { it.width() },
                    "歌名字形纵坐标" to listOf(full.title, middle.title, nearMini.title, mini.title).map { it.centerY() },
                    "歌手字形纵坐标" to listOf(full.artist, middle.artist, nearMini.artist, mini.artist).map { it.centerY() },
                    "播放键横坐标" to listOf(full.play, middle.play, nearMini.play, mini.play).map { it.centerX() },
                    "下一首横坐标" to listOf(full.next, middle.next, nearMini.next, mini.next).map { it.centerX() },
                    "进度轨道纵坐标" to listOf(full.track, middle.track, nearMini.track, mini.track).map { it.centerY() },
                )) {
                    val deltas = frames.zipWithNext { a, b -> b - a }
                    assertTrue("$label 应随手指连续移动：$frames", deltas.all { it > 0 } || deltas.all { it < 0 })
                }
                assertTrue("歌名和歌手应逐步缩小：$full → $middle → $nearMini → $mini",
                    listOf(full.title, middle.title, nearMini.title, mini.title).zipWithNext().all { (a, b) -> a.height() > b.height() } &&
                    listOf(full.artist, middle.artist, nearMini.artist, mini.artist).zipWithNext().all { (a, b) -> a.height() > b.height() })
            }
        } finally {
            cache.remove(key)
        }
    }

    @Test
    fun lyricsFlyOutAndBackWithTheCollapseGesture() = checkPanelFlight(lyrics = true)

    @Test
    fun queueFliesOutAndBackWithTheCollapseGesture() = checkPanelFlight(lyrics = false)

    private fun checkPanelFlight(lyrics: Boolean) = player(
        dragWindowFraction = .45f, fixtureLyrics = lyrics, fixtureQueue = listOf(flightQueueSong), fixtureQueueIndex = 0,
    ) { progress, showSong, _ ->
        showSong()
        val toggleLabel = if (lyrics) song.name else zhCN.queueButton
        tap(await(toggleLabel, stableForMs = 200, boundsFrom = { node -> if (node.isClickable) node else node.parent ?: node }) {
            it.contentDescription?.toString() == toggleLabel
        })
        val panelLabel = if (lyrics) flightLyric else flightQueueSong.name
        fun frame(): List<Rect> {
            val panel = await(panelLabel, stableForMs = 120) { it.hasTextLine(panelLabel) }
            val arrow = await(zhCN.collapsePlayer) { it.contentDescription?.toString() == zhCN.collapsePlayer }
            val previous = await(zhCN.prevButton) { it.contentDescription?.toString() == zhCN.prevButton }
            val shot = checkNotNull(automation.takeScreenshot())
            return try {
                listOf(panelLabel to panel, zhCN.collapsePlayer to arrow, zhCN.prevButton to previous)
                    .map { (label, bounds) -> playerInk(shot, label, bounds, minimum = 85) }
            } finally {
                shot.recycle()
            }
        }
        fun sameFrame(expected: List<Rect>, actual: List<Rect>) =
            expected.zip(actual).all { (before, after) -> closeBounds(before, after, 4) }
        fun awaitFullFrame(expected: List<Rect>) {
            awaitProgress(progress, 1f)
            val deadline = SystemClock.uptimeMillis() + 2_000
            do {
                val shot = checkNotNull(automation.takeScreenshot())
                val actual = try {
                    // At a known endpoint the original glyph boxes are more reliable than cached semantics.
                    expected.map { playerInkOrNull(shot, Rect(it).apply { inset(-4, -4) }, minimum = 85) }
                } finally { shot.recycle() }
                if (actual.none { it == null } && sameFrame(expected, actual.filterNotNull())) return
                if (SystemClock.uptimeMillis() >= deadline) {
                    throw AssertionError("全屏终态没有恢复：$expected → $actual")
                }
                SystemClock.sleep(25)
            } while (true)
        }
        val full = frame()
        val from = await(zhCN.collapsePlayer) { it.contentDescription?.toString() == zhCN.collapsePlayer }
        val screenHeight = checkNotNull(automation.takeScreenshot()).let { shot -> shot.height.also { shot.recycle() } }
        val to = Rect(from).apply { offset(0, (screenHeight * .22f).toInt()) }
        var step = 0
        var middle = emptyList<Rect>()
        stroke(from, to, moves = 7, fractions = listOf(.2f, .4f, .8f, 1f, .8f, .4f, .05f)) {
            when (++step) {
                3 -> {
                    assertTrue("手指必须穿过旧版 0.7 的可见阈值：${progress.value}", progress.value in 0.50f..0.68f)
                    middle = frame()
                    for ((before, after) in full.zip(middle)) {
                        assertTrue("面板、收起和上一首应同步缩小并上移：$before → $after",
                            after.width() < before.width() && after.centerY() < before.centerY())
                    }
                }
                5 -> {
                    val reversed = frame()
                    assertTrue("反向回到同一进度时不应跳帧：$middle → $reversed", sameFrame(middle, reversed))
                }
            }
        }
        awaitFullFrame(full)

        stroke(from, to, moves = 8)
        awaitProgress(progress, 0f)
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val deadline = SystemClock.uptimeMillis() + 2_000
        var miniInk: Rect? = null
        do {
            val shot = checkNotNull(automation.takeScreenshot())
            try {
                // Use the mini bar's actual render, not an accessibility rectangle cached at the panel header.
                val top = shot.height - (144 * density).toInt()
                val titleArea = Rect(shot.width / 6, top, shot.width / 2, top + (60 * density).toInt())
                miniInk = playerInkOrNull(shot, titleArea, minimum = 136)
            } finally {
                shot.recycle()
            }
            if (miniInk != null) break
            SystemClock.sleep(25)
        } while (SystemClock.uptimeMillis() < deadline)
        tap(checkNotNull(miniInk) { "迷你栏歌名没有在屏幕底部绘制" })
        awaitFullFrame(full)
    }

    @Test
    fun favoriteTogglesFromOutlineToRedFillAndBack() {
        val context = instrumentation.targetContext
        check(!CookieManager.hasCookie(context)) { "收藏用例只允许运行在未登录的测试包" }
        val fixture = song.copy(id = Long.MAX_VALUE, name = "本地收藏夹具")
        assertTrue("收藏夹具必须未收藏", !LibraryManager.isSongSaved(context, fixture.id))
        try {
            player(fixtureSong = fixture) { _, showSong, _ ->
                showSong()
                val heart = await("收藏爱心", stableForMs = 120) { it.contentDescription?.toString() == zhCN.addToLibraryButton }
                fun colors(): Pair<Int, Int> {
                    instrumentation.waitForIdleSync()
                    val shot = checkNotNull(automation.takeScreenshot())
                    try {
                        var foreground = 0
                        var red = 0
                        for (y in heart.top until heart.bottom) for (x in heart.left until heart.right) {
                            val pixel = shot.getPixel(x, y)
                            val r = AndroidColor.red(pixel)
                            val g = AndroidColor.green(pixel)
                            val b = AndroidColor.blue(pixel)
                            if (r > 230 && g > 230 && b > 230) foreground++
                            if (r > 220 && g in 35..120 && b in 35..120) red++
                        }
                        return foreground to red
                    } finally { shot.recycle() }
                }
                val (outline, beforeRed) = colors()
                assertTrue("未收藏应绘制白色空心：$outline/$beforeRed", outline > 20 && beforeRed == 0)
                fun awaitColors(match: (Pair<Int, Int>) -> Boolean): Pair<Int, Int> {
                    val deadline = SystemClock.uptimeMillis() + 1_500
                    do {
                        val frame = colors()
                        if (match(frame)) return frame
                        SystemClock.sleep(25)
                    } while (SystemClock.uptimeMillis() < deadline)
                    return colors()
                }
                tap(heart)
                val (selectedOutline, fill) = awaitColors { (white, red) -> white == 0 && red > outline }
                assertTrue("收藏后应绘制更大的红色实心：$selectedOutline/$fill，原空心=$outline",
                    LibraryManager.isSongSaved(context, fixture.id) && fill > outline && selectedOutline == 0)
                tap(heart)
                val (restoredOutline, afterRed) = awaitColors { (white, red) -> white == outline && red == 0 }
                assertTrue("取消后应恢复原空心：$restoredOutline/$afterRed",
                    !LibraryManager.isSongSaved(context, fixture.id) && restoredOutline == outline && afterRed == 0)
            }
        } finally {
            if (LibraryManager.isSongSaved(context, fixture.id)) LibraryManager.removeSong(context, fixture.id)
        }
    }

    private data class SharedFrame(
        val cover: Rect, val title: Rect, val artist: Rect, val play: Rect, val next: Rect, val track: Rect, val screenHeight: Int,
    )

    private fun AccessibilityNodeInfo.hasTextLine(value: String): Boolean =
        text?.toString()?.split('\n', ',')?.any { it.trim() == value } == true

    private fun AccessibilityNodeInfo.hasClickAction(label: String): Boolean =
        actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK && it.label?.toString() == label }

    private fun closeBounds(first: Rect, second: Rect, tolerancePx: Int): Boolean =
        listOf(first.left - second.left, first.top - second.top, first.right - second.right, first.bottom - second.bottom)
            .all { kotlin.math.abs(it) <= tolerancePx }

    private fun sharedFrame(song: SongItem): SharedFrame {
        val cover = await("实际封面", stableForMs = 110) { it.contentDescription?.toString() == song.name }
        val title = await("过渡帧歌名") { it.hasTextLine(song.name) }
        val artist = await("过渡帧歌手") { it.hasTextLine(song.artists!!.first().name) }
        val play = await("过渡帧播放键") { it.contentDescription?.toString() == zhCN.playButton }
        val next = await("过渡帧下一首") { it.contentDescription?.toString() == zhCN.nextButton }
        val screenshot = checkNotNull(automation.takeScreenshot())
        try {
            assertTrue("过渡帧真实封面未绘制：$cover", isCoverRed(screenshot.getPixel(cover.centerX(), cover.centerY())))
            // Semantics limits the search to each control; use its glyph pixels for geometry.
            val titleArea = if (title == artist) Rect(title).apply { bottom = centerY() } else title
            val artistArea = if (title == artist) Rect(artist).apply { top = centerY() } else artist
            val titleInk = playerInk(screenshot, "歌名", titleArea)
            val artistInk = playerInk(screenshot, "歌手", artistArea, 112)
            val playInk = playerInk(screenshot, "播放", play)
            val nextInk = playerInk(screenshot, "下一首", next)
            // 夹具选择沧蓝主题及固定 72% 播放值，最长的蓝色横段只来自真正绘制的已播轨道。
            val track = Rect()
            val pixels = IntArray(screenshot.width)
            for (y in screenshot.height / 3 until screenshot.height) {
                screenshot.getPixels(pixels, 0, pixels.size, 0, y, pixels.size, 1)
                var start = 0
                for (x in 0..pixels.size) {
                    val pixel = if (x < pixels.size) pixels[x] else 0
                    if (AndroidColor.blue(pixel) - AndroidColor.red(pixel) > 50 && AndroidColor.green(pixel) > 100) continue
                    if (x - start > track.width()) track.set(start, y, x, y + 1)
                    start = x + 1
                }
            }
            assertTrue("过渡帧没有绘制可辨认的已播轨道：$track", track.width() > screenshot.width / 3)
            return SharedFrame(cover, titleInk, artistInk, playInk, nextInk, track, screenshot.height)
        } finally {
            screenshot.recycle()
        }
    }

    private fun playerInk(screenshot: Bitmap, label: String, bounds: Rect, minimum: Int = 136): Rect =
        checkNotNull(playerInkOrNull(screenshot, bounds, minimum)) { "$label 仍有语义，但没有实际绘制：$bounds" }

    private fun playerInkOrNull(screenshot: Bitmap, bounds: Rect, minimum: Int): Rect? {
        val ink = Rect()
        var count = 0
        for (y in bounds.top.coerceAtLeast(0) until bounds.bottom.coerceAtMost(screenshot.height)) {
            for (x in bounds.left.coerceAtLeast(0) until bounds.right.coerceAtMost(screenshot.width)) {
                val pixel = screenshot.getPixel(x, y)
                val r = AndroidColor.red(pixel)
                val g = AndroidColor.green(pixel)
                val b = AndroidColor.blue(pixel)
                if (minOf(r, g, b) >= minimum && maxOf(r, g, b) - minOf(r, g, b) <= 12) {
                    ink.union(x, y, x + 1, y + 1)
                    count++
                }
            }
        }
        return ink.takeIf { count > 20 }
    }

    @Test fun listArtworkHasOnlyOneVisibleCopyInFlight() = coverFlight(fromList = true) { screenshot, cover ->
        val oldCenter = screenshot.getPixel(cover.centerX(), cover.centerY())
        assertTrue("原列表位置仍在绘制红色封面：${oldCenter.toUInt().toString(16)}", !isCoverRed(oldCenter))
        val movingPixels = (0 until screenshot.width step 5).sumOf { x ->
            (screenshot.height / 5 until cover.top step 5).count { y -> isCoverRed(screenshot.getPixel(x, y)) }
        }
        assertTrue("原封面隐藏后，飞行封面仍应可见：$movingPixels", movingPixels > 200)
    }

    @Test fun selectedArtworkSurvivesLandingWhenFullImageIsUnavailable() = coverFlight(fromList = true, land = true) { screenshot, _ ->
        val pixel = screenshot.getPixel(screenshot.width / 2, screenshot.height / 4)
        assertTrue("大图未加载时应保留飞入的预览：${pixel.toUInt().toString(16)}", isCoverRed(pixel))
    }

    @Test fun artworkReturnsToSameCardAndRestoresOnDismiss() = coverFlight(fromList = true, returnToList = true) { screenshot, cover ->
        assertTrue("退场结束应归还封面绘制权", isCoverRed(screenshot.getPixel(cover.centerX(), cover.centerY())))
    }

    @Test fun interruptedArtworkFlightUsesTheMovedCardForItsFinalFrame() =
        coverFlight(fromList = true, returnToList = true, moveBeforeReturn = true) { screenshot, cover ->
            val visibleRed = (0 until screenshot.height step 4).firstOrNull { y ->
                (0 until screenshot.width step 4).any { x -> isCoverRed(screenshot.getPixel(x, y)) }
            }
            assertTrue("收起末帧应落在移动后的封面 $cover，首个红色像素行=$visibleRed", isCoverRed(screenshot.getPixel(cover.centerX(), cover.centerY())))
        }

    @Test fun attachedCardUnderAnotherPageIsNotAReturnTarget() =
        coverFlight(fromList = true, invalidateBeforeReturn = true) { _, _ -> }

    @Test fun switchingAwayAndBackDoesNotReuseAnOldReturnTarget() =
        coverFlight(fromList = true, switchBeforeReturn = true) { _, _ -> }

    @Test fun playerWithoutArtworkOriginFadesBackdropWithoutMovingAnEdge() = coverFlight(fromList = false) { screenshot, _ ->
        val x = screenshot.width - 8
        val top = screenshot.getPixel(x, screenshot.height / 6)
        val bottom = screenshot.getPixel(x, screenshot.height * 2 / 3)
        assertTrue("没有来源时顶部也应一起淡入：${AndroidColor.green(top)} / ${AndroidColor.green(bottom)}",
            kotlin.math.abs(AndroidColor.green(top) - AndroidColor.green(bottom)) <= 3 && AndroidColor.green(top) < 200)
    }

    private fun isCoverRed(pixel: Int) = AndroidColor.red(pixel) > 150 &&
        AndroidColor.red(pixel) - AndroidColor.green(pixel) > 120

    private fun coverFlight(
        fromList: Boolean,
        land: Boolean = false,
        returnToList: Boolean = false,
        moveBeforeReturn: Boolean = false,
        invalidateBeforeReturn: Boolean = false,
        switchBeforeReturn: Boolean = false,
        verify: (Bitmap, Rect) -> Unit,
    ) {
        val progress = Animatable(0f)
        val shown = mutableStateOf<SongItem?>(null)
        val sourceVisible = mutableStateOf(true)
        val sourcePosition = mutableStateOf(0.64f)
        val transition = PlayerCoverTransitionController()
        val pausedProgress = if (fromList) 0.62f else 0.35f
        val context = instrumentation.targetContext
        val url = "file:///ncrust-player-transition-fixture.png"
        val track = song.copy(artists = listOf(ArtistItem(name = "来源歌手")), album = AlbumItem(id = 1, name = "夹具", picUrl = url))
        val cache = checkNotNull(context.imageLoader.memoryCache)
        val key = MemoryCache.Key(url)
        val cover = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.RED) }
        cache[key] = MemoryCache.Value(cover.asImage())
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.enableEdgeToEdge()
                    activity.setContent {
                        NcrustTheme(themeIndex = 0, isDark = true) {
                            CompositionLocalProvider(LocalStrings provides zhCN, LocalPlayerCoverTransition provides transition) {
                                BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
                                    val heightPx = constraints.maxHeight.toFloat()
                                    if (fromList) SongArtworkVisibility(isVisible = { sourceVisible.value }) {
                                        // 将来源放在半程飞行封面之外，避免把移动图误判为原图。
                                        SongCard(track, modifier = Modifier.offset(y = maxHeight * sourcePosition.value).width(220.dp), onClick = {
                                            transition.begin(track.id, 0f) { progress.value }
                                            shown.value = track
                                            activity.lifecycleScope.launch { progress.snapTo(pausedProgress) }
                                        })
                                    }
                                    Box(Modifier.fillMaxSize()) {
                                        PlayerCardOverlay(shown.value, false, progress, heightPx * .75f, heightPx,
                                            onPlayPause = {}, onDismiss = {})
                                    }
                                }
                            }
                        }
                    }
                }
                val bounds = if (fromList) {
                    val source = await("来源封面", stableForMs = 200) { it.contentDescription?.toString() == zhCN.coverDesc }
                    tap(source)
                    source
                } else {
                    scenario.onActivity { activity ->
                        shown.value = song
                        activity.lifecycleScope.launch { progress.snapTo(pausedProgress) }
                    }
                    Rect()
                }
                awaitProgress(progress, pausedProgress)
                if (fromList) scenario.onActivity { activity ->
                    assertTrue("可见且未裁切的来源应被播放器采用", transition.flight?.source?.preview != null)
                    if (land || (returnToList && !moveBeforeReturn)) {
                        if (land) cache.remove(key)
                        activity.lifecycleScope.launch {
                            progress.snapTo(1f)
                            transition.clear(keepReturn = true)
                        }
                    }
                }
                if (land || (returnToList && !moveBeforeReturn)) awaitProgress(progress, 1f)
                if (invalidateBeforeReturn || switchBeforeReturn) {
                    scenario.onActivity {
                        if (invalidateBeforeReturn) sourceVisible.value = false
                        if (switchBeforeReturn) {
                            transition.discardOtherSong(track.id + 1)
                            transition.discardOtherSong(track.id)
                        }
                        transition.beginReturn(track.id)
                        assertTrue("播放器应退回迷你栏，不能归位到已失效的来源", transition.flight == null)
                    }
                    return
                }
                if (moveBeforeReturn) {
                    scenario.onActivity { sourcePosition.value = 0.42f }
                    val moved = await("移动后的来源封面", stableForMs = 150) {
                        it.contentDescription?.toString() == zhCN.coverDesc &&
                            Rect().also(it::getBoundsInScreen).bottom < bounds.top
                    }
                    scenario.onActivity { activity ->
                        transition.beginReturn(track.id)
                        val destination = transition.flight?.source?.bounds
                        assertTrue("最新来源未被采用：$destination，相对屏幕=$moved", destination != null && kotlin.math.abs(destination.center.y - moved.centerY()) < 8f)
                        activity.lifecycleScope.launch { progress.snapTo(0.01f) }
                    }
                    awaitProgress(progress, 0.01f)
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(150)
                    val screenshot = checkNotNull(automation.takeScreenshot())
                    try { verify(screenshot, moved) } finally { screenshot.recycle() }
                    return
                }
                if (returnToList) {
                    scenario.onActivity { activity ->
                        transition.beginReturn(track.id)
                        assertTrue("落位后应采集同一张卡片的封面和文案坐标", transition.flight?.source?.labelBounds != null)
                        activity.lifecycleScope.launch { progress.snapTo(pausedProgress) }
                    }
                    awaitProgress(progress, pausedProgress)
                    SystemClock.sleep(150)
                    val midway = checkNotNull(automation.takeScreenshot())
                    try {
                        assertTrue("退场中不能提前在原位置重新绘制", !isCoverRed(midway.getPixel(bounds.centerX(), bounds.centerY())))
                    } finally { midway.recycle() }
                    scenario.onActivity { activity -> activity.lifecycleScope.launch { progress.snapTo(0f) } }
                    awaitProgress(progress, 0f)
                    fun miniText(): Rect {
                        val title = await("迷你栏歌名", stableForMs = 100) {
                            it.hasTextLine(track.name) && Rect().also(it::getBoundsInScreen).top > bounds.bottom
                        }
                        val artist = await("迷你栏歌手") {
                            it.hasTextLine(track.artists!!.first().name) && Rect().also(it::getBoundsInScreen).top > bounds.bottom
                        }
                        val screenshot = checkNotNull(automation.takeScreenshot())
                        try {
                            val titleArea = if (title == artist) Rect(title).apply { bottom = centerY() } else title
                            val artistArea = if (title == artist) Rect(artist).apply { top = centerY() } else artist
                            return playerInk(screenshot, "迷你栏歌名", titleArea).apply {
                                union(playerInk(screenshot, "迷你栏歌手", artistArea, 112))
                            }
                        } finally { screenshot.recycle() }
                    }
                    val beforeClear = miniText()
                    scenario.onActivity { transition.clear() }
                    val afterClear = miniText()
                    assertTrue("列表封面交接不应移动迷你栏文字：$beforeClear → $afterClear",
                        closeBounds(beforeClear, afterClear, 2))
                }
                SystemClock.sleep(150)
                val screenshot = checkNotNull(automation.takeScreenshot())
                try { verify(screenshot, bounds) } finally { screenshot.recycle() }
            }
        } finally {
            cache.remove(key)
        }
    }

    private fun player(
        fixtureSong: SongItem = song,
        dragWindowFraction: Float = .65f,
        themeIndex: Int = 0,
        fixtureLyrics: Boolean = false,
        lyricLines: List<LrcLine> = listOf(LrcLine(0L, flightLyric)),
        fixtureQueue: List<SongItem> = queue,
        fixtureQueueIndex: Int = 24,
        playbackProgress: Float? = null,
        onPlayPause: () -> Unit = {},
        onPlayNext: () -> Unit = {},
        body: (Animatable<Float, *>, () -> Unit, () -> Int) -> Unit,
    ) {
        val shown = mutableStateOf(false)
        val mode = mutableStateOf(0)
        val clears = mutableStateOf(0)
        val progress = Animatable(0f)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge()
                activity.setContent {
                    NcrustTheme(themeIndex = themeIndex, isDark = true) {
                        val heightClass = heightClassFor(LocalConfiguration.current.screenHeightDp.toFloat())
                        CompositionLocalProvider(LocalStrings provides zhCN, LocalHeightClass provides heightClass) {
                            Scaffold {
                                val playerViewModel = viewModel<PlayerViewModel>()
                                val scope = rememberCoroutineScope()
                                BoxWithConstraints(Modifier.fillMaxSize()) {
                                    val density = LocalDensity.current
                                    val heightPx = constraints.maxHeight.toFloat()
                                    val statusPx = WindowInsets.statusBars.getTop(density)
                                    PlayerCardOverlay(
                                        song = fixtureSong.takeIf { shown.value },
                                        isPlaying = false,
                                        progress = progress,
                                        collapsedOffsetY = heightPx - statusPx - with(density) { 144.dp.toPx() },
                                        screenHeightPx = heightPx,
                                        totalDragDistancePx = heightPx * dragWindowFraction,
                                        playbackQueue = if (clears.value == 0) fixtureQueue else emptyList(),
                                        currentQueueIndex = fixtureQueueIndex,
                                        playMode = mode.value,
                                        onPlayPause = onPlayPause,
                                        onPlayNext = onPlayNext,
                                        onDismiss = { scope.launch { progress.snapTo(0f) } },
                                        onTogglePlayMode = { mode.value = (mode.value + 1) % 5 },
                                        onClearQueue = { clears.value++ },
                                    )
                                }
                                LaunchedEffect(playbackProgress, fixtureLyrics) {
                                    if (playbackProgress != null) playerViewModel.progress.value = playbackProgress
                                    if (fixtureLyrics) {
                                        playerViewModel.currentSongId.value = fixtureSong.id
                                        playerViewModel.lyrics.value = lyricLines
                                        playerViewModel.lyricsSongId.value = fixtureSong.id
                                        playerViewModel.lyricsLoading.value = false
                                        if (lyricLines.isEmpty()) playerViewModel.lyricsNoContentSongId.value = fixtureSong.id
                                    }
                                }
                            }
                        }
                    }
                }
            }
            await("初始无歌迷你栏") { it.text?.toString() == zhCN.noSongPlaying }
            instrumentation.waitForIdleSync()
            SystemClock.sleep(100)
            body(progress, {
                scenario.onActivity {
                    it.lifecycleScope.launch { progress.snapTo(1f) }
                    shown.value = true
                }
                awaitProgress(progress, 1f)
            }, { clears.value })
        }
    }

    private fun await(
        label: String,
        minWidthPx: Int = 0,
        stableForMs: Long = 0,
        boundsFrom: (AccessibilityNodeInfo) -> AccessibilityNodeInfo? = { it },
        match: (AccessibilityNodeInfo) -> Boolean,
    ): Rect {
        fun locate(node: AccessibilityNodeInfo): Rect? {
            if (node.isVisibleToUser && match(node)) {
                val bounds = boundsFrom(node)?.let { Rect().also(it::getBoundsInScreen) }
                if (bounds != null && !bounds.isEmpty && bounds.width() >= minWidthPx) return bounds
            }
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::locate) }
        }
        val deadline = SystemClock.uptimeMillis() + 5_000
        var last: Rect? = null
        var since = 0L
        do {
            val current = automation.rootInActiveWindow?.let(::locate)
            val now = SystemClock.uptimeMillis()
            if (current != last) {
                last = current
                since = now
            }
            if (current != null && now - since >= stableForMs) return current
            SystemClock.sleep(25)
        } while (SystemClock.uptimeMillis() < deadline)
        val root = automation.rootInActiveWindow
        fun labels(node: AccessibilityNodeInfo): Sequence<String> = sequence {
            (node.text ?: node.contentDescription)?.let { yield(it.toString()) }
            for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(labels(it)) }
        }
        val visibleLabels = root?.takeIf { it.packageName?.toString() == instrumentation.targetContext.packageName }
            ?.let { labels(it).take(24).joinToString() }.orEmpty()
        throw AssertionError("未找到可见控件：$label；窗口=${root?.packageName}；控件=$visibleLabels")
    }

    private fun awaitProgress(progress: Animatable<Float, *>, expected: Float) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            if (progress.value == expected) return
            SystemClock.sleep(25)
        } while (SystemClock.uptimeMillis() < deadline)
        assertTrue("播放器进度 ${progress.value}，预期 $expected", progress.value == expected)
    }

    private fun tap(bounds: Rect) = stroke(bounds, bounds, 0)

    private fun stroke(
        from: Rect,
        to: Rect,
        moves: Int,
        beforeRelease: () -> Unit = {},
        fractions: List<Float> = (1..moves).map { it.toFloat() / moves },
        cancel: Boolean = false,
        onMove: () -> Unit = {},
    ) {
        instrumentation.waitForIdleSync()
        val started = SystemClock.uptimeMillis()
        fun send(action: Int, fraction: Float) {
            val x = from.exactCenterX() + fraction * (to.exactCenterX() - from.exactCenterX())
            val y = from.exactCenterY() + fraction * (to.exactCenterY() - from.exactCenterY())
            val event = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, 0f)
        var fraction = 0f
        var completed = false
        try {
            if (fractions.isNotEmpty()) SystemClock.sleep(20)
            for (target in fractions) {
                SystemClock.sleep(16)
                fraction = target
                send(MotionEvent.ACTION_MOVE, fraction)
                onMove()
            }
            beforeRelease()
            send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, fraction)
            completed = true
        } finally {
            // 断言失败也要结束系统触点，避免影响之后的用例。
            if (!completed) send(MotionEvent.ACTION_CANCEL, fraction)
        }
    }
}
