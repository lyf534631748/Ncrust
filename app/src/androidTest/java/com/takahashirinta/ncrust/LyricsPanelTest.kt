package com.takahashirinta.ncrust

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.lyric.LrcLine
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.components.LyricPanelEntry
import com.takahashirinta.ncrust.ui.components.LyricsPanel
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionProfile
import com.takahashirinta.ncrust.ui.player.LyricsView
import com.takahashirinta.ncrust.ui.player.PlayerCard
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class LyricsPanelTest {
    @get:Rule val compose = createComposeRule()

    private val uniformLines = (0..8).map { LyricPanelEntry(5_000L + 10_000L * it, "Line $it") }
    private val mixedLines = uniformLines.toMutableList().apply {
        this[4] = LyricPanelEntry(
            45_000L,
            "A longer lyric line\nthat wraps a second time",
            "A translated line\nwith another line below it",
        )
        this[8] = LyricPanelEntry(85_000L, "The closing line", "The ending translation\non two lines")
    }
    private val lyrics = mutableStateOf<List<LyricPanelEntry>>(uniformLines)
    private val position = mutableLongStateOf(5_000L)
    private val height = mutableIntStateOf(320)
    private val visible = mutableStateOf(true)
    private val enabled = mutableStateOf(true)
    private val forcedLocate = mutableIntStateOf(0)
    private val motionProfile = mutableStateOf(MotionProfile.Default)
    private val seeks = mutableListOf<Long>()
    private val playerModels = ViewModelStore()

    @After fun clearPlayerModels() = compose.runOnUiThread { playerModels.clear() }

    @Test fun measuredRowsCenterAtBeginningMiddleEndAndAfterResize() {
        lyrics.value = mixedLines
        position.longValue = 0L // The first timestamp is later than playback start.
        showPanel()
        assertCentered("Line 0")

        setPosition(45_000L)
        assertCentered("A longer lyric line\nthat wraps a second time")
        compose.onNodeWithText("A translated line\nwith another line below it", substring = true).assertExists()

        setPosition(86_000L)
        assertCentered("The closing line")
        compose.runOnIdle { height.intValue = 247 }
        assertCentered("The closing line")
        setPosition(5_000L)
        assertCentered("Line 0")
        assertSeeks()
    }

    @Test fun slowDragPreviewsNearestRowAndSeeksOnlyOnRelease() {
        position.longValue = 25_000L
        showPanel()
        val stride = rowCenter("Line 3") - rowCenter("Line 2")
        compose.onNodeWithTag(PANEL).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(stride * 1.35f).toPx()))
        }
        compose.onNodeWithText("0:35").assertExists()
        compose.onNodeWithText("Line 3").assertIsSelected()
        assertSeeks()

        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        assertSeeks(35_000L)
        setPosition(26_000L) // An in-flight tick from before the seek arrived late.
        assertCentered("Line 3")
        setPosition(35_000L)
        assertCentered("Line 3")
        assertSeeks(35_000L)
    }

    @Test fun changingMotionProfileDuringDragPreservesPreviewAndSeeksOnlyOnRelease() {
        position.longValue = 25_000L
        showPanel()
        dragTowardNextLine()
        compose.onNodeWithText("0:35").assertIsDisplayed()
        val before = rowCenter("Line 3")
        compose.runOnIdle { motionProfile.value = MotionProfile.FAST }
        assertEquals("Profile changes must not move a held lyric row", before, rowCenter("Line 3"))
        compose.onNodeWithText("0:35").assertIsDisplayed()
        assertSeeks()
        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        assertSeeks(35_000L)
        setPosition(35_000L)
        assertCentered("Line 3")
        assertSeeks(35_000L)
    }

    @Test fun fastReleaseCannotFlingAwayFromThePreviewOrSeekTwice() {
        position.longValue = 25_000L
        showPanel()
        val stride = rowCenter("Line 3") - rowCenter("Line 2")
        compose.onNodeWithTag(PANEL).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(stride * 0.72f).toPx()), delayMillis = 8)
            moveBy(Offset(0f, -(stride * 0.61f).toPx()), delayMillis = 8)
        }
        compose.onNodeWithText("0:35").assertExists()
        compose.onNodeWithTag(PANEL).performTouchInput {
            advanceEventTime(1)
            up()
        }
        assertSeeks(35_000L)
        setPosition(35_000L)
        compose.mainClock.advanceTimeBy(1_500)
        assertCentered("Line 3")
        assertSeeks(35_000L)
    }

    @Test fun draggingWithinCurrentRowAndCancellingAnotherDragNeverSeek() {
        position.longValue = 25_000L
        showPanel()
        val stride = rowCenter("Line 3") - rowCenter("Line 2")
        compose.onNodeWithTag(PANEL).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(stride * 0.43f).toPx()))
        }
        compose.onNodeWithText("0:25").assertExists()
        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        assertCentered("Line 2")
        assertSeeks()

        dragTowardNextLine()
        compose.onNodeWithText("0:35").assertExists()
        compose.onNodeWithTag(PANEL).performTouchInput { cancel() }
        assertCentered("Line 2")
        assertSeeks()
    }

    @Test fun playbackCrossingIntoThePreviewDuringDragDoesNotSeekOnRelease() {
        position.longValue = 25_000L
        showPanel()
        dragTowardNextLine()
        compose.onNodeWithText("0:35").assertExists()
        setPosition(35_000L)
        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        assertCentered("Line 3")
        assertSeeks()
    }

    @Test fun hideAndForcedLocateInvalidatePendingRelease() {
        position.longValue = 25_000L
        showPanel()
        dragTowardNextLine()
        compose.onNodeWithText("0:35").assertExists()
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        compose.onNodeWithText("0:35").assertDoesNotExist()
        assertSeeks()

        setPosition(35_000L)
        compose.runOnIdle { visible.value = true }
        assertCentered("Line 3")
        val stride = rowCenter("Line 4") - rowCenter("Line 3")
        compose.onNodeWithTag(PANEL).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(stride * 1.35f).toPx()))
        }
        compose.onNodeWithText("0:45").assertExists()
        compose.runOnIdle { forcedLocate.intValue++ }
        compose.onNodeWithTag(PANEL).performTouchInput { up() }
        assertCentered("Line 3")
        assertSeeks()
    }

    @Test fun tappingLyricsStillSeeksIncludingThePlayingLine() {
        position.longValue = 25_000L
        showPanel()
        compose.onNodeWithText("Line 2").performTouchInput { click() }
        compose.onNodeWithText("Line 3").performTouchInput { click() }
        assertSeeks(25_000L, 35_000L)
        assertCentered("Line 3")
    }

    @Test fun distantLyricsStayBlurredWhenTouchIsDisabled() {
        lyrics.value = uniformLines.map { it.copy(primary = "HHHHHH ${it.primary}") }
        position.longValue = 25_000L
        height.intValue = 400
        showPanel()
        assertCentered("Line 2")
        val focused = compose.onNodeWithText("Line 2", substring = true)
        val distant = compose.onNodeWithText("Line 4", substring = true)
        fun peakInk(node: SemanticsNodeInteraction): Float {
            val pixels = node.captureToImage().toPixelMap()
            var peak = 0f
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                peak = maxOf(peak, 1f - pixels[x, y].red)
            }
            return peak
        }
        val focusedInk = peakInk(focused)
        val distantInk = peakInk(distant)
        // A fully covered pixel without blur would retain 64% of the focused contrast.
        assertTrue("Blur should soften distant text: $distantInk vs $focusedInk", distantInk < focusedInk * 0.59f)
        compose.runOnIdle { enabled.value = false }
        assertCentered("Line 2")
        assertEquals(focusedInk, peakInk(focused), 0.01f)
        assertEquals(distantInk, peakInk(distant), 0.01f)
    }

    @Test fun identicalLyricGlyphsShrinkWithDistanceAndKeepTheirRowCenters() {
        lyrics.value = uniformLines.map { it.copy(primary = "HHHHHH") }
        position.longValue = 25_000L
        height.intValue = 400
        showPanel()
        fun glyphWidth(node: SemanticsNodeInteraction): Int {
            val pixels = node.captureToImage().toPixelMap()
            val columns = (0 until pixels.width).filter { x ->
                (0 until pixels.height).any { y -> pixels[x, y].luminance() < 0.75f }
            }
            assertTrue("No lyric glyphs in ${pixels.width} × ${pixels.height} capture", columns.isNotEmpty())
            return columns.last() - columns.first() + 1
        }
        val nodes = compose.onAllNodes(hasText("HHHHHH"))
        val byCenter = (0 until nodes.fetchSemanticsNodes().size).map { nodes[it] }.sortedBy {
            it.getUnclippedBoundsInRoot().top
        }
        val center = compose.onNodeWithTag(PANEL).getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }
        val focus = byCenter.indexOfFirst { it.getUnclippedBoundsInRoot().let { bounds ->
            abs(((bounds.top + bounds.bottom) / 2 - center).value) < 1f
        } }
        assertTrue("The current line and two following rows must be visible", focus >= 0 && byCenter.size > focus + 2)
        byCenter[focus].assertIsSelected()
        val widths = (0..2).map { glyphWidth(byCenter[focus + it]) }
        assertTrue("Glyph widths must decrease with distance: $widths", widths.zipWithNext().all { (a, b) -> a > b })
        assertSeeks()
    }

    @Test fun playerCardRoutesTouchesToLyricsWithQueueHidden() {
        lateinit var viewModel: PlayerViewModel
        val progress = Animatable(1f)
        val track = SongItem(100L, "Lyrics fixture", null, null, 90_000L)
        compose.runOnUiThread {
            val factory = ViewModelProvider.AndroidViewModelFactory(ApplicationProvider.getApplicationContext())
            viewModel = ViewModelProvider.create(playerModels, factory)[PlayerViewModel::class]
            viewModel.lyrics.value = uniformLines.map { LrcLine(it.timeMs, it.primary) }
            viewModel.lyricsSongId.value = track.id
            viewModel.currentPosition.value = 25_000L
        }
        compose.setContent {
            NcrustTheme(themeIndex = 0, isDark = false) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    PlayerCard(
                        song = track,
                        isPlaying = false,
                        screenHeightPx = constraints.maxHeight.toFloat(),
                        progress = progress,
                        collapsedOffsetY = 0f,
                        viewportOffset = { Offset.Zero },
                        totalDragDistancePx = constraints.maxHeight * 0.65f,
                        playbackQueue = listOf(track),
                        currentQueueIndex = 0,
                        onPlayPause = {},
                        onDismiss = {},
                        playerViewModel = viewModel,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription(zhCN.lyricsButton).performTouchInput { click() }
        val viewport = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Line 2")))
        viewport.assertIsDisplayed()
        val bounds = viewport.getUnclippedBoundsInRoot()
        val midY = (bounds.top + bounds.bottom) / 2f
        val currentY = rowCenter("Line 2")
        val targetY = rowCenter("Line 3")
        val stride = targetY - currentY
        assertEquals("Playing line before touch", midY.value, currentY.value, 1f)
        compose.onNodeWithText("Line 2").assertIsSelected()
        viewport.performTouchInput {
            // A viewport-local coordinate is converted to a real screen touch; it does not bypass sibling hit testing.
            down(center)
            repeat(4) { moveBy(Offset(0f, -(stride * 1.35f / 4).toPx())) }
        }
        try {
            val draggedY = rowCenter("Line 3")
            val oldRowY = rowCenter("Line 2")
            val nextRowY = rowCenter("Line 4")
            assertTrue(
                "Lyric drag must move Line 3 from $targetY toward center $midY; actual=$draggedY, viewport=$bounds",
                targetY - draggedY > stride / 2f,
            )
            assertTrue(
                "Line 3 must be nearest $midY after drag; line centers=$oldRowY/$draggedY/$nextRowY",
                abs((draggedY - midY).value) < minOf(abs((oldRowY - midY).value), abs((nextRowY - midY).value)),
            )
            compose.onNodeWithText("0:35").assertIsDisplayed()
            compose.onNodeWithText("Line 3").assertIsSelected()
            assertEquals(1f, progress.value)
        } finally {
            viewport.performTouchInput { up() }
        }
        assertEquals(1f, progress.value)
    }

    @Test fun stalePlayerSampleAfterLyricSeekDoesNotRecenterOldLine() {
        val samples = MutableStateFlow(25_000L)
        showLyricsView(samples)
        assertCentered("Line 2")
        compose.onNodeWithText("Line 3").performTouchInput { click() }
        assertSeeks(35_000L)
        compose.runOnIdle { samples.value = 25_100L }
        assertCentered("Line 3")
        compose.runOnIdle { samples.value = 35_000L }
        assertCentered("Line 3")
        compose.runOnIdle { samples.value = 45_000L }
        assertCentered("Line 4")
        assertSeeks(35_000L)
    }

    @Test fun hiddenLyricsStopCollectingAndReopenAtTheLatestPosition() {
        val samples = MutableStateFlow(25_000L)
        showLyricsView(samples)
        assertCentered("Line 2")
        compose.runOnIdle { visible.value = false }
        compose.waitUntil { samples.subscriptionCount.value == 0 }
        compose.onNodeWithText("Line 2").assertDoesNotExist()
        compose.runOnIdle { samples.value = 55_000L; visible.value = true }
        assertCentered("Line 5")
        assertSeeks()
    }

    private fun showLyricsView(samples: MutableStateFlow<Long>) {
        val source = uniformLines.map { LrcLine(it.timeMs, it.primary) }
        compose.setContent {
            NcrustTheme(themeIndex = 0, isDark = false) {
                Box(Modifier.width(254.dp).height(320.dp).testTag(PANEL)) {
                    LyricsView(
                        lyrics = source,
                        positionFlow = samples,
                        isPlaying = false,
                        isVisible = visible.value,
                        onSeekToMs = { seeks += it },
                    )
                }
            }
        }
    }

    private fun showPanel() {
        compose.setContent {
            NcrustTheme(themeIndex = 0, isDark = false) {
                CompositionLocalProvider(LocalMotion provides motionProfile.value) {
                    Box(Modifier.width(254.dp).height(height.intValue.dp).background(Color.White)) {
                        LyricsPanel(
                            lines = lyrics.value,
                            positionMs = position.longValue,
                            onSeek = { seeks += it },
                            emptyText = "No lyrics",
                            primaryFontSize = 22.sp,
                            primaryLineHeight = 28.sp,
                            translationFontSize = 16.sp,
                            translationLineHeight = 20.sp,
                            enabled = enabled.value,
                            isVisible = visible.value,
                            forcedScrollTrigger = forcedLocate.intValue,
                            modifier = Modifier.testTag(PANEL),
                        )
                    }
                }
            }
        }
    }

    private fun setPosition(value: Long) = compose.runOnIdle { position.longValue = value }

    private fun assertCentered(text: String) {
        val panelBounds = compose.onNodeWithTag(PANEL).getUnclippedBoundsInRoot()
        val panelCenter = (panelBounds.top + panelBounds.bottom) / 2f
        assertEquals("Vertical center of $text", 0f, abs((panelCenter - rowCenter(text)).value), 1f)
        compose.onNodeWithText(text, substring = true).assertIsSelected()
    }

    private fun rowCenter(text: String) = compose.onNodeWithText(text, substring = true)
        .getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2f }

    private fun assertSeeks(vararg expected: Long) = compose.runOnIdle {
        assertEquals(expected.toList(), seeks)
    }

    private fun dragTowardNextLine() {
        val stride = rowCenter("Line 3") - rowCenter("Line 2")
        compose.onNodeWithTag(PANEL).performTouchInput {
            down(center)
            moveBy(Offset(0f, -(stride * 1.35f).toPx()))
        }
    }

    private companion object {
        const val PANEL = "lyrics-panel-under-test"
    }
}
