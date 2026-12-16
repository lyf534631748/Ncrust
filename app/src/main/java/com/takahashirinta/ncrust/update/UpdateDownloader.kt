package com.takahashirinta.ncrust.update

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** 用户取消下载（与网络失败区分开：取消不该提示「下载失败」）。 */
class DownloadCancelledException : IOException("下载已取消")

/** 断点只能用于同一路线、同一个官方资产 URL 和 id，不能用同名新包接旧包。 */
internal data class ResumeMarker(
    val url: String,
    val identity: String,
    val expectedSize: Long,
    val etag: String?
) {
    /** 只有 URL、身份一致，且双方都知道的总长相同时才允许续传。 */
    fun matches(url: String, identity: String, expectedSize: Long): Boolean {
        if (this.url != url) return false
        if (this.identity != identity) return false
        if (this.expectedSize > 0L && expectedSize > 0L && this.expectedSize != expectedSize) return false
        return true
    }

    fun encode(): String = buildString {
        append("version=1\n")
        append("url=").append(url).append('\n')
        append("identity=").append(identity).append('\n')
        append("size=").append(expectedSize).append('\n')
        append("etag=").append(etag.orEmpty()).append('\n')
    }

    companion object {
        fun decode(text: String?): ResumeMarker? {
            if (text.isNullOrBlank()) return null
            val map = HashMap<String, String>()
            for (line in text.lineSequence()) {
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                map[line.substring(0, eq)] = line.substring(eq + 1)
            }
            if (map["version"] != "1") return null
            val url = map["url"] ?: return null
            val identity = map["identity"] ?: return null
            val size = map["size"]?.toLongOrNull() ?: return null
            val etag = map["etag"]?.takeIf { it.isNotEmpty() }
            return ResumeMarker(url, identity, size, etag)
        }
    }
}

/** HTTP `Content-Range` 的解析结果；[total] 为 -1 表示服务端用 `*` 表示总量未知。 */
internal data class ContentRange(val start: Long, val end: Long, val total: Long)

/** 解析 `bytes <start>-<end>/<total>`；非法 / 缺失返回 null。 */
internal fun parseContentRange(header: String?): ContentRange? {
    if (header.isNullOrBlank()) return null
    val value = header.trim()
    if (!value.startsWith("bytes ", ignoreCase = true)) return null
    val rest = value.substringAfter(' ').trim()
    val slash = rest.indexOf('/')
    if (slash <= 0) return null
    val rangePart = rest.substring(0, slash)
    val totalPart = rest.substring(slash + 1).trim()
    val dash = rangePart.indexOf('-')
    if (dash <= 0) return null
    val start = rangePart.substring(0, dash).trim().toLongOrNull() ?: return null
    val end = rangePart.substring(dash + 1).trim().toLongOrNull() ?: return null
    val total = if (totalPart == "*") -1L else totalPart.toLongOrNull() ?: return null
    if (start < 0L || end < start || end == Long.MAX_VALUE || (totalPart != "*" && total <= end)) return null
    return ContentRange(start, end, total)
}

/** APK 下载：优先加速；仅传输失败时改走 GitHub，两个来源的残包永不拼接。 */
class UpdateDownloader internal constructor(
    private val directory: File,
    private val officialCalls: Call.Factory,
    private val acceleratorCalls: Call.Factory
) {
    constructor(directory: File) : this(directory, officialClient, acceleratorClient)

    @Volatile
    private var currentCall: Call? = null

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
        currentCall?.cancel()
    }

    internal fun download(info: UpdateInfo, onProgress: (Long, Long) -> Unit): File {
        val accelerated = acceleratedAssetUrl(info) ?: throw TransferFailed("不是官方 APK 链接")
        try {
            return downloadRoute(
                acceleratorCalls, accelerated, File(directory, "accelerated"), info.assetName,
                info.targetKey, info.assetSize, info.assetSha256, accelerated = true, onProgress = onProgress
            )
        } catch (_: TransferFailed) {
            checkCancelled() // 取消、磁盘写入等本地失败不触发网络回退。
        }
        // 只回退一次；使用原目录与元数据格式，已有的 GitHub 直连断点仍然有效。
        return downloadRoute(
            officialCalls, info.assetUrl, directory, info.assetName,
            info.targetKey, info.assetSize, info.assetSha256, accelerated = false, onProgress = onProgress
        )
    }

    /** 仅供本地 HTTP 测试绕过生产 URL 白名单。 */
    internal fun download(
        url: String,
        fileName: String,
        identity: String = url,
        expectedSize: Long = 0L,
        onProgress: (Long, Long) -> Unit
    ): File = downloadRoute(officialCalls, url, directory, fileName, identity, expectedSize,
        sha256 = null, accelerated = false, onProgress = onProgress)

    private fun downloadRoute(
        calls: Call.Factory,
        url: String,
        routeDirectory: File,
        fileName: String,
        identity: String,
        expectedSize: Long,
        sha256: String?,
        accelerated: Boolean,
        onProgress: (Long, Long) -> Unit
    ): File {
        checkCancelled()
        if (!routeDirectory.mkdirs() && !routeDirectory.isDirectory) throw IOException("下载目录不可用")
        val target = File(routeDirectory, fileName)
        val markerFile = File(routeDirectory, "$fileName.identity")
        val stored = readMarker(markerFile)?.takeIf { it.matches(url, identity, expectedSize) }
        val storedEtag = strongEtag(stored?.etag)
        val canResume = stored != null && target.isFile && (!accelerated || sha256 != null || storedEtag != null)
        var resumeFrom = if (canResume) target.length() else 0L
        if (expectedSize > 0L && resumeFrom >= expectedSize) {
            // 取消时可能已收齐。只有官方摘要能证明本地整包可复用，否则发完整 GET，不发必败的 Range。
            if (resumeFrom == expectedSize && sha256 != null && matchesSha256(target, sha256)) {
                checkCancelled()
                onProgress(resumeFrom, expectedSize)
                checkCancelled()
                return target
            }
            resumeFrom = 0L
        }
        var restarted = false

        while (true) {
            checkCancelled()
            val ifRange = storedEtag.takeIf { resumeFrom > 0L }
            try {
                execute(calls, url, resumeFrom, ifRange).use { response ->
                    checkCancelled()
                    if (response.code == 416 && resumeFrom > 0L) throw InvalidRange()
                    if (response.code != 200 && response.code != 206) throw TransferFailed("HTTP ${response.code}")
                    val body = response.body ?: throw TransferFailed("响应没有正文")
                    val contentType = body.contentType()
                    val encoding = response.header("Content-Encoding")
                    if ((encoding != null && !encoding.equals("identity", ignoreCase = true)) ||
                        contentType?.type == "text" || contentType?.type == "multipart" ||
                        contentType?.subtype == "json" || contentType?.subtype?.endsWith("+json") == true
                    ) throw TransferFailed("响应不是 APK 字节流")

                    val append = response.code == 206
                    val etag = strongEtag(response.header("ETag"))
                    val knownTotal = when {
                        expectedSize > 0L -> expectedSize
                        append -> stored?.expectedSize ?: 0L
                        else -> 0L
                    }
                    val contentLength = body.contentLength()
                    val total = if (append) {
                        val range = parseContentRange(response.headers("Content-Range").singleOrNull())
                            ?: throw InvalidRange()
                        // 开区间请求必须给出完整余量。不接受未知总长、错位、矛盾长度或变更的 ETag。
                        if (resumeFrom <= 0L || range.start != resumeFrom || range.total != range.end + 1 ||
                            (knownTotal > 0L && range.total != knownTotal) ||
                            (contentLength >= 0L && contentLength != range.total - resumeFrom) ||
                            (ifRange != null && response.header("ETag") != null && etag != ifRange) ||
                            (accelerated && sha256 == null && etag != ifRange)
                        ) throw InvalidRange()
                        range.total
                    } else {
                        if (response.header("Content-Range") != null ||
                            (knownTotal > 0L && contentLength >= 0L && contentLength != knownTotal)
                        ) throw TransferFailed("APK 响应长度异常")
                        if (knownTotal > 0L) knownTotal else contentLength.coerceAtLeast(0L)
                    }

                    val source = body.source()
                    if (!append && accelerated && !fromNetwork { source.rangeEquals(0L, ZIP_HEADER) }) {
                        throw TransferFailed("代理未返回 APK")
                    }
                    var downloaded = if (append) resumeFrom else 0L
                    FileOutputStream(target, append).use { out ->
                        // 200 先截断；206 确认同一路线 / 资产 / 续传位置后才追加。
                        markerFile.writeText(ResumeMarker(url, identity, total, etag ?: ifRange.takeIf { append }).encode())
                        onProgress(downloaded, total)
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            checkCancelled()
                            val read = fromNetwork { source.read(buffer) }
                            if (read < 0) break
                            if (total > 0L && read > total - downloaded) {
                                throw TransferFailed("响应超出 APK 长度")
                            }
                            out.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                    if (downloaded == 0L || (total > 0L && downloaded != total)) {
                        throw TransferFailed("下载不完整：$downloaded/$total")
                    }
                    if (sha256 != null && !matchesSha256(target, sha256)) {
                        // 文件不是这次官方 API 指定的资产，清空标记，不允许后续继续拼接。
                        markerFile.writeText("")
                        throw TransferFailed("APK SHA-256 不匹配")
                    }
                    checkCancelled()
                    return target
                }
            } catch (_: InvalidRange) {
                // 错误 Range 不写入正文；下次从头请求，避免 416 永远卡在同一断点。
                if (resumeFrom > 0L) markerFile.writeText("")
                // 直连最多从头重下一次；代理不可信时立即换回 GitHub。
                if (accelerated || restarted || resumeFrom <= 0L) throw TransferFailed("续传响应无效")
                resumeFrom = 0L
                restarted = true
            } finally {
                currentCall = null
            }
        }
    }

    private fun execute(calls: Call.Factory, url: String, resumeFrom: Long, ifRange: String?): Response {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", UpdateService.USER_AGENT)
            .header("Accept", "application/octet-stream")
            .header("Accept-Encoding", "identity")
        if (resumeFrom > 0L) {
            builder.header("Range", "bytes=$resumeFrom-")
            if (ifRange != null) builder.header("If-Range", ifRange)
        }
        val call = calls.newCall(builder.build())
        currentCall = call
        if (cancelled) call.cancel()
        checkCancelled()
        return fromNetwork { call.execute() }
    }

    private fun checkCancelled() {
        if (cancelled) throw DownloadCancelledException()
    }

    private inline fun <T> fromNetwork(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        checkCancelled()
        throw TransferFailed("APK 传输失败", e)
    }

    private fun matchesSha256(file: File, expected: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkCancelled()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }

    private fun readMarker(file: File): ResumeMarker? = if (!file.isFile) null else
        ResumeMarker.decode(runCatching { file.readText() }.getOrNull())

    private class TransferFailed(message: String, cause: IOException? = null) : IOException(message, cause)
    private class InvalidRange : Exception()

    private companion object {
        val ZIP_HEADER = okio.ByteString.of(0x50, 0x4b, 0x03, 0x04)

        fun strongEtag(value: String?): String? = value?.takeIf {
            it.length >= 2 && it.first() == '"' && it.last() == '"' &&
                it.substring(1, it.lastIndex).all { char -> char == '!' || char in '#'..'~' }
        }

        // 独立匿名 client，不复用 RetrofitClient，不携带 Cookie 或 Authorization。
        val officialClient = OkHttpClient.Builder()
            .followSslRedirects(false) // GitHub 的 HTTPS 资产 CDN 跳转仍可跟随。
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        val acceleratorClient = officialClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false) // 供应商在服务端跟随 GitHub 跳转；不要跟随代理指定的 URL。
            .build()
    }
}
