package com.takahashirinta.ncrust.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/** 取与不透明底色 [background] 的 WCAG 对比度更高的纯黑或纯白。 */
fun contrastColorFor(background: Color): Color {
    val l = background.luminance()
    val blackContrast = (l + 0.05f) / 0.05f
    val whiteContrast = 1.05f / (l + 0.05f)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

/**
 * 保留 Miuix 原生的底色与卡片层级。主题色可用于面板上的文字；主色填充及其
 * 混色变体各自按实际底色选择前景，保持启用态文字对比度。
 */
fun buildMiuixColors(preset: ThemeColorPreset, isDark: Boolean): Colors {
    val primary = preset.primaryFor(isDark)
    val onPrimary = contrastColorFor(primary)
    return if (isDark) {
        val container = Color(0xFF1F1F1F)
        val primaryVariant = lerp(primary, Color.Black, 0.12f)
        val primaryContainer = lerp(primary, container, 0.18f)
        val disabledPrimary = lerp(primary, container, 0.65f)
        val disabledOnPrimary = lerp(onPrimary, container, 0.55f)
        val tertiaryContainer = lerp(container, primary, 0.22f)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primaryVariant,
            onPrimaryVariant = contrastColorFor(primaryVariant),
            primaryContainer = primaryContainer,
            onPrimaryContainer = contrastColorFor(primaryContainer),
            disabledPrimary = disabledPrimary,
            disabledOnPrimary = disabledOnPrimary,
            disabledPrimaryButton = disabledPrimary,
            disabledOnPrimaryButton = disabledOnPrimary,
            disabledPrimarySlider = lerp(primary, container, 0.55f),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = primary,
        )
    } else {
        val baseSurface = Color(0xFFF7F7F7)
        val primaryContainer = lerp(primary, Color.White, 0.16f)
        val disabledPrimary = lerp(primary, baseSurface, 0.62f)
        val disabledOnPrimary = lerp(onPrimary, baseSurface, 0.35f)
        val tertiaryContainer = lerp(Color.White, primary, 0.14f)
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primary,
            onPrimaryVariant = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = contrastColorFor(primaryContainer),
            disabledPrimary = disabledPrimary,
            disabledOnPrimary = disabledOnPrimary,
            disabledPrimaryButton = disabledPrimary,
            disabledOnPrimaryButton = disabledOnPrimary,
            disabledPrimarySlider = lerp(primary, baseSurface, 0.55f),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = primary,
        )
    }
}
