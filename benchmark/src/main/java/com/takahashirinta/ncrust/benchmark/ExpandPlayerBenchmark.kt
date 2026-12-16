package com.takahashirinta.ncrust.benchmark

import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "com.takahashirinta.ncrust"
private const val COMPILATION_ARG = "androidx.benchmark.compilation.enabled"
private const val SONG_TITLE_ARG = "ncrust.benchmark.songTitle"
private const val LOCALE_ARG = "ncrust.benchmark.locale"
private const val SPLASH_TEXT = "A Re-defined Music Player"
private const val SETUP_TIMEOUT_MS = 10_000L
private const val TRANSITION_TIMEOUT_MS = 3_000L
private const val SETUP_STABLE_MS = 200L
private const val POLL_INTERVAL_MS = 50L

/**
 * 分别测量点击迷你栏展开和点击收起按钮的帧耗时，不测拖拽。
 * 使用已安装的被测应用：预先选中同一首歌并暂停、关闭弹窗，保留原有应用数据和签名。
 * Instrumentation 传入 `-e androidx.benchmark.compilation.enabled false`、
 * `-e ncrust.benchmark.songTitle "实际完整曲名"`，以及与应用语言一致的
 * `-e ncrust.benchmark.locale zh-CN`（默认）或 `en-US`。
 */
@RunWith(AndroidJUnit4::class)
class ExpandPlayerBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun expandPlayer() = measureClick(PlayerState.COLLAPSED, PlayerState.EXPANDED)

    @Test
    fun collapsePlayer() = measureClick(PlayerState.EXPANDED, PlayerState.COLLAPSED)

    @OptIn(ExperimentalMacrobenchmarkApi::class)
    private fun measureClick(from: PlayerState, to: PlayerState) {
        val args = InstrumentationRegistry.getArguments()
        check(args.getString(COMPILATION_ARG) == "false") {
            "请传入 -e $COMPILATION_ARG false，保留已安装应用的编译状态。"
        }
        val songTitle = checkNotNull(args.getString(SONG_TITLE_ARG)?.takeIf { it.isNotBlank() }) {
            "请传入 -e $SONG_TITLE_ARG \"实际完整曲名\"，并在被测应用中暂停该曲目。"
        }
        val locale = args.getString(LOCALE_ARG) ?: "zh-CN"
        val labels = when (locale) {
            "zh-CN" -> PlayerLabels("播放", "暂停", "下一首", "收起")
            "en-US" -> PlayerLabels("Play", "Pause", "Next", "Collapse")
            else -> error("$LOCALE_ARG 只支持 zh-CN 和 en-US，实际为 $locale。")
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        lateinit var tapBounds: Rect

        benchmarkRule.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Ignore(),
            startupMode = StartupMode.HOT,
            iterations = 6,
            setupBlock = {
                // HOT 的首轮预热也走这套准备；启动、重置和坐标稳定检查都在采样前。
                startActivityAndWait()
                val current = automation.awaitPlayer(songTitle, labels, stableForMs = SETUP_STABLE_MS)
                tapBounds = if (current.state == from) {
                    current.tapBounds
                } else {
                    automation.tap(current.tapBounds)
                    automation.awaitPlayer(songTitle, labels, from, SETUP_STABLE_MS).tapBounds
                }
            },
            measureBlock = {
                automation.tap(tapBounds)
                // 两版都在进度阈值附近切换控件语义。无障碍确认的是状态切换，
                // 不是精确的动画末帧；这里不补固定等待，末段 GPU 帧可能不在窗口内。
                automation.awaitPlayer(songTitle, labels, to)
            },
        )
    }
}

private enum class PlayerState { COLLAPSED, EXPANDED }

private data class PlayerLabels(val play: String, val pause: String, val next: String, val collapse: String)

private data class PlayerTarget(val state: PlayerState, val tapBounds: Rect, val controlBounds: Rect)

private class ClickableNode(val parent: ClickableNode?) {
    var titleBounds: Rect? = null
    var hasPlayPause = false
    var hasNext = false
    var isCollapse = false
}

private class PlayerSnapshot {
    var activePackage: String? = null
    var splashVisible = false
    var hasSongArtwork = false
    val miniBars = mutableListOf<PlayerTarget>()
    val collapseButtons = mutableListOf<PlayerTarget>()

    fun target(): PlayerTarget? = when {
        splashVisible -> null
        collapseButtons.isEmpty() -> miniBars.singleOrNull()
        miniBars.isEmpty() && hasSongArtwork -> collapseButtons.singleOrNull()
        else -> null
    }

    override fun toString() = "前台=$activePackage, 启动页=$splashVisible, " +
        "迷你栏=${miniBars.size}, 收起按钮=${collapseButtons.size}, 匹配曲名的封面=$hasSongArtwork"
}

private fun UiAutomation.playerSnapshot(songTitle: String, labels: PlayerLabels): PlayerSnapshot {
    val snapshot = PlayerSnapshot()
    // 直接读取前台树，不等待全局 idle。API 34+ 清掉旧坐标；API 33 由系统事件更新缓存。
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) clearCache()
    val root = rootInActiveWindow ?: return snapshot
    snapshot.activePackage = root.packageName?.toString()
    if (snapshot.activePackage != PACKAGE) return snapshot

    fun visit(node: AccessibilityNodeInfo, enclosingClick: ClickableNode?) {
        if (!node.isVisibleToUser) return
        val bounds = Rect().also(node::getBoundsInScreen)
        if (bounds.isEmpty) return
        val ownClick = if (node.isClickable && node.isEnabled) ClickableNode(enclosingClick) else null
        val click = ownClick ?: enclosingClick
        val text = node.text?.toString()
        if (text == SPLASH_TEXT) snapshot.splashVisible = true
        if (text == songTitle) click?.titleBounds = bounds
        val description = node.contentDescription?.toString()
        if (description == songTitle && !node.isClickable) snapshot.hasSongArtwork = true
        // 两个传输按钮各自可点；只有它们和准确曲名归属同一个可点击容器，才算迷你栏。
        when (description) {
            labels.play, labels.pause -> click?.parent?.hasPlayPause = true
            labels.next -> click?.parent?.hasNext = true
            labels.collapse -> click?.isCollapse = true
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, click) }

        if (ownClick == null) return
        if (ownClick.isCollapse) {
            snapshot.collapseButtons += PlayerTarget(PlayerState.EXPANDED, bounds, bounds)
        }
        if (ownClick.hasPlayPause && ownClick.hasNext) {
            // 点曲名所在区域，避免命中同一行里的播放或下一首按钮。
            val title = ownClick.titleBounds?.let(::Rect)
            if (title != null && title.intersect(bounds)) {
                snapshot.miniBars += PlayerTarget(PlayerState.COLLAPSED, title, bounds)
            }
        }
    }

    visit(root, null)
    return snapshot
}

private fun UiAutomation.awaitPlayer(
    songTitle: String,
    labels: PlayerLabels,
    expected: PlayerState? = null,
    stableForMs: Long = 0L,
): PlayerTarget {
    val timeout = if (stableForMs > 0) SETUP_TIMEOUT_MS else TRANSITION_TIMEOUT_MS
    val deadline = SystemClock.uptimeMillis() + timeout
    var previous: PlayerTarget? = null
    var stableSince = 0L
    while (true) {
        val snapshot = playerSnapshot(songTitle, labels)
        val target = snapshot.target()?.takeIf { expected == null || it.state == expected }
        val now = SystemClock.uptimeMillis()
        if (target != previous) stableSince = now
        if (target != null && now <= deadline && now - stableSince >= stableForMs) return target
        check(now < deadline) {
            "${timeout}ms 内未确认 ${expected ?: "唯一播放器状态"}；曲名=「$songTitle」，$snapshot。"
        }
        previous = target
        // 仅在条件未满足时轮询，不在成功后增加固定等待。
        SystemClock.sleep(minOf(POLL_INTERVAL_MS, deadline - now))
    }
}

private fun UiAutomation.tap(bounds: Rect) {
    val downTime = SystemClock.uptimeMillis()
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val event = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0,
        )
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            check(injectInputEvent(event, true)) { "播放器点击注入失败：action=$action, bounds=$bounds" }
        } finally {
            event.recycle()
        }
    }
}
