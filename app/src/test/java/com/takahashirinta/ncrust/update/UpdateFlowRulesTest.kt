package com.takahashirinta.ncrust.update

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * 锁定恢复、目标隔离、Range、资产身份及 GitHub Latest 的纯规则。
 */
class UpdateFlowRulesTest {

    private fun info(
        version: String,
        assetId: String? = null,
        url: String = "https://example.invalid/$version.apk"
    ) = UpdateInfo(
        version = AppVersion.parseOrNull(version)!!,
        assetName = "ncrust-android-universal-$version.apk",
        assetUrl = url,
        assetSize = 100L,
        releaseTag = "CrateStack-20261015A",
        releasePageUrl = "https://example.invalid/tag",
        publishedAt = "2026-10-15T09:30:00Z",
        body = null,
        assetId = assetId
    )

    // ---------- 恢复落盘结果（升级后重启不得再提示「更新到当前版本」） ----------

    @Test
    fun `restore keeps only a strictly higher found version`() {
        val candidate = info("1.4.0")
        assertEquals(candidate, UpdateRecovery.restore(candidate, AppVersion(1, 3, 2)))
        assertNull("与当前相同必须丢弃", UpdateRecovery.restore(candidate, AppVersion(1, 4, 0)))
        assertNull("低于当前必须丢弃", UpdateRecovery.restore(candidate, AppVersion(1, 5, 0)))
        assertNull("没有落盘结果", UpdateRecovery.restore(null, AppVersion(1, 3, 2)))
        assertNull("当前版本解析失败时宁可不动", UpdateRecovery.restore(candidate, null))
    }

    // ---------- 稳定目标标识 / 页面按目标门控 ----------

    @Test
    fun `target key prefers the asset id and falls back to the url`() {
        assertEquals("42", info("1.4.0", assetId = "42").targetKey)
        assertEquals(
            "https://example.invalid/1.4.0.apk",
            info("1.4.0").targetKey
        )
    }

    @Test
    fun `matches target compares the stable identity`() {
        assertTrue(info("1.4.0", assetId = "42").matchesTarget(info("1.4.0", assetId = "42")))
        assertFalse(info("1.4.0", assetId = "42").matchesTarget(info("1.4.0", assetId = "43")))
    }

    @Test
    fun `for target hides ready downloading and failed states of other targets`() {
        val file = Files.createTempFile("ncrust-flow", ".apk").toFile().apply { writeText("apk") }
        val mine = info("1.4.0", assetId = "mine")
        try {
            val ready = DownloadState.Ready(file, mine)
            assertEquals(ready, ready.forTarget("mine"))
            assertEquals(DownloadState.Idle, ready.forTarget("other"))
            assertEquals(
                "文件不在了也不能认",
                DownloadState.Idle,
                DownloadState.Ready(file.apply { delete() }, mine).forTarget("mine")
            )

            val downloading = DownloadState.Downloading(10L, 100L, "mine")
            assertEquals(downloading, downloading.forTarget("mine"))
            assertEquals(DownloadState.Idle, downloading.forTarget("other"))

            assertEquals(DownloadState.Verifying("mine"), DownloadState.Verifying("mine").forTarget("mine"))
            assertEquals(DownloadState.Idle, DownloadState.Verifying("mine").forTarget("other"))

            val failed = DownloadState.Failed(FailureReason.NETWORK, "mine")
            assertEquals(failed, failed.forTarget("mine"))
            assertEquals(DownloadState.Idle, failed.forTarget("other"))

            assertEquals(DownloadState.Idle, DownloadState.Idle.forTarget("mine"))
        } finally {
            file.delete()
        }
    }

    // ---------- Content-Range 解析 ----------

    @Test
    fun `parses content range start end and total`() {
        assertEquals(ContentRange(400, 999, 1000), parseContentRange("bytes 400-999/1000"))
        assertEquals(ContentRange(400, 999, 1000), parseContentRange("  bytes 400-999/1000  "))
        assertEquals(ContentRange(0, 99, -1), parseContentRange("bytes 0-99/*"))
    }

    @Test
    fun `rejects malformed content range`() {
        assertNull(parseContentRange(null))
        assertNull(parseContentRange(""))
        assertNull(parseContentRange("bytes 400-999"))
        assertNull(parseContentRange("items 400-999/1000"))
        assertNull(parseContentRange("bytes abc-999/1000"))
    }

    // ---------- 续传元数据 ----------

    @Test
    fun `resume marker round trips through encode and decode`() {
        val marker = ResumeMarker("https://example.invalid/a.apk", "asset-9", 1234L, "W/\"abc\"")
        assertEquals(marker, ResumeMarker.decode(marker.encode()))
    }

    @Test
    fun `resume marker decode rejects incomplete or wrong version text`() {
        assertNull(ResumeMarker.decode(null))
        assertNull(ResumeMarker.decode(""))
        assertNull(ResumeMarker.decode("version=2\nurl=u\nidentity=i\nsize=1\netag="))
        assertNull(ResumeMarker.decode("version=1\nidentity=i\nsize=1\netag="))
        assertNull(ResumeMarker.decode("version=1\nurl=u\nsize=1\netag="))
    }

    @Test
    fun `resume marker matches only the same identity and consistent size`() {
        val marker = ResumeMarker("u", "id", 1000L, null)
        assertTrue(marker.matches("u", "id", 1000L))
        assertTrue("一方不知道总长时不作为否决条件", marker.matches("u", "id", 0L))
        assertFalse(marker.matches("u2", "id", 1000L))
        assertFalse(marker.matches("u", "id2", 1000L))
        assertFalse(marker.matches("u", "id", 999L))
    }

    private val latestTag = "CrateStack-20261216B"
    private val web = "https://github.com/lyf534631748/Ncrust/releases"
    private val apkName = "ncrust-android-universal-1.6.1.apk"
    private val officialApk = "$web/download/$latestTag/$apkName"
    private val digest = "0123456789abcdef".repeat(4)

    private fun asset(name: String, url: String = "$web/download/$latestTag/$name") =
        """{"id":98765,"name":"$name","browser_download_url":"$url","size":100,"digest":"sha256:$digest"}"""

    private fun latest(vararg assets: String) =
        """{"tag_name":"$latestTag","html_url":"https://example.invalid/","draft":false,"prerelease":false,
            |"published_at":"2026-12-16T01:36:26Z","body":"release notes","assets":[${assets.joinToString()}]}"""
            .trimMargin()

    @Test
    fun `latest is fetched anonymously from the fork ignoring next links and only compares that release`() {
        val release = latest(
            asset("ncrust-android-universal-1.6.0.apk"),
            asset(apkName),
            asset("ncrust-android-universal-9.0.apk.sha256"),
            asset("ncrust-android-arm64-v8a-9.0.apk"),
            asset("ncrust-android-universal-9.0.apk", "https://example.invalid/a.apk")
        )
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url.toString()
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("OK").code(200)
                .header("Link", "<https://api.github.com/history>; rel=\"next\"")
                .body(release.toResponseBody()).build()
        }.build()
        val result = fetchLatestRelease(client, AppVersion(1, 5, 0)) as CheckOutcome.Found
        assertEquals(listOf("https://api.github.com/repos/lyf534631748/Ncrust/releases/latest"), requests)
        assertEquals(AppVersion(1, 6, 1), result.info.version)
        assertEquals("98765", result.info.targetKey)
        assertEquals(100L, result.info.assetSize)
        assertEquals(digest, result.info.assetSha256)
        assertEquals(officialApk, result.info.assetUrl)
        assertEquals("$web/tag/$latestTag", result.info.releasePageUrl)
        assertEquals("https://gh-proxy.org/$officialApk", acceleratedAssetUrl(result.info))
    }

    @Test
    fun `only a comparable official APK at or below the installed version is up to date`() {
        val release = latest(asset(apkName))
        assertEquals(CheckOutcome.UpToDate, evaluateLatestRelease(200, release, AppVersion(1, 6, 1)))
        assertEquals(CheckOutcome.UpToDate, evaluateLatestRelease(200, release, AppVersion(1, 6, 2)))
        for (code in listOf(302, 403, 404, 429, 503)) {
            assertEquals("HTTP $code", CheckOutcome.Failed, evaluateLatestRelease(code, release, AppVersion(1)))
        }
        assertEquals(CheckOutcome.Failed, evaluateLatestRelease(200, release, null))
    }

    @Test
    fun `malformed latest and latest without an Android APK are inconclusive not up to date`() {
        val release = latest(asset(apkName))
        for (response in listOf(
            null, "", "not json", "{}", "[$release]", latest(),
            latest(asset("ncrust-windows-x86_64-9.0.msix")),
            latest(asset(apkName).replace("\"size\":100", "\"state\":\"new\",\"size\":100")),
            latest(asset(apkName).replace("\"size\":100", "\"state\":123,\"size\":100")),
            release.replace("\"draft\":false", "\"draft\":true"),
            release.replace("\"prerelease\":false", "\"prerelease\":true")
        )) {
            assertEquals(response, CheckOutcome.Failed, evaluateLatestRelease(200, response, AppVersion(1)))
        }
    }

    @Test
    fun `the accelerator only receives an exact public fork APK URL for the selected tag and name`() {
        val candidate = info("1.6.1", url = officialApk).copy(releaseTag = latestTag)
        assertEquals("https://gh-proxy.org/$officialApk", acceleratedAssetUrl(candidate))
        for (url in listOf(
            "$officialApk?token=secret", "$officialApk#fragment", " $officialApk",
            officialApk.replace("https:", "http:"), officialApk.replace("github.com", "github.com:443"),
            officialApk.replace("github.com", "user:pass@github.com"),
            officialApk.replace("github.com/", "github.com.evil.invalid/"),
            officialApk.replace(UPDATE_REPOSITORY, "GuitaristRin/Ncrust"),
            officialApk.replace("download/$latestTag", "latest/download"),
            officialApk.replace(latestTag, "$latestTag/%2e%2e/$latestTag"),
            officialApk.replace(apkName, "ncrust-android-universal-1.8.0.apk")
        )) assertNull(url, acceleratedAssetUrl(candidate.copy(assetUrl = url)))
        assertNull(acceleratedAssetUrl(candidate.copy(releaseTag = null)))
        assertNull(acceleratedAssetUrl(candidate.copy(assetName = "$apkName.sha256", assetUrl = "$officialApk.sha256")))
    }
}
