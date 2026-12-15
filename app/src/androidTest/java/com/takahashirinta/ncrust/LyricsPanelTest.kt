package com.takahashirinta.ncrust

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.takahashirinta.ncrust.ui.components.LyricPanelEntry
import com.takahashirinta.ncrust.ui.components.LyricsPanel
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import org.junit.Assert.assertEquals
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
    private val forcedLocate = mutableIntStateOf(0)
    private val seeks = mutableListOf<Long>()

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

    private fun showPanel() {
        compose.setContent {
            NcrustTheme(themeIndex = 0, isDark = false) {
                Box(Modifier.width(254.dp).height(height.intValue.dp)) {
                    LyricsPanel(
                        lines = lyrics.value,
                        positionMs = position.longValue,
                        onSeek = { seeks += it },
                        emptyText = "No lyrics",
                        primaryFontSize = 22.sp,
                        primaryLineHeight = 28.sp,
                        translationFontSize = 16.sp,
                        translationLineHeight = 20.sp,
                        isVisible = visible.value,
                        forcedScrollTrigger = forcedLocate.intValue,
                        modifier = Modifier.testTag(PANEL),
                    )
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
