package com.takahashirinta.ncrust.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.theme.buildMiuixColors
import com.takahashirinta.ncrust.ui.theme.themeColorPresets
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android Miuix Glass 重构的设计系统与依赖边界守卫测试。
 *
 * 锁定以下核心约束，防止回归：
 * 1. 源码与 androidTest 中彻底不存在 Kanesumi 与 Material3 引用；
 * 2. 不存在针对 Android < 33 的 SDK_INT 分支、不可达死代码（SongDetailScreen / SongViewModel）或过期的 baseline-prof.txt；
 * 3. 单源 Design Token 尺度与主题色表（含浅色「素白」反色 #1C1C1E）满足规范；
 * 4. 所有二级页面内部 Miuix Scaffold 均显式传入 `popupHost = {}`，避免弹窗被截留在内层。
 */
class DesignTokenGuardTest {

    private val appDir: File get() = Companion.appDir

    private fun kotlinSourcesUnder(relativePath: String): List<Pair<String, String>> =
        allKotlinSources.filter { (path, _) -> path.startsWith("$relativePath/") }

    @Test
    fun noKanesumiOrMaterial3ReferencesInMainOrAndroidTest() {
        val forbidden = listOf(
            "io.github.takahashirinta.kanesumi",
            "androidx.compose.material3",
        )
        val targets = kotlinSourcesUnder("src/main/java") + kotlinSourcesUnder("src/androidTest/java")
        assertTrue("未找到任何源码文件", targets.isNotEmpty())
        val violations = mutableListOf<String>()
        for ((relPath, text) in targets) {
            for (token in forbidden) {
                if (token in text) {
                    violations += "$relPath 引用了禁止依赖 `$token`"
                }
            }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun noPreApi33BranchesOrDeletedDeadCodeRemain() {
        val mainFiles = kotlinSourcesUnder("src/main/java")
        val legacySdkPattern = Regex("""Build\.VERSION\.SDK_INT\s*[<>=!]+\s*(?:2[0-9]|3[0-2]|Build\.VERSION_CODES\.(?:N|O|P|Q|R|S|S_V2))\b""")
        val deadSymbols = listOf("SongDetailScreen", "SongViewModel", "NavRoutes.song(")
        val violations = mutableListOf<String>()
        for ((relPath, text) in mainFiles) {
            if (legacySdkPattern.containsMatchIn(text)) {
                violations += "$relPath 仍含 Android < 33 SDK_INT 分支"
            }
            for (symbol in deadSymbols) {
                if (symbol in text) {
                    violations += "$relPath 仍引用已清理死代码 `$symbol`"
                }
            }
        }
        assertFalse(
            "过期的 app/src/main/baseline-prof.txt 不应存在",
            File(appDir, "src/main/baseline-prof.txt").exists(),
        )
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun noHardcodedHexColorsOrLegacyMetroCallsOutsideTokensAndTheme() {
        val hexColorPattern = Regex("""Color\(0x[0-9A-Fa-f]+\)""")
        val metroPattern = Regex("""\bMetro[A-Z]\w*""")
        val uiDirs = listOf(
            "src/main/java/com/takahashirinta/ncrust/ui/screen",
            "src/main/java/com/takahashirinta/ncrust/ui/components",
            "src/main/java/com/takahashirinta/ncrust/ui/player",
        )
        val violations = mutableListOf<String>()
        for (dir in uiDirs) {
            for ((relPath, text) in kotlinSourcesUnder(dir)) {
                if (hexColorPattern.containsMatchIn(text)) {
                    violations += "$relPath 存在硬编码 Color(0x...)，请改用 MiuixTheme 或 NcrustTokens"
                }
                if (metroPattern.containsMatchIn(text)) {
                    violations += "$relPath 存在遗留 Metro* 调用"
                }
            }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun innerScreenScaffoldsDisableLocalPopupHost() {
        val screenFiles = kotlinSourcesUnder("src/main/java/com/takahashirinta/ncrust/ui/screen")
        assertTrue(screenFiles.isNotEmpty())
        val scaffoldCall = Regex("""\bScaffold\s*\(""")
        val violations = mutableListOf<String>()
        for ((relPath, text) in screenFiles) {
            if (scaffoldCall.containsMatchIn(text) && "popupHost = {}" !in text) {
                violations += "$relPath 使用了内层 Scaffold 但未传入 `popupHost = {}`"
            }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun themePresetsAndLightMonoInversionMeetContract() {
        assertEquals(6, themeColorPresets.size)
        val mono = themeColorPresets.first { it.id == "mono" }
        assertEquals(Color(0xFFFFFFFF), mono.darkPrimary)
        assertEquals(Color(0xFF1C1C1E), mono.lightPrimary)

        val lightMono = buildMiuixColors(mono, isDark = false)
        assertEquals(Color(0xFF1C1C1E), lightMono.primary)
        assertEquals(Color(0xFFFFFFFF), lightMono.onPrimary)
        assertEquals(Color(0xFFF7F7F7), lightMono.surface)

        val darkMono = buildMiuixColors(mono, isDark = true)
        assertEquals(Color(0xFFFFFFFF), darkMono.primary)
        assertEquals(Color(0xFF0A0A0A), darkMono.onPrimary)
        assertEquals(Color(0xFF000000), darkMono.surface)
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

    @Test
    fun updateServiceTargetsForkRepository() {
        val updateService = File(appDir, "src/main/java/com/takahashirinta/ncrust/update/UpdateService.kt")
        val text = updateService.readText()
        assertTrue("UpdateService 必须指向 fork 仓库 lyf534631748/Ncrust", "lyf534631748/Ncrust" in text)
    }

    companion object {
        private val appDir: File by lazy {
            val cwd = File(System.getProperty("user.dir") ?: ".")
            when {
                File(cwd, "src/main/java").exists() -> cwd
                File(cwd, "app/src/main/java").exists() -> File(cwd, "app")
                else -> error("无法定位 app/ 目录，当前工作目录: ${cwd.absolutePath}")
            }
        }

        private val allKotlinSources: List<Pair<String, String>> by lazy {
            listOf("src/main/java", "src/androidTest/java").flatMap { rel ->
                val dir = File(appDir, rel)
                if (!dir.exists()) emptyList()
                else dir.walkTopDown()
                    .filter { it.isFile && it.extension == "kt" }
                    .map { f -> f.relativeTo(appDir).path.replace(File.separatorChar, '/') to f.readText() }
                    .toList()
            }
        }
    }
}
