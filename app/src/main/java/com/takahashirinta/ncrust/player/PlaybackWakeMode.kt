package com.takahashirinta.ncrust.player

import androidx.media3.common.Player

/** Media3 starts in LOCAL mode; this only overrides it while a READY item cannot render. */
internal class PlaybackWakeMode(private val setLocalWakeModeEnabled: (Boolean) -> Unit) {
    private var localEnabled = true

    fun update(@Player.State state: Int, @Player.PlaybackSuppressionReason suppression: Int) {
        // Media3 1.4.1 uses playWhenReady, not suppression, for its lock. Let it retain its
        // own pause/offload behavior and keep loading protected in BUFFERING, including seeks.
        val enabled = state != Player.STATE_READY || suppression == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        if (enabled == localEnabled) return
        setLocalWakeModeEnabled(enabled)
        localEnabled = enabled
    }
}
