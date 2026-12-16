package com.takahashirinta.ncrust.update

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.takahashirinta.ncrust.testutil.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 保留共享夹具的单班次资产/版本断言；多班次扫描是旧 Android / Windows 的策略，
 * 不适用于现在只取一个 GitHub Latest 的 Android。共享文件及 Windows 规则保持原样。
 */
class UpdateFixtureTest {

    private fun cases(): JsonArray =
        JsonParser.parseString(Fixtures.readText("spec/fixtures/update/releases.json")).asJsonArray

    @Test
    fun `single release android cases match spec asset selection`() {
        val all = cases()
        var checked = 0
        val skipped = mutableListOf<String>()
        val historical = mutableListOf<String>()

        for (element in all) {
            val case = element.asJsonObject
            val id = case.get("id").asString
            val platforms = case.get("platforms")
                ?.takeIf { !it.isJsonNull }
                ?.asJsonArray
                ?.map { it.asString }
                ?: listOf("android", "windows")
            if ("android" !in platforms) {
                skipped += id
                continue
            }

            val input = case.getAsJsonObject("input")
            val current = AppVersion.parseOrNull(input.get("currentVersion").asString)
            assertNotNull("$id: 夹具里的 currentVersion 解析失败", current)
            val releases = input.getAsJsonArray("releases")
            if (releases.size() != 1) {
                historical += id
                continue
            }
            // 共享夹具用上游 URL；Android Latest 要求 fork 的固定官方直链。
            val release = releases[0].toString().replace("GuitaristRin/Ncrust", UPDATE_REPOSITORY)
            val info = (evaluateLatestRelease(200, release, current) as? CheckOutcome.Found)?.info

            val expect = case.get("expect")
            if (expect.isJsonNull) {
                assertNull("$id: 期望无更新", info)
            } else {
                val e: JsonObject = expect.asJsonObject
                assertNotNull("$id: 期望命中更新", info)
                assertEquals("$id: 版本", AppVersion.parseOrNull(e.get("version").asString), info!!.version)
                assertEquals("$id: 资产名", e.get("assetName").asString, info.assetName)
                assertEquals("$id: 资产 URL", e.get("assetUrl").asString.replace("GuitaristRin/Ncrust", UPDATE_REPOSITORY), info.assetUrl)
                assertEquals("$id: 资产大小", e.get("assetSize").asLong, info.assetSize)
                assertEquals("$id: 班次 tag", e.get("releaseTag").asString, info.releaseTag)
                assertEquals("$id: release 页 URL", e.get("releasePageUrl").asString.replace("GuitaristRin/Ncrust", UPDATE_REPOSITORY), info.releasePageUrl)
                assertEquals("$id: 发布日期", e.get("publishedAt").asString, info.publishedAt)
                assertEquals("$id: release 正文", e.get("body").asString, info.body)
            }
            checked++
        }

        assertEquals(all.size(), checked + skipped.size + historical.size)
        assertTrue("跑到的 Android 用例太少：$checked", checked >= 12)
        assertEquals(
            listOf("update.ignored-higher-than-picked", "update.train.multiple-highest", "update.version.segment-count"),
            historical.sorted()
        )
        assertEquals(
            "Android 跳过的 Windows 专有用例（platforms 里没有 android）",
            listOf(
                "update.windows.highest-across-trains",
                "update.windows.highest-within-train",
                "update.windows.highest-within-train-appinstaller-only",
                "update.windows.highest-within-train-msix-only",
                "update.windows.same-version",
                "update.windows.train.higher-version"
            ),
            skipped.sorted()
        )
    }

    /** 夹具读不到时必须红（`Fixtures` 找不到就直接 AssertionError），不能静默跳过。 */
    @Test
    fun `fixture is reachable`() {
        assertTrue(cases().size() >= 15)
    }
}
