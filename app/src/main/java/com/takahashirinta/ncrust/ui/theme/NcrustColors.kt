package com.takahashirinta.ncrust.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 计算与 [background] 对比度更高的前景色（深黑或纯白），保证任意主题色上的文字与图标可读。
 */
fun contrastColorFor(background: Color): Color {
    val l = background.luminance()
    val blackContrast = (l + 0.05f) / 0.05f
    val whiteContrast = 1.05f / (l + 0.05f)
    return if (blackContrast >= whiteContrast) Color(0xFF0A0A0A) else Color(0xFFFFFFFF)
}

/**
 * 基于 Miuix 原生浅/深底色，按选定主题色 preset 派生 Miuix [Colors]。
 *
 * - 浅色/深色底色与卡片层级完全遵循 Miuix 原生规范；
 * - 主题色（含主按钮、开关、进度条、导航选中态）统一绑定到 [preset]；
 * - 「素白」单色主题在深色下为 #FFFFFF（黑字），浅色下自动反转为 #1C1C1E（白字）。
 */
fun buildMiuixColors(preset: ThemeColorPreset, isDark: Boolean): Colors {
    val primary = if (isDark) preset.darkPrimary else preset.lightPrimary
    val onPrimary = contrastColorFor(primary)
    return if (isDark) {
        val baseSurface = Color(0xFF000000)
        val container = Color(0xFF1F1F1F)
        val disabledPrimary = lerp(primary, container, 0.65f)
        val disabledOnPrimary = lerp(onPrimary, container, 0.55f)
        val tertiaryContainer = lerp(container, primary, 0.22f)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = lerp(primary, baseSurface, 0.12f),
            onPrimaryVariant = lerp(onPrimary, primary, 0.25f),
            primaryContainer = lerp(primary, container, 0.18f),
            onPrimaryContainer = onPrimary,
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
        val disabledPrimary = lerp(primary, baseSurface, 0.62f)
        val disabledOnPrimary = lerp(onPrimary, baseSurface, 0.35f)
        val tertiaryContainer = lerp(Color(0xFFFFFFFF), primary, 0.14f)
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryVariant = primary,
            onPrimaryVariant = lerp(onPrimary, primary, 0.25f),
            primaryContainer = lerp(primary, Color(0xFFFFFFFF), 0.16f),
            onPrimaryContainer = onPrimary,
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
