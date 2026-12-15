package com.takahashirinta.ncrust.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing

/**
 * 屏幕底部被浮层遮挡的总高度（所有可滚动页面统一通过 contentPadding 预留，禁止尾部手写 Spacer）。
 *
 * Edge-to-Edge 下页面直接延展到底部导航栏与悬浮玻璃迷你播放器下方以供 Blur 采样，
 * 因此预留高度必须与 [PlayerLayoutMetrics] 保持像素级一致：
 * - 窄屏（<600dp）：`max(24.dp, 系统底栏)` + `GlassNavigationBar(54.dp)` + `间隙(8.dp)` + `MiniPlayer(60.dp)` + 缓冲；
 * - 宽屏（>=600dp）：`max(16.dp, 系统底栏)` + `间隙(8.dp)` + `MiniPlayer(60.dp)` + 缓冲。
 */
val BottomOverlayInsetDp: Dp
    @Composable get() {
        val density = LocalDensity.current
        val sysBottomDp = with(density) {
            WindowInsets.navigationBars
                .union(WindowInsets.displayCutout)
                .union(WindowInsets.captionBar)
                .getBottom(this)
                .toDp()
        }
        return if (LocalConfiguration.current.screenWidthDp >= NcrustSize.WideBreakpointDp) {
            maxOf(NcrustSize.WideMinBottomMargin, sysBottomDp) +
                NcrustSize.MiniPlayerBottomGap +
                NcrustSize.MiniPlayerHeight +
                NcrustSpacing.Md
        } else {
            maxOf(NcrustSize.NavBarMinBottomMargin, sysBottomDp) +
                NcrustSize.NavBarHeight +
                NcrustSize.MiniPlayerBottomGap +
                NcrustSize.MiniPlayerHeight +
                NcrustSpacing.Md
        }
    }
