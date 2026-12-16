package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class AsyncViewState {
    Loading,
    Empty,
    Error,
    Content,
}

/**
 * 统一异步四态容器（Loading / Empty / Error + Retry / Content）。
 * 使用 Crossfade 平滑过渡，确保所有网络页面的加载、空态和失败重试体验一致。
 */
@Composable
fun AsyncStateContent(
    state: AsyncViewState,
    modifier: Modifier = Modifier,
    emptyText: String = "",
    errorText: String? = null,
    onRetry: (() -> Unit)? = null,
    emptyContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val strings = LocalStrings.current
    Crossfade(
        targetState = state,
        animationSpec = LocalMotion.current.tween(MotionTransition.ContentFade),
        modifier = modifier,
        label = "AsyncStateContent",
    ) { current ->
        when (current) {
            AsyncViewState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator()
                }
            }
            AsyncViewState.Empty -> {
                if (emptyContent != null) {
                    emptyContent()
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = NcrustSpacing.Xxl),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = emptyText,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.body1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            AsyncViewState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = NcrustSpacing.Xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = errorText.orEmpty(),
                            color = MiuixTheme.colorScheme.error,
                            style = MiuixTheme.textStyles.body1,
                            textAlign = TextAlign.Center,
                        )
                        if (onRetry != null) {
                            Spacer(Modifier.height(NcrustSpacing.Lg))
                            TextButton(
                                text = strings.retry,
                                onClick = onRetry,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }
            AsyncViewState.Content -> content()
        }
    }
}
