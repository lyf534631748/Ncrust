package com.takahashirinta.ncrust.update

import com.google.gson.JsonObject

/** 一次可用更新：目标版本、要下载的 APK，以及更新页要展示的元数据。 */
data class UpdateInfo(
    val version: AppVersion,
    val assetName: String,
    val assetUrl: String,
    val assetSize: Long,
    val releaseTag: String?,
    val releasePageUrl: String?,
    val publishedAt: String?,
    val body: String?,
    /** 同 URL、同名资产可以被替换；资产 id 才是稳定身份。 */
    val assetId: String? = null,
    /** GitHub 官方 API 提供的 SHA-256；旧记录可能没有。不替代应用签名校验。 */
    val assetSha256: String? = null
)

/** 更新页只认当前资产的进度和已下载文件，资产 id 缺失才用官方 URL。 */
val UpdateInfo.targetKey: String get() = assetId ?: assetUrl

/** 两份 [UpdateInfo] 是否指向同一个资产（同一目标）。 */
fun UpdateInfo.matchesTarget(other: UpdateInfo): Boolean = targetKey == other.targetKey

/** 只比较 GitHub Latest 这一班里的 Android 通用 APK。树 API 不受 R8 反射裁剪影响。 */
internal object UpdateChecker {
    private val apkName = Regex("ncrust-android-universal-([vV]?[0-9.]+)\\.[aA][pP][kK]")
    private val sha256 = Regex("sha256:([0-9a-fA-F]{64})")

    fun apkVersion(name: String): AppVersion? =
        apkName.matchEntire(name)?.groupValues?.get(1)?.let(AppVersion::parseOrNull)

    fun findInRelease(release: JsonObject): UpdateInfo? {
        if (!release.isPublicRelease()) return null
        val tag = release.stringOrNull("tag_name") ?: return null
        val assets = release.get("assets")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        var best: UpdateInfo? = null
        for (element in assets) {
            if (!element.isJsonObject) continue
            val asset = element.asJsonObject
            val name = asset.stringOrNull("name") ?: continue
            val version = apkVersion(name) ?: continue
            val url = asset.stringOrNull("browser_download_url") ?: continue
            if (!officialAssetUrl(url, tag, name)) continue
            if (asset.has("state") && asset.stringOrNull("state") != "uploaded") continue
            if (best == null || version > best.version) {
                best = UpdateInfo(
                    version = version,
                    assetName = name,
                    assetUrl = url,
                    assetSize = asset.scalarOrNull("size")?.asString?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                    releaseTag = tag,
                    releasePageUrl = officialReleasePage(tag),
                    publishedAt = release.stringOrNull("published_at"),
                    body = release.stringOrNull("body"),
                    assetId = asset.scalarOrNull("id")?.takeIf { it.isNumber || it.isString }
                        ?.asString?.takeIf { it.isNotBlank() },
                    assetSha256 = asset.stringOrNull("digest")?.let { sha256.matchEntire(it) }
                        ?.groupValues?.get(1)?.lowercase()
                )
            }
        }
        return best
    }

    private fun JsonObject.isPublicRelease(): Boolean = listOf("draft", "prerelease").all { flag ->
        scalarOrNull(flag)?.let { it.isBoolean && !it.asBoolean } == true
    }

    private fun JsonObject.scalarOrNull(name: String) =
        get(name)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive

    private fun JsonObject.stringOrNull(name: String): String? =
        scalarOrNull(name)?.takeIf { it.isString }?.asString
}
