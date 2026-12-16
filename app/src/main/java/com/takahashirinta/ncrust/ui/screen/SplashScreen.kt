package com.takahashirinta.ncrust.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.warmup.AppWarmup
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val alpha = remember { Animatable(1f) }
    val motion by rememberUpdatedState(LocalMotion.current)

    LaunchedEffect(Unit) {
        // 双闸门：既要 warmup 完成（数据+封面就绪），又要满足最短驻留（避免网络太快 splash 一闪而过）。
        // MainScreen 已经在 splash 覆盖下并行组合 + shader 预热，两条工作线在此汇合。
        val minDwell = launch { delay(MIN_DWELL_MS) }
        val warmupDone = launch { AppWarmup.ready.first { it } }
        minDwell.join()
        warmupDone.join()
        alpha.animateTo(0f, animationSpec = motion.tween(MotionTransition.ItemExit, FastOutSlowInEasing))
        onFinished()
    }

    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .graphicsLayer { this.alpha = alpha.value }
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Ncrust",
                color = colors.primary,
                fontSize = 48.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1).sp,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(colors.primary)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "A Re-defined Music Player",
                color = colors.onSurfaceVariantSummary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.6.sp,
            )
        }

        Text(
            text = "Artwork by Project Arcturius",
            color = colors.onSurfaceVariantSummary.copy(alpha = 0.5f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
        )
    }
}

// splash 最短驻留：warmup 早于此完成时仍要撑到这个时间，避免视觉一闪
private const val MIN_DWELL_MS = 350L
