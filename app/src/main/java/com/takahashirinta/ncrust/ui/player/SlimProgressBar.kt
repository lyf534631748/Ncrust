package com.takahashirinta.ncrust.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takahashirinta.ncrust.formatDuration
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 全屏播放器进度条，含三种状态：
 * - 普通：强调色胶囊轨道，默认高 3dp；
 * - 拖动：手指按下即时响应，轨道加厚至 6dp，显示圆形滑块与等宽时间戳胶囊；
 * - 缓冲：强调色短段在轨道上周期滑动脉动，直到 isBuffering = false。
 *
 * progressFlow 在 Canvas draw scope 内读取，非拖动/seek 期间仅触发重绘，不触发 Composable 重组。
 */
@Composable
fun SlimProgressBar(
    progressFlow: StateFlow<Float>,
    durationFlow: StateFlow<Long>,
    isBufferingFlow: StateFlow<Boolean>,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = NcrustSpacing.Xxl,
    isProgressVisible: Boolean = true,
    seekEnabled: Boolean = true,
    expansion: () -> Float = { 1f },
) {
    val isBuffering = isProgressVisible && isBufferingFlow.collectAsStateWithLifecycle().value
    val progressState = progressFlow.collectAsStateWithLifecycle()
    val durationState = durationFlow.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    // seekTargetProgress >= 0 表示刚结束拖拽，等待 ExoPlayer 缓冲确认。
    var seekTargetProgress by remember { mutableFloatStateOf(-1f) }
    val isSeeking = seekTargetProgress >= 0f

    LaunchedEffect(isProgressVisible, isBuffering) {
        if (isProgressVisible && !isBuffering) seekTargetProgress = -1f
    }
    LaunchedEffect(isSeeking) {
        if (isSeeking) {
            delay(5_000L)
            seekTargetProgress = -1f
        }
    }

    val showBuffering = isProgressVisible && (isBuffering || isSeeking) && !isDragging

    // 缓冲动画懒启动：仅在 showBuffering 为 true 时创建 rememberInfiniteTransition。
    val bufferingPhases: BufferingPhases? = if (showBuffering) rememberBufferingPhases() else null

    val colorScheme = MiuixTheme.colorScheme
    val accent = colorScheme.primary
    val trackColor = colorScheme.onSurface.copy(alpha = 0.18f)
    val thumbColor = colorScheme.onSurface
    val bubbleBgColor = colorScheme.surfaceContainerHigh
    val bubbleTextColor = colorScheme.onSurface
    val bubbleStyle = remember(bubbleTextColor) {
        NcrustTypographyTokens.tabular(
            androidx.compose.ui.text.TextStyle(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = bubbleTextColor,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .height(40.dp)
            .then(if (seekEnabled) Modifier.pointerInput(Unit) {
                fun ratio(x: Float) = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    dragProgress = ratio(down.position.x)
                    val completed = try {
                        drag(down.id) { change ->
                            change.consume()
                            dragProgress = ratio(change.position.x)
                        }
                    } finally {
                        isDragging = false
                    }
                    if (completed) {
                        seekTargetProgress = dragProgress
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSeek(dragProgress)
                    }
                }
            } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val displayProgress = when {
                isDragging -> dragProgress
                isSeeking -> seekTargetProgress
                else -> progressState.value
            }.coerceIn(0f, 1f)

            val p = expansion()
            val trackH = if (isDragging) 6.dp.toPx() else (2f + p).dp.toPx()
            val trackRadius = CornerRadius(trackH / 2f, trackH / 2f)
            val topY = (size.height - trackH) / 2f

            drawRoundRect(
                color = lerp(thumbColor.copy(alpha = .12f), trackColor, p),
                topLeft = Offset(0f, topY),
                size = Size(size.width, trackH),
                cornerRadius = trackRadius,
            )

            if (displayProgress > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, topY),
                    size = Size(displayProgress * size.width, trackH),
                    cornerRadius = trackRadius,
                )
            }
            if (showBuffering && bufferingPhases != null) {
                // The pulse overlays the played segment; crossing the buffering threshold must
                // not replace the progress being morphed into or out of the mini hairline.
                val halfLen = 0.10f + 0.06f * abs(sin(bufferingPhases.pulse.value * PI).toFloat())
                val center = bufferingPhases.slide.value * 1.40f - 0.20f
                val segStart = (center - halfLen).coerceAtLeast(0f)
                val segEnd = (center + halfLen).coerceAtMost(1f)
                if (segEnd > segStart) {
                    drawRoundRect(
                        color = lerp(accent, thumbColor, .40f).copy(alpha = .55f * p),
                        topLeft = Offset(segStart * size.width, topY),
                        size = Size((segEnd - segStart) * size.width, trackH),
                        cornerRadius = trackRadius,
                    )
                }
            }

            if (isDragging) {
                val thumbRadius = 6.dp.toPx()
                val thumbCx = (displayProgress * size.width)
                    .coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                val thumbCy = size.height / 2f
                drawCircle(
                    color = thumbColor,
                    radius = thumbRadius,
                    center = Offset(thumbCx, thumbCy),
                )

                val durMs = durationState.value
                if (durMs > 0) {
                    val layout = textMeasurer.measure(
                        AnnotatedString(formatDuration((dragProgress * durMs).toLong())),
                        style = bubbleStyle,
                    )
                    val padH = 8.dp.toPx()
                    val padV = 3.dp.toPx()
                    val boxW = layout.size.width + padH * 2f
                    val boxH = layout.size.height + padV * 2f
                    val boxX = (thumbCx - boxW / 2f)
                        .coerceIn(0f, (size.width - boxW).coerceAtLeast(0f))
                    val boxY = (thumbCy - thumbRadius - boxH - 6.dp.toPx()).coerceAtLeast(0f)
                    val bubbleRadius = CornerRadius(NcrustRadius.Xs.toPx(), NcrustRadius.Xs.toPx())
                    drawRoundRect(
                        color = bubbleBgColor,
                        topLeft = Offset(boxX, boxY),
                        size = Size(boxW, boxH),
                        cornerRadius = bubbleRadius,
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = 0.6f),
                        topLeft = Offset(boxX, boxY),
                        size = Size(boxW, boxH),
                        cornerRadius = bubbleRadius,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawText(layout, topLeft = Offset(boxX + padH, boxY + padV))
                }
            }
        }
    }
}

private data class BufferingPhases(
    val slide: State<Float>,
    val pulse: State<Float>,
)

@Composable
private fun rememberBufferingPhases(): BufferingPhases {
    val transition = rememberInfiniteTransition(label = "bufAnim")
    val slide = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "bufSlide",
    )
    val pulse = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing)),
        label = "bufPulse",
    )
    return BufferingPhases(slide, pulse)
}
