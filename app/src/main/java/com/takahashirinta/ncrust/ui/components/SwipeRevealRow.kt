package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 左滑露出单个动作按钮的行容器。
 *
 * 位移仅写入 graphicsLayer.translationX，滑动过程零重组；竖直方向手势继续交给 LazyColumn。
 */
@Composable
fun SwipeRevealRow(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    actionWidth: Dp = 96.dp,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val actionPx = with(LocalDensity.current) { actionWidth.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // A pacing change must not cancel or restart a pointer gesture already in progress.
    val settle = rememberUpdatedState(LocalMotion.current.tween<Float>(MotionTransition.GestureSettle))
    val target = if (open && enabled) -actionPx else 0f

    LaunchedEffect(target) { offset.animateTo(target, settle.value) }

    Box(modifier) {
        Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
            TextButton(
                text = actionLabel,
                onClick = {
                    onAction()
                    onOpenChange(false)
                },
                modifier = Modifier.width(actionWidth).fillMaxHeight(),
                enabled = enabled,
                cornerRadius = 0.dp,
                minWidth = 0.dp,
                minHeight = 0.dp,
                insideMargin = PaddingValues(0.dp),
                colors = ButtonDefaults.textButtonColors(
                    color = colors.surfaceContainerHigh,
                    disabledColor = colors.surfaceContainerHigh,
                    textColor = colors.primary,
                    disabledTextColor = colors.primary,
                ),
                textStyle = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
            )
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset.value }
                // 行体必须不透明，避免底层动作面透出。
                .background(colors.surface)
                .pointerInput(enabled, actionPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val revealed = offset.value <= -actionPx * 0.45f
                            scope.launch { offset.animateTo(if (revealed) -actionPx else 0f, settle.value) }
                            onOpenChange(revealed)
                        },
                        onDragCancel = {
                            scope.launch { offset.animateTo(0f, settle.value) }
                            onOpenChange(false)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (offset.value + dragAmount).coerceIn(-actionPx, 0f)
                            scope.launch { offset.snapTo(next) }
                        },
                    )
                },
        ) { content() }
    }
}
