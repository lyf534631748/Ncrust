package com.takahashirinta.ncrust.update

import com.google.gson.JsonParser
import okhttp3.Call
import okhttp3.Request
import java.io.IOException

internal const val UPDATE_REPOSITORY = "lyf534631748/Ncrust"
private const val LATEST_RELEASE_API = "https://api.github.com/repos/$UPDATE_REPOSITORY/releases/latest"
private const val RELEASES_WEB = "https://github.com/$UPDATE_REPOSITORY/releases"
private const val ACCELERATOR = "https://gh-proxy.org/"

// Ncrust 班次 / 版本 tag 使用单个安全的路径段。不要把查询串、签名 URL、任意主机或
// 可二次解码的路径发给代理；只接受与 release tag 及选中资产名完全一致的公开直链。
private val releaseTagPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")

internal fun officialAssetUrl(url: String, tag: String?, name: String): Boolean =
    tag != null && releaseTagPattern.matches(tag) && UpdateChecker.apkVersion(name) != null &&
        url == "$RELEASES_WEB/download/$tag/$name"

internal fun officialReleasePage(tag: String): String = "$RELEASES_WEB/tag/$tag"

internal fun acceleratedAssetUrl(info: UpdateInfo): String? =
    if (officialAssetUrl(info.assetUrl, info.releaseTag, info.assetName)) ACCELERATOR + info.assetUrl else null

internal fun fetchLatestRelease(calls: Call.Factory, current: AppVersion?): CheckOutcome {
    if (current == null) return CheckOutcome.Failed
    val request = Request.Builder()
        .url(LATEST_RELEASE_API)
        .header("User-Agent", UpdateService.USER_AGENT)
        .header("Accept", "application/vnd.github+json")
        .build()
    return try {
        calls.newCall(request).execute().use { response ->
            val body = if (response.code == 200) response.body?.string() else null
            evaluateLatestRelease(response.code, body, current)
        }
    } catch (_: IOException) {
        CheckOutcome.Failed
    }
}

/** 只解释 GitHub 指定的 Latest；不扫描旧班次，也不把无法确认的结果当作「已最新」。 */
internal fun evaluateLatestRelease(code: Int, body: String?, current: AppVersion?): CheckOutcome {
    // 404 既可能没有公开的 Latest，也可能是仓库不存在或不可见；保留上次发现的结果。
    if (code != 200 || body.isNullOrBlank() || current == null) return CheckOutcome.Failed
    val json = runCatching { JsonParser.parseString(body) }.getOrNull()
    if (json == null || !json.isJsonObject) return CheckOutcome.Failed
    // Latest 没有可用的 Android APK（例如只发布了 Windows）不能证明 Android 已最新。
    val info = UpdateChecker.findInRelease(json.asJsonObject) ?: return CheckOutcome.Failed
    return if (info.version > current) CheckOutcome.Found(info) else CheckOutcome.UpToDate
}
