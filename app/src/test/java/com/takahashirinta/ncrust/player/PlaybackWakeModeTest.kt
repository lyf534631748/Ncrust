package com.takahashirinta.ncrust.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackWakeModeTest {
    private val changes = mutableListOf<Boolean>()
    private val wakeMode = PlaybackWakeMode { changes.add(it) }
    private val focusLoss = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
    private val noSuppression = Player.PLAYBACK_SUPPRESSION_REASON_NONE

    @Test fun `ready loses the local lock only while output is suppressed`() {
        wakeMode.update(Player.STATE_READY, noSuppression)
        wakeMode.update(Player.STATE_READY, focusLoss)
        wakeMode.update(Player.STATE_READY, focusLoss) // no redundant lock operation
        assertEquals(listOf(false), changes)

        wakeMode.update(Player.STATE_READY, noSuppression)
        assertEquals(listOf(false, true), changes)
    }

    @Test fun `buffering under suppression keeps Media3 loading protection until ready`() {
        wakeMode.update(Player.STATE_BUFFERING, focusLoss)
        assertEquals(emptyList<Boolean>(), changes)

        wakeMode.update(Player.STATE_READY, focusLoss)
        wakeMode.update(Player.STATE_BUFFERING, focusLoss) // e.g. seek beyond the buffered range
        wakeMode.update(Player.STATE_READY, focusLoss)
        assertEquals(listOf(false, true, false), changes)
    }

    @Test fun `ordinary ready buffering and stopped transitions leave wake handling to Media3`() {
        listOf(Player.STATE_IDLE, Player.STATE_BUFFERING, Player.STATE_READY, Player.STATE_ENDED).forEach {
            wakeMode.update(it, noSuppression)
        }
        assertEquals(emptyList<Boolean>(), changes)
    }

    @Test fun `ending or stopping while suppressed restores default mode for the next item`() {
        for (state in listOf(Player.STATE_ENDED, Player.STATE_IDLE)) {
            wakeMode.update(Player.STATE_READY, focusLoss)
            wakeMode.update(state, focusLoss)
        }
        assertEquals(listOf(false, true, false, true), changes)
    }
}
