package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBarState

// The restored index and offset also work before the first layout sets canScrollBackward.
internal fun LazyListState.isAwayFromTop(): Boolean =
    canScrollBackward || firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0

internal fun LazyGridState.isAwayFromTop(): Boolean =
    canScrollBackward || firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0

/** The active list owns scroll; the app bar only follows its transition to or from the top. */
@Composable
internal fun rememberListPositionHeaderFraction(isAwayFromTop: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (isAwayFromTop) 1f else 0f,
    animationSpec = LocalMotion.current.tween(MotionTransition.ContentFade),
    label = "ListPositionTopBar",
)

@Composable
internal fun rememberListPositionTopBar(isAwayFromTop: Boolean): ScrollBehavior =
    rememberListPositionTopBar(rememberListPositionHeaderFraction(isAwayFromTop))

@Composable
internal fun rememberListPositionTopBar(fraction: State<Float>): ScrollBehavior {
    val state = remember { TopAppBarState(0f, 0f, 0f) }
    val behavior = MiuixScrollBehavior(
        state = state,
        canScroll = { false },
        snapAnimationSpec = null,
        flingAnimationSpec = null,
    )
    LaunchedEffect(state, fraction) {
        // Miuix measures the large title, including any change in font scale. Don't hardcode a height.
        snapshotFlow { state.heightOffsetLimit * fraction.value }.collect { state.heightOffset = it }
    }
    return behavior
}
