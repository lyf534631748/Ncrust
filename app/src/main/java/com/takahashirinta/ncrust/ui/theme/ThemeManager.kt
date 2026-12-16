package com.takahashirinta.ncrust.ui.theme

import android.content.Context
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import com.takahashirinta.ncrust.ui.tokens.DarkNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.LightNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustSemanticColors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixIndication

private const val PREFS_NAME = "ncrust_settings"
private const val KEY_THEME_ID = "theme_color_id"
private const val KEY_LEGACY_THEME_INDEX = "theme_color_index"
private const val KEY_THEME_MODE = "theme_mode"
private const val DEFAULT_THEME_INDEX = 0

/**
 * 主题亮暗模式。保留已持久化的 0/1/2；未设置时跟随系统。
 */
enum class ThemeMode(val index: Int) {
    SYSTEM(0),
    DARK(1),
    LIGHT(2);

    companion object {
        fun fromIndex(index: Int): ThemeMode = entries.firstOrNull { it.index == index } ?: SYSTEM
    }
}

/**
 * 主题色预设，包含深色与浅色两套主色（确保浅色模式下同样满足对比度要求）。
 */
@Immutable
data class ThemeColorPreset(
    val id: String,
    val label: String,
    val darkPrimary: Color,
    val lightPrimary: Color,
) {
    /** 兼容既有色块预览用途（深色态代表色）。 */
    val color: Color get() = darkPrimary

    fun primaryFor(isDark: Boolean): Color = if (isDark) darkPrimary else lightPrimary
}

// 顺序与各语言的 themeColorNames 一致，持久化使用 id 而非界面位置。
val themeColorPresets: List<ThemeColorPreset> = listOf(
    ThemeColorPreset("graphite", "玄墨", darkPrimary = Color.White, lightPrimary = Color(0xFF1C1C1E)),
    ThemeColorPreset("crimson", "朱砂", darkPrimary = Color(0xFFFF9391), lightPrimary = Color(0xFFA72B3B)),
    ThemeColorPreset("sapphire", "沧蓝", darkPrimary = Color(0xFF93BCFF), lightPrimary = Color(0xFF184993)),
    ThemeColorPreset("celadon", "黛青", darkPrimary = Color(0xFF73CBAC), lightPrimary = Color(0xFF11654F)),
)

fun loadThemeColorIndex(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.getString(KEY_THEME_ID, null)?.let { return themeIndexForId(it) }

    val legacyIndex = prefs.getInt(KEY_LEGACY_THEME_INDEX, -1)
    val migratedId = when (legacyIndex) {
        0 -> "celadon"  // 云杉
        1 -> "sapphire" // 钴蓝
        2 -> "crimson"  // 绯红
        3, 4, 5 -> "graphite" // 退役的琥珀、堇紫及原单色主题素白
        else -> return DEFAULT_THEME_INDEX
    }
    prefs.edit { putString(KEY_THEME_ID, migratedId) }
    return themeIndexForId(migratedId)
}

fun saveThemeColorIndex(context: Context, index: Int) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putString(KEY_THEME_ID, themePresetForIndex(index).id) }
}

private fun themeIndexForId(id: String): Int =
    themeColorPresets.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: DEFAULT_THEME_INDEX

fun themePresetForIndex(index: Int): ThemeColorPreset =
    themeColorPresets.getOrElse(index) { themeColorPresets[DEFAULT_THEME_INDEX] }

fun themeColorForIndex(index: Int, isDark: Boolean = true): Color =
    themePresetForIndex(index).primaryFor(isDark)

fun loadThemeMode(context: Context): ThemeMode {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return ThemeMode.fromIndex(prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.index))
}

fun saveThemeMode(context: Context, mode: ThemeMode) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putInt(KEY_THEME_MODE, mode.index) }
}

@Composable
fun resolveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

/**
 * Ncrust 顶层主题包装：直接驱动 MiuixTheme，并注入音乐业务语义色与亮暗状态。
 */
@Composable
fun NcrustTheme(
    themeIndex: Int,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    val preset = themePresetForIndex(themeIndex)
    val miuixColors = remember(preset, isDark) { buildMiuixColors(preset, isDark) }
    val semanticColors = remember(isDark, miuixColors.primary) {
        val base = if (isDark) DarkNcrustSemanticColors else LightNcrustSemanticColors
        base.copy(playingContainer = miuixColors.primary.copy(alpha = if (isDark) 0.16f else 0.10f))
    }
    // Keep Miuix's hover and keyboard focus feedback; only a transient press has no fill.
    val indication = remember(miuixColors.onBackground, isDark) {
        MiuixIndication(
            color = miuixColors.onBackground,
            pressAlpha = 0f,
            hoverAlpha = if (isDark) 0.06f else 0.08f,
            focusAlpha = if (isDark) 0.12f else 0.08f,
        )
    }
    CompositionLocalProvider(
        LocalNcrustSemanticColors provides semanticColors,
        LocalNcrustIsDark provides isDark,
    ) {
        MiuixTheme(colors = miuixColors) {
            CompositionLocalProvider(LocalIndication provides indication, content = content)
        }
    }
}
