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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import coil.memory.MemoryCache
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumItem
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.player.LocalPlayerCoverTransition
import com.takahashirinta.ncrust.ui.player.PlayerCardOverlay
import com.takahashirinta.ncrust.ui.player.PlayerCoverTransitionController
import com.takahashirinta.ncrust.ui.player.SongArtworkVisibility
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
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
    private val queue = List(49) { index ->
        if (index == 24) song else SongItem(index + 100L, "队列曲目 ${index + 1}", null, null, 120_000)
    }

    @Test
    fun playerControlsQualityQueueDragAndClearReceiveRealTouches() = player { state, showSong, clearCount ->
        showSong()
        val density = instrumentation.targetContext.resources.displayMetrics.density
        fun isCurrentQueueRow(node: AccessibilityNodeInfo) =
            node.text?.toString() == song.name &&
                generateSequence(node.parent) { it.parent }.any { it.isScrollable }
        fun queueButtonBounds(icon: AccessibilityNodeInfo): AccessibilityNodeInfo? =
            generateSequence(icon) { it.parent }.firstOrNull { it.isVisibleToUser && it.isClickable && it.isEnabled }
        fun queueButtonMatches(node: AccessibilityNodeInfo) = node.contentDescription?.toString() == zhCN.queueButton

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
            node.text?.toString() == song.name && (node.isClickable || node.parent?.isClickable == true)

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
        await("播放队列标题") { it.text?.toString() == zhCN.queueTitle }
        val viewport = await("播放队列正文视口", stableForMs = 200) { it.isScrollable }
        val before = await("自动定位到第 25 首", stableForMs = 200, match = ::isCurrentQueueRow)
        assertTrue("当前曲未定位到队列视口中部：视口=$viewport，当前曲=$before",
            kotlin.math.abs(before.centerY() - viewport.centerY()) <= (24 * density).toInt())
        val distance = minOf((64 * density).toInt(), (viewport.bottom - before.centerY()) * 2 / 3)
        assertTrue("队列正文没有足够的下拉空间：视口=$viewport，当前曲=$before", distance >= (24 * density).toInt())
        var minDuringDrag = 1f
        fun sampleProgress() = instrumentation.runOnMainSync { minDuringDrag = minOf(minDuringDrag, state.value) }
        val dragEnd = Rect(before).apply { offset(0, distance) }
        val beforeScroll = automation.takeScreenshot()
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
            val afterScroll = automation.takeScreenshot()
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
        val track = song.copy(album = AlbumItem(id = 1, name = "夹具", picUrl = url))
        val cache = checkNotNull(context.imageLoader.memoryCache)
        val key = MemoryCache.Key(url)
        val cover = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.RED) }
        cache[key] = MemoryCache.Value(cover)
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
                    scenario.onActivity { activity ->
                        activity.lifecycleScope.launch {
                            progress.snapTo(0f)
                            transition.clear()
                        }
                    }
                    awaitProgress(progress, 0f)
                }
                SystemClock.sleep(150)
                val screenshot = checkNotNull(automation.takeScreenshot())
                try { verify(screenshot, bounds) } finally { screenshot.recycle() }
            }
        } finally {
            cache.remove(key)
        }
    }

    private fun player(body: (Animatable<Float, *>, () -> Unit, () -> Int) -> Unit) {
        val shown = mutableStateOf(false)
        val mode = mutableStateOf(0)
        val clears = mutableStateOf(0)
        val progress = Animatable(0f)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge()
                activity.setContent {
                    NcrustTheme(themeIndex = 0, isDark = true) {
                        CompositionLocalProvider(LocalStrings provides zhCN) {
                            Scaffold {
                                val scope = rememberCoroutineScope()
                                val fixture = remember { queue }
                                BoxWithConstraints(Modifier.fillMaxSize()) {
                                    val density = LocalDensity.current
                                    val heightPx = constraints.maxHeight.toFloat()
                                    val statusPx = WindowInsets.statusBars.getTop(density)
                                    PlayerCardOverlay(
                                        song = song.takeIf { shown.value },
                                        isPlaying = false,
                                        progress = progress,
                                        collapsedOffsetY = heightPx - statusPx - with(density) { 144.dp.toPx() },
                                        screenHeightPx = heightPx,
                                        totalDragDistancePx = heightPx * 0.65f,
                                        playbackQueue = if (clears.value == 0) fixture else emptyList(),
                                        currentQueueIndex = 24,
                                        playMode = mode.value,
                                        onPlayPause = {},
                                        onDismiss = { scope.launch { progress.snapTo(0f) } },
                                        onTogglePlayMode = { mode.value = (mode.value + 1) % 5 },
                                        onClearQueue = { clears.value++ },
                                    )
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
        val visibleLabels = root?.takeIf { it.packageName?.toString() == "com.takahashirinta.ncrust" }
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
            if (moves > 0) SystemClock.sleep(20)
            for (index in 1..moves) {
                SystemClock.sleep(16)
                fraction = index.toFloat() / moves
                send(MotionEvent.ACTION_MOVE, fraction)
                onMove()
            }
            beforeRelease()
            send(MotionEvent.ACTION_UP, 1f)
            completed = true
        } finally {
            // 断言失败也要结束系统触点，避免影响之后的用例。
            if (!completed) send(MotionEvent.ACTION_CANCEL, fraction)
        }
    }
}
