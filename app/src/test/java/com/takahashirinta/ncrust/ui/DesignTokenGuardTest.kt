package com.takahashirinta.ncrust.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.i18n.languagePresets
import com.takahashirinta.ncrust.ui.theme.buildMiuixColors
import com.takahashirinta.ncrust.ui.theme.themeColorPresets
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Validates token data and palette calculations. Source text is checked by verifyAndroidSourcePolicy. */
class DesignTokenGuardTest {
    @Test
    fun fourLocalizedThemePresetsHaveAccessibleColorsInBothModes() {
        assertEquals(listOf("graphite", "crimson", "sapphire", "celadon"), themeColorPresets.map { it.id })
        for (locale in languagePresets) {
            val names = locale.strings.themeColorNames
            assertEquals(locale.code, themeColorPresets.size, names.distinct().size)
            assertEquals(locale.code, themeColorPresets.size, names.size)
            assertTrue(locale.code, names.none { it.isBlank() })
        }
        for (preset in themeColorPresets) {
            for (dark in listOf(false, true)) {
                val colors = buildMiuixColors(preset, isDark = dark)
                val variant = "${preset.id} (dark=$dark)"
                assertEquals(variant, preset.primaryFor(dark), colors.primary)
                assertTextContrast("$variant on primary", colors.onPrimary, colors.primary)
                assertTextContrast("$variant on primary variant", colors.onPrimaryVariant, colors.primaryVariant)
                assertTextContrast("$variant on primary container", colors.onPrimaryContainer, colors.primaryContainer)
                assertTextContrast("$variant on tertiary container", colors.onTertiaryContainer, colors.tertiaryContainer)
                for (surface in listOf(colors.surface, colors.background, colors.surfaceContainer, colors.surfaceContainerHighest)) {
                    assertTextContrast("$variant primary on $surface", colors.primary, surface)
                }
            }
        }
    }

    @Test
    fun designTokensStayMonotonicAndAccessible() {
        assertTrue(NcrustSize.MinTouchTarget >= 48.dp)
        assertEquals(60.dp, NcrustSize.MiniPlayerHeight)
        assertTrue(NcrustRadius.None < NcrustRadius.Xs)
        assertTrue(NcrustRadius.Xs < NcrustRadius.Sm)
        assertTrue(NcrustRadius.Sm < NcrustRadius.Md)
        assertTrue(NcrustRadius.Md < NcrustRadius.Card)
        assertTrue(NcrustRadius.Card < NcrustRadius.GlassCard)
        assertTrue(NcrustSpacing.Xs < NcrustSpacing.Sm)
        assertTrue(NcrustSpacing.Sm < NcrustSpacing.Md)
        assertTrue(NcrustSpacing.Md < NcrustSpacing.Lg)
        assertEquals(400, NcrustMotion.ExpandMs)
        assertEquals(260, NcrustMotion.CollapseMs)
    }

    private fun assertTextContrast(message: String, foreground: Color, background: Color) {
        val first = foreground.luminance() + 0.05f
        val second = background.luminance() + 0.05f
        val contrast = maxOf(first, second) / minOf(first, second)
        assertTrue("$message = $contrast:1", contrast >= 4.5f)
    }
}
