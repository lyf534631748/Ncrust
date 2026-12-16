package com.takahashirinta.ncrust.ui

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import com.takahashirinta.ncrust.ui.theme.ThemeMode
import com.takahashirinta.ncrust.ui.theme.buildMiuixColors
import com.takahashirinta.ncrust.ui.theme.loadThemeColorIndex
import com.takahashirinta.ncrust.ui.theme.loadThemeMode
import com.takahashirinta.ncrust.ui.theme.saveThemeColorIndex
import com.takahashirinta.ncrust.ui.theme.saveThemeMode
import com.takahashirinta.ncrust.ui.theme.themeColorPresets
import com.takahashirinta.ncrust.ui.theme.themePresetForIndex
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class ThemeSettingsLogicTest {
    @Test
    fun freshSettingsDefaultToGraphiteAndFollowSystem() {
        val context = themeTestContext(mutableMapOf())
        val preset = themePresetForIndex(loadThemeColorIndex(context))
        assertEquals("graphite", preset.id)
        assertEquals(ThemeMode.SYSTEM, loadThemeMode(context))
        val dark = buildMiuixColors(preset, isDark = true)
        assertEquals(Color.Black, dark.surface)
        assertEquals(Color.White, dark.primary)
        assertEquals(Color.Black, dark.onPrimary)
        val light = buildMiuixColors(preset, isDark = false)
        assertEquals(Color(0xFFF7F7F7), light.surface)
        assertEquals(Color(0xFF1C1C1E), light.primary)
        assertEquals(Color.White, light.onPrimary)
    }

    @Test
    fun legacyThemeIndicesMigrateByColorAndStableIdsTakePrecedence() {
        val migrated = listOf("celadon", "sapphire", "crimson", "graphite", "graphite", "graphite")
        migrated.forEachIndexed { legacyIndex, expectedId ->
            val data = mutableMapOf<String, Any>("theme_color_index" to legacyIndex)
            val context = themeTestContext(data)
            assertEquals(expectedId, themePresetForIndex(loadThemeColorIndex(context)).id)
            assertEquals(expectedId, data["theme_color_id"])
            assertEquals(legacyIndex, data["theme_color_index"])
            for (index in themeColorPresets.indices) {
                saveThemeColorIndex(context, index)
                assertEquals(index, loadThemeColorIndex(themeTestContext(data)))
                assertEquals(themeColorPresets[index].id, data["theme_color_id"])
            }
        }
        for (data in listOf(
            mutableMapOf<String, Any>("theme_color_index" to -2),
            mutableMapOf<String, Any>("theme_color_index" to 6),
            mutableMapOf<String, Any>("theme_color_id" to "unknown"),
        )) {
            assertEquals("graphite", themePresetForIndex(loadThemeColorIndex(themeTestContext(data))).id)
        }
    }

    @Test
    fun explicitDisplayModesSurviveUpgradeAndManualChanges() {
        for (mode in ThemeMode.entries) {
            val data = mutableMapOf<String, Any>("theme_mode" to mode.index, "theme_color_index" to 1)
            val context = themeTestContext(data)
            loadThemeColorIndex(context)
            assertEquals(mode, loadThemeMode(context))
            for (newMode in ThemeMode.entries) {
                saveThemeMode(context, newMode)
                assertEquals(newMode, loadThemeMode(themeTestContext(data)))
            }
        }
        assertEquals(ThemeMode.SYSTEM, loadThemeMode(themeTestContext(mutableMapOf("theme_mode" to 99))))
    }

    private fun themeTestContext(data: MutableMap<String, Any>): Application {
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "putString", "putInt" -> proxy.also { data[args!![0] as String] = args[1]!! }
                "apply" -> null
                else -> error("Unexpected preferences edit: ${method.name}")
            }
        } as SharedPreferences.Editor
        val prefs = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString", "getInt" -> data[args!![0] as String] ?: args[1]
                "edit" -> editor
                else -> error("Unexpected preferences access: ${method.name}")
            }
        } as SharedPreferences
        return object : Application() {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                assertEquals("ncrust_settings", name)
                return prefs
            }
        }
    }
}
