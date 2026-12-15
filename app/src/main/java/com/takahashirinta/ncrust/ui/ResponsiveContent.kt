package com.takahashirinta.ncrust.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing

/**
 * 响应式内容容器。
 *
 * - 窄屏（< 600dp）：铺满屏幕宽度，由 Miuix 卡片与列表边距控制视觉节奏；
 * - 宽屏（>= 600dp）：若传入 [maxWidth] 则居中限宽（文本密集页如设置/关于），
 *   否则铺满内容区并应用宽屏水平边距。
 */
@Composable
fun ResponsiveContent(
    modifier: Modifier = Modifier,
    maxWidth: Dp? = null,
    content: @Composable () -> Unit,
) {
    val windowWidthDp = LocalConfiguration.current.screenWidthDp
    if (windowWidthDp >= NcrustSize.WideBreakpointDp) {
        if (maxWidth != null) {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = maxWidth)
                        .fillMaxHeight(),
                ) {
                    content()
                }
            }
        } else {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = NcrustSpacing.PageHorizontalWide),
            ) {
                content()
            }
        }
    } else {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            content()
        }
    }
}
