package com.takahashirinta.ncrust.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * issue #47 的回归锁：Sony NW-ZX500（720×1280 @360dpi）实测场景及 Miuix 悬浮玻璃底栏几何验证。
 *
 * 在部分系统上 `screenHeightDp` 已是内容区高度（已扣状态栏 24dp / 导航栏 48dp），
 * WindowInsets 仍然非 0。旧公式重复扣除系统栏会产生 164px ≈ 72.9dp 空白。
 */
class PlayerLayoutMetricsTest {

    private val density = 2.25f // 360dpi

    private fun dp(value: Float) = value * density

    // 设备参数（issue #47 + Miuix GlassNavigationBar 几何）
    private val statusBarPx = dp(24f)      // 54px
    private val navBarPx = dp(48f)         // 108px
    private val minNavMarginPx = dp(24f)   // 54px（GlassNavigationBarDefaults 最小底边距）
    private val bottomNavPx = dp(54f)      // 121.5px（GlassNavigationBarDefaults.Height）
    private val miniBarPx = dp(60f)        // 135px（悬浮玻璃迷你播放器高度）
    private val miniGapPx = dp(8f)         // 18px（迷你条与底栏之间的呼吸间隙）
    private val fullScreenPx = 1280f
    private val contentAreaPx = fullScreenPx - statusBarPx - navBarPx // screenHeightDp 口径

    /** miniBar 底边的绝对坐标：位移 + 状态栏 padding + miniBar 高度。 */
    private fun miniBarBottomPx(offset: Float) = offset + statusBarPx + miniBarPx

    /** 悬浮迷你播放器底边期望位置（在底部导航顶边上方留出 miniGapPx）。 */
    private fun expectedMiniBarBottomPx(effectiveBottomPx: Float) =
        fullScreenPx - effectiveBottomPx - bottomNavPx - miniGapPx

    @Test
    fun `content-area screenHeightDp puts floating miniBar cleanly above GlassNavigationBar`() {
        val displayHeight = PlayerLayoutMetrics.displayHeightPx(
            screenHeightPx = contentAreaPx,
            statusBarPx = statusBarPx,
            navBarPx = navBarPx,
            measuredRootPx = fullScreenPx,
        )
        assertEquals(fullScreenPx, displayHeight, 0.01f)

        val effectiveBottom = PlayerLayoutMetrics.effectiveBottomMarginPx(navBarPx, minNavMarginPx)
        assertEquals(navBarPx, effectiveBottom, 0.01f)

        val offset = PlayerLayoutMetrics.collapsedOffsetY(
            displayHeightPx = displayHeight,
            statusBarPx = statusBarPx,
            effectiveBottomInsetPx = effectiveBottom,
            bottomNavHeightPx = bottomNavPx,
            miniBarHeightPx = miniBarPx,
            miniBarBottomGapPx = miniGapPx,
        )
        assertEquals(expectedMiniBarBottomPx(navBarPx), miniBarBottomPx(offset), 0.01f)
    }

    @Test
    fun `full-height screenHeightDp puts floating miniBar cleanly above GlassNavigationBar`() {
        val displayHeight = PlayerLayoutMetrics.displayHeightPx(
            screenHeightPx = fullScreenPx,
            statusBarPx = statusBarPx,
            navBarPx = navBarPx,
            measuredRootPx = fullScreenPx,
        )
        assertEquals(fullScreenPx, displayHeight, 0.01f)

        val effectiveBottom = PlayerLayoutMetrics.effectiveBottomMarginPx(navBarPx, minNavMarginPx)
        val offset = PlayerLayoutMetrics.collapsedOffsetY(
            displayHeightPx = displayHeight,
            statusBarPx = statusBarPx,
            effectiveBottomInsetPx = effectiveBottom,
            bottomNavHeightPx = bottomNavPx,
            miniBarHeightPx = miniBarPx,
            miniBarBottomGapPx = miniGapPx,
        )
        assertEquals(expectedMiniBarBottomPx(navBarPx), miniBarBottomPx(offset), 0.01f)
    }

    @Test
    fun `gesture nav with small inset uses GlassNavigationBar 24dp floor`() {
        val gestureNavPx = dp(16f)
        val effectiveBottom = PlayerLayoutMetrics.effectiveBottomMarginPx(gestureNavPx, minNavMarginPx)
        assertEquals(minNavMarginPx, effectiveBottom, 0.01f)

        val offset = PlayerLayoutMetrics.collapsedOffsetY(
            displayHeightPx = fullScreenPx,
            statusBarPx = statusBarPx,
            effectiveBottomInsetPx = effectiveBottom,
            bottomNavHeightPx = bottomNavPx,
            miniBarHeightPx = miniBarPx,
            miniBarBottomGapPx = miniGapPx,
        )
        assertEquals(expectedMiniBarBottomPx(minNavMarginPx), miniBarBottomPx(offset), 0.01f)
    }

    @Test
    fun `pre-layout fallback follows content-area convention`() {
        val displayHeight = PlayerLayoutMetrics.displayHeightPx(
            screenHeightPx = contentAreaPx,
            statusBarPx = statusBarPx,
            navBarPx = navBarPx,
            measuredRootPx = 0f,
        )
        assertEquals(fullScreenPx, displayHeight, 0.01f)
    }

    @Test
    fun `old formula reproduces issue 47 gap`() {
        val legacyBottomNavPx = dp(56f)
        val legacyMiniBarPx = dp(56f)
        val legacyBottomNavTopPx = fullScreenPx - navBarPx - legacyBottomNavPx
        val oldOffset = contentAreaPx - navBarPx - legacyBottomNavPx - legacyMiniBarPx - statusBarPx
        val gap = legacyBottomNavTopPx - (oldOffset + statusBarPx + legacyMiniBarPx)
        assertEquals(162f, gap, 0.01f)
        assertEquals(72f, gap / density, 0.5f)
    }

    @Test
    fun `wide layout has no bottom nav`() {
        val wideMinMarginPx = dp(16f)
        val effectiveBottom = PlayerLayoutMetrics.effectiveBottomMarginPx(navBarPx, wideMinMarginPx)
        val offset = PlayerLayoutMetrics.collapsedOffsetY(
            displayHeightPx = fullScreenPx,
            statusBarPx = statusBarPx,
            effectiveBottomInsetPx = effectiveBottom,
            bottomNavHeightPx = 0f,
            miniBarHeightPx = miniBarPx,
            miniBarBottomGapPx = miniGapPx,
        )
        assertEquals(fullScreenPx - effectiveBottom - miniGapPx, miniBarBottomPx(offset), 0.01f)
    }
}
