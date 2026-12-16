package com.takahashirinta.ncrust.ui.motion

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit

internal const val MOTION_PROFILE_KEY = "motion_profile"

@Stable
internal class MotionPreferences(private val prefs: SharedPreferences) {
    private fun loadProfile(): MotionProfile = MotionProfile.fromId(
        try {
            prefs.getString(MOTION_PROFILE_KEY, null)
        } catch (_: ClassCastException) {
            null
        },
    )

    var profile by mutableStateOf(loadProfile())
        private set

    fun select(profile: MotionProfile) {
        if (this.profile == profile) return
        prefs.edit { putString(MOTION_PROFILE_KEY, profile.id) }
        this.profile = profile
    }
}

@Composable
internal fun rememberMotionPreferences(): MotionPreferences {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        MotionPreferences(context.getSharedPreferences("ncrust_settings", Context.MODE_PRIVATE))
    }
}

internal val LocalSetMotionProfile = compositionLocalOf<(MotionProfile) -> Unit> { {} }
