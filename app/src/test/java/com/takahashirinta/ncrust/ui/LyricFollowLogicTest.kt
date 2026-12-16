package com.takahashirinta.ncrust.ui

import com.takahashirinta.ncrust.ui.components.lyricBlurStep
import com.takahashirinta.ncrust.ui.player.LyricPositionSeek
import com.takahashirinta.ncrust.ui.player.nextLineBoundaryAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricFollowLogicTest {
    @Test fun seekHoldsOldSamplesInBothDirectionsUntilFeedbackOrDeadline() {
        val seek = LyricPositionSeek(targetMs = 25_000L, startedAtMs = 2_000L)
        assertEquals(900L, seek.waitForSampleMs(14_999L, 2_100L))
        assertEquals(900L, seek.waitForSampleMs(35_000L, 2_100L))
        assertEquals(900L, seek.waitForSampleMs(25_101L, 2_100L))
        assertEquals(0L, seek.waitForSampleMs(25_000L, 2_100L))
        assertEquals(0L, seek.waitForSampleMs(25_100L, 2_100L))
        assertEquals(1L, seek.waitForSampleMs(14_999L, 2_999L))
        assertEquals(0L, seek.waitForSampleMs(14_999L, 3_000L))
    }

    @Test fun wakesOnlyAtTheNextDistinctTimestampAndNotAfterTheLastLine() {
        val timestamps = longArrayOf(1_000L, 2_000L, 2_000L, 10_000L)
        assertEquals(1_000L, nextLineBoundaryAfter(timestamps, 0L))
        assertEquals(2_000L, nextLineBoundaryAfter(timestamps, 1_000L))
        assertEquals(10_000L, nextLineBoundaryAfter(timestamps, 2_000L))
        assertNull(nextLineBoundaryAfter(timestamps, 10_000L))
        assertNull(nextLineBoundaryAfter(longArrayOf(), 0L))
    }

    @Test fun blurIsClearAtFocusAndIncreasesSymmetricallyWithCappedDistance() {
        assertEquals(listOf(3, 3, 2, 1, 0, 1, 2, 3, 3), (0..8).map { lyricBlurStep(it, 4) })
    }
}
