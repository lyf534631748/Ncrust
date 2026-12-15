package com.takahashirinta.ncrust.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.takahashirinta.ncrust.ui.tokens.DarkNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.LightNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustSemanticColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PREFS_NAME = "ncrust_settings"
private const val KEY_THEME_INDEX = "theme_color_index"
private const val KEY_THEME_MODE = "theme_mode"

/**
 * 主题亮暗模式。持久化为下标（0/1/2），避免 enum 改名后读出脏值。
 */
enum class ThemeMode(val index: Int) {
    SYSTEM(0),
    DARK(1),
    LIGHT(2);

    companion object {
        fun fromIndex(index: Int): ThemeMode = entries.getOrElse(index) { SYSTEM }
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

val themeColorPresets: List<ThemeColorPreset> = listOf(
    ThemeColorPreset("spruce", "云杉", darkPrimary = Color(0xFF1DB954), lightPrimary = Color(0xFF169C46)),
    ThemeColorPreset("cobalt", "钴蓝", darkPrimary = Color(0xFF3B82F6), lightPrimary = Color(0xFF2563EB)),
    ThemeColorPreset("crimson", "绯红", darkPrimary = Color(0xFFEF4444), lightPrimary = Color(0xFFDC2626)),
    ThemeColorPreset("amber", "琥珀", darkPrimary = Color(0xFFF59E0B), lightPrimary = Color(0xFFD97706)),
    ThemeColorPreset("violet", "堇紫", darkPrimary = Color(0xFF8B5CF6), lightPrimary = Color(0xFF7C3AED)),
    ThemeColorPreset("mono", "素白", darkPrimary = Color(0xFFFFFFFF), lightPrimary = Color(0xFF1C1C1E)),
)

fun loadThemeColorIndex(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_THEME_INDEX, 0).coerceIn(0, themeColorPresets.lastIndex)
}

fun saveThemeColorIndex(context: Context, index: Int) {
    val safe = index.coerceIn(0, themeColorPresets.lastIndex)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt(KEY_THEME_INDEX, safe)
        .apply()
}

fun themePresetForIndex(index: Int): ThemeColorPreset =
    themeColorPresets.getOrElse(index) { themeColorPresets[0] }

fun themeColorForIndex(index: Int, isDark: Boolean = true): Color =
    themePresetForIndex(index).primaryFor(isDark)

fun loadThemeMode(context: Context): ThemeMode {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return ThemeMode.fromIndex(prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.index))
}

fun saveThemeMode(context: Context, mode: ThemeMode) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putInt(KEY_THEME_MODE, mode.index)
        .apply()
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
    CompositionLocalProvider(
        LocalNcrustSemanticColors provides semanticColors,
        LocalNcrustIsDark provides isDark,
    ) {
        MiuixTheme(colors = miuixColors) {
            content()
        }
    }
}
