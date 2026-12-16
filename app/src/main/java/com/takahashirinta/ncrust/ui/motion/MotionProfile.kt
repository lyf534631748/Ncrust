package com.takahashirinta.ncrust.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.compositionLocalOf

/** App-local pacing. IDs are persisted independently of the UI order and language. */
enum class MotionProfile(val id: String) {
    ELEGANT("elegant"),
    STANDARD("standard"),
    FAST("fast");

    /** Nominal milliseconds. Compose applies the system animator duration scale. */
    fun durationMillis(transition: MotionTransition): Int = when (this) {
        ELEGANT -> transition.elegantMs
        STANDARD -> transition.standardMs
        FAST -> transition.fastMs
    }

    fun <T> tween(
        transition: MotionTransition,
        easing: Easing = StandardMotionEasing,
        delayMillis: Int = 0,
    ): TweenSpec<T> = tween(durationMillis = durationMillis(transition), delayMillis = delayMillis, easing = easing)

    companion object {
        val Default = ELEGANT

        fun fromId(id: String?): MotionProfile = entries.firstOrNull { it.id == id } ?: Default
    }
}

/**
 * Ncrust-owned finite visual transitions. Gesture tracking, timeouts and loading work stay separate.
 * Miuix effects without a public animation spec keep the library's own motion.
 */
enum class MotionTransition(
    internal val elegantMs: Int,
    internal val standardMs: Int,
    internal val fastMs: Int,
) {
    PlayerExpand(520, 400, 280),
    PlayerRetarget(420, 320, 220),
    PlayerCollapse(340, 260, 180),
    ContentFade(320, 250, 170),
    DetailEnter(340, 250, 170),
    AboutSectionEnter(260, 200, 140),
    PanelEnter(320, 250, 170),
    PanelExit(210, 150, 110),
    GestureSettle(240, 180, 120),
    ItemEnter(190, 150, 100),
    ItemPlacement(280, 220, 150),
    ItemExit(160, 120, 85),
}

private val StandardMotionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

val LocalMotion = compositionLocalOf { MotionProfile.Default }
