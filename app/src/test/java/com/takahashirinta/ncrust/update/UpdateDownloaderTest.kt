package com.takahashirinta.ncrust.update

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Collections

/**
 * 直连断点用本地 HTTP 服务验证，代理路由与异常响应用 OkHttp 拦截器注入，
 * 不访问第三方网络。两种测试都经过实际下载与落盘路径。
 *
 * 覆盖：整包下载、带元数据的续传（206）、服务端不认 Range（200，必须整体覆盖）、
 * 本地残留过大（416，清掉重来）、**无元数据 / 身份不符的残包按安全路径重下**、
 * **206 的 Content-Range 起点不匹配时不得拼接**、**If-Range 不符时整体覆盖**，
 * 以及「取消不算网络失败」。
 *
 * 用 `ServerSocket` 手写最小 HTTP/1.1 而不是 `com.sun.net.httpserver`：Android 单测的
 * 编译类路径里没有 `jdk.httpserver` 模块（android.jar 当 bootclasspath）。
 */
class UpdateDownloaderTest {

    private val body = ByteArray(1000) { (it % 251).toByte() }
    private val swappedBody = ByteArray(body.size) { ((it * 7 + 3) % 251).toByte() }

    private lateinit var directory: File
    private lateinit var server: TinyHttpServer

    private val fileName = "ncrust-android-universal-1.4.0.apk"

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("ncrust-update-test").toFile()
        server = TinyHttpServer(body)
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
        directory.deleteRecursively()
    }

    private fun url(path: String) = "http://127.0.0.1:${server.port}$path"

    private fun target() = File(directory, fileName)

    /** 写一份与当前请求身份吻合的续传元数据，等价于「上次下载到一半时留下的残包」。 */
    private fun writeMarker(
        identity: String = url("/asset.apk"),
        size: Long = 0L,
        etag: String? = null
    ) {
        File(directory, "$fileName.identity").writeText(
            ResumeMarker(url("/asset.apk"), identity, size, etag).encode()
        )
    }

    @Test
    fun `downloads the whole file and reports progress`() {
        val progress = mutableListOf<Pair<Long, Long>>()
        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { done, total ->
            progress += done to total
        }

        assertArrayEquals(body, file.readBytes())
        assertNull("首次下载不该带 Range", server.rangeHeaders.single())
        assertEquals(body.size.toLong(), progress.last().first)
        assertEquals(body.size.toLong(), progress.last().second)
    }

    @Test
    fun `an interrupted first download preserves its response identity for resume`() {
        server.etag = "\"same-etag\""
        server.truncateAfterBytes = 400

        assertThrows(IOException::class.java) {
            UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        }
        assertEquals(400L, target().length())
        val marker = ResumeMarker.decode(File(directory, "$fileName.identity").readText())!!
        assertEquals("\"same-etag\"", marker.etag)
        assertEquals(body.size.toLong(), marker.expectedSize)

        server.truncateAfterBytes = null
        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals(listOf(null, "bytes=400-"), server.rangeHeaders)
        assertEquals(listOf(null, "\"same-etag\""), server.ifRangeHeaders)
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `a second interruption resumes from all bytes received across both attempts`() {
        server.etag = "\"same-etag\""
        server.truncateAfterBytes = 400
        assertThrows(IOException::class.java) {
            UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        }

        // 206 没有重发 ETag 时，仍应保留首个响应留下的 If-Range。
        server.etag = null
        server.truncateAfterBytes = 200
        assertThrows(IOException::class.java) {
            UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        }
        assertEquals(600L, target().length())

        server.etag = "\"same-etag\""
        server.truncateAfterBytes = null
        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals(listOf(null, "bytes=400-", "bytes=600-"), server.rangeHeaders)
        assertEquals(listOf(null, "\"same-etag\"", "\"same-etag\""), server.ifRangeHeaders)
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `failure before receiving headers leaves a trusted partial and marker intact`() {
        target().writeBytes(body.copyOfRange(0, 400))
        writeMarker(size = body.size.toLong(), etag = "\"same-etag\"")
        val markerFile = File(directory, "$fileName.identity")
        val markerBefore = markerFile.readText()
        server.disconnectBeforeHeaders = true

        assertThrows(IOException::class.java) {
            UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        }

        assertEquals(markerBefore, markerFile.readText())
        assertArrayEquals(body.copyOfRange(0, 400), target().readBytes())
        server.disconnectBeforeHeaders = false
        server.etag = "\"same-etag\""
        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        assertEquals("bytes=400-", server.rangeHeaders.last())
        assertEquals("\"same-etag\"", server.ifRangeHeaders.last())
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `cancelling after receiving bytes preserves resume metadata`() {
        server.etag = "\"same-etag\""
        server.truncateAfterBytes = 400
        val downloader = UpdateDownloader(directory)

        assertThrows(DownloadCancelledException::class.java) {
            downloader.download(url("/asset.apk"), fileName) { done, _ ->
                if (done > 0L) downloader.cancel()
            }
        }
        assertEquals(400L, target().length())

        server.truncateAfterBytes = null
        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }
        assertEquals(listOf(null, "bytes=400-"), server.rangeHeaders)
        assertEquals(listOf(null, "\"same-etag\""), server.ifRangeHeaders)
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `a short 200 response cannot override the known asset size`() {
        server.body = body.copyOfRange(0, 400)

        assertThrows(IOException::class.java) {
            UpdateDownloader(directory).download(
                url("/asset.apk"), fileName, expectedSize = body.size.toLong()
            ) { _, _ -> }
        }
    }

    @Test
    fun `Content-Range rejects negative reversed and out of total bounds`() {
        for (header in listOf(
            "bytes -1-999/1000", "bytes 400--1/1000", "bytes 999-400/1000",
            "bytes 400-1000/1000", "bytes 400-999/-1", "bytes 400-999/0"
        )) {
            assertNull(header, parseContentRange(header))
        }
    }

    @Test
    fun `resumes from the bytes already on disk when the identity matches`() {
        target().writeBytes(body.copyOfRange(0, 400))
        writeMarker()

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals("bytes=400-", server.rangeHeaders.single())
        assertArrayEquals("续传后必须是完整包，不能少前面 400 字节", body, file.readBytes())
    }

    @Test
    fun `restarts when the server ignores the range request`() {
        server.honorRange = false
        target().writeBytes(ByteArray(400) { 0x7F })
        writeMarker()

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals("bytes=400-", server.rangeHeaders.single())
        assertArrayEquals("服务端回 200 时必须整体覆盖，不能把旧字节拼在前面", body, file.readBytes())
    }

    @Test
    fun `clears a stale partial file when the server answers 416`() {
        // 本地残留比服务端那份还大（班次里的资产被换过）：416 → 删掉重下。
        target().writeBytes(ByteArray(2000) { 0x11 })
        writeMarker(size = 2000L)

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals(listOf("bytes=2000-", null), server.rangeHeaders)
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `redownloads a legacy partial file that has no metadata`() {
        // 早期版本留下的残包没有元数据：身份无从校验 → 只能安全重下，绝不拼接。
        target().writeBytes(ByteArray(400) { 0x7F })

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertNull("无元数据残包必须整包重下，不发 Range", server.rangeHeaders.single())
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `redownloads when the asset identity changed under the same name`() {
        // 同名原地换包：URL、文件名和字节数均不变，只有资产身份换了。
        target().writeBytes(body.copyOfRange(0, 400))
        File(directory, "$fileName.identity").writeText(
            ResumeMarker(url("/asset.apk"), "asset-1", body.size.toLong(), null).encode()
        )
        server.body = swappedBody

        val file = UpdateDownloader(directory).download(
            url = url("/asset.apk"),
            fileName = fileName,
            identity = "asset-2",
            expectedSize = swappedBody.size.toLong()
        ) { _, _ -> }

        assertNull("身份变了就不能续传", server.rangeHeaders.single())
        assertArrayEquals("必须拿到换包后的完整新包", swappedBody, file.readBytes())
    }

    @Test
    fun `restarts when the 206 Content-Range start does not match the request`() {
        target().writeBytes(body.copyOfRange(0, 400))
        writeMarker()
        server.mangleRangeStart = true

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        // 第一次带 Range、被谎报起点 → 清掉重下（第二次不带 Range）。
        assertEquals(listOf("bytes=400-", null), server.rangeHeaders)
        assertArrayEquals("谎报 Content-Range 的残包必须丢弃", body, file.readBytes())
    }

    @Test
    fun `redownloads when If-Range does not match`() {
        target().writeBytes(body.copyOfRange(0, 400))
        writeMarker(etag = "\"old-etag\"")
        server.etag = "\"new-etag\""
        server.honorIfRange = true

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals("\"old-etag\"", server.ifRangeHeaders.single())
        assertArrayEquals("If-Range 不符时服务端回 200，必须整体覆盖", body, file.readBytes())
    }

    @Test
    fun `resumes when If-Range matches`() {
        target().writeBytes(body.copyOfRange(0, 400))
        writeMarker(etag = "\"same-etag\"")
        server.etag = "\"same-etag\""
        server.honorIfRange = true

        val file = UpdateDownloader(directory).download(url("/asset.apk"), fileName) { _, _ -> }

        assertEquals("\"same-etag\"", server.ifRangeHeaders.single())
        assertEquals("bytes=400-", server.rangeHeaders.single())
        assertArrayEquals(body, file.readBytes())
    }

    @Test
    fun `a cancel is not reported as a network failure`() {
        val downloader = UpdateDownloader(directory)
        downloader.cancel()

        assertThrows(DownloadCancelledException::class.java) {
            downloader.download(url("/asset.apk"), fileName) { _, _ -> }
        }
    }

    @Test
    fun `creates the target directory when missing`() {
        val nested = File(directory, "updates")
        val file = UpdateDownloader(nested).download(url("/asset.apk"), fileName) { _, _ -> }

        assertTrue(nested.isDirectory)
        assertArrayEquals(body, file.readBytes())
    }

    private val apk = body.copyOf().apply {
        this[0] = 0x50
        this[1] = 0x4B
        this[2] = 0x03
        this[3] = 0x04
    }
    private val tag = "CrateStack-20261216B"
    private val officialUrl = "https://github.com/lyf534631748/Ncrust/releases/download/$tag/$fileName"
    private val acceleratedUrl = "https://gh-proxy.org/$officialUrl"

    private fun candidate(withDigest: Boolean = true) = UpdateInfo(
        version = AppVersion(1, 4, 0), assetName = fileName, assetUrl = officialUrl,
        assetSize = apk.size.toLong(), releaseTag = tag, releasePageUrl = null, publishedAt = null,
        body = null, assetId = "42", assetSha256 = if (withDigest) {
            MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
        } else null
    )

    private fun routedDownloader(
        official: (Request) -> Response = { error("Unexpected GitHub request") },
        accelerator: (Request) -> Response
    ) = UpdateDownloader(
        directory,
        OkHttpClient.Builder().addInterceptor { official(it.request()) }.build(),
        OkHttpClient.Builder().addInterceptor { accelerator(it.request()) }.build()
    )

    private fun Request.response(
        code: Int = 200,
        bytes: ByteArray = apk,
        contentType: String = "application/octet-stream",
        vararg headers: Pair<String, String>
    ): Response = Response.Builder().request(this).protocol(Protocol.HTTP_1_1).message("test").code(code)
        .body(bytes.toResponseBody(contentType.toMediaType()))
        .apply { headers.forEach { (name, value) -> header(name, value) } }.build()

    private fun seedPartial(routeDirectory: File, url: String, prefix: ByteArray, etag: String) {
        check(routeDirectory.isDirectory || routeDirectory.mkdirs())
        File(routeDirectory, fileName).writeBytes(prefix)
        File(routeDirectory, "$fileName.identity").writeText(
            ResumeMarker(url, "42", apk.size.toLong(), etag).encode()
        )
    }

    @Test
    fun `accelerates only the official APK without credential headers and verifies its digest`() {
        val downloader = routedDownloader { request ->
            assertEquals(acceleratedUrl, request.url.toString())
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            assertNull(request.header("Range"))
            assertEquals("identity", request.header("Accept-Encoding"))
            request.response()
        }
        assertArrayEquals(apk, downloader.download(candidate()) { _, _ -> }.readBytes())
    }

    @Test
    fun `unsafe asset never reaches either download route`() {
        val downloader = routedDownloader { error("Unexpected accelerator request") }
        assertThrows(IOException::class.java) {
            downloader.download(candidate().copy(assetUrl = "$officialUrl?private=token")) { _, _ -> }
        }
    }

    @Test
    fun `accelerator unavailability falls back once and uses only the existing direct checkpoint`() {
        val acceleratedDir = File(directory, "accelerated")
        val proxyPrefix = ByteArray(400) { 0x6B }
        seedPartial(acceleratedDir, acceleratedUrl, proxyPrefix, "\"proxy\"")
        seedPartial(directory, officialUrl, apk.copyOf(210), "\"official\"")
        val requests = mutableListOf<String>()
        val downloader = routedDownloader(official = { request ->
            requests += request.url.toString()
            assertEquals("bytes=210-", request.header("Range"))
            assertEquals("\"official\"", request.header("If-Range"))
            request.response(206, apk.copyOfRange(210, apk.size), "application/octet-stream",
                "Content-Range" to "bytes 210-999/1000")
        }) { request ->
            requests += request.url.toString()
            assertEquals("bytes=400-", request.header("Range"))
            assertEquals("\"proxy\"", request.header("If-Range"))
            throw IOException("proxy timeout")
        }
        assertArrayEquals(apk, downloader.download(candidate()) { _, _ -> }.readBytes())
        assertEquals(listOf(acceleratedUrl, officialUrl), requests)
        assertArrayEquals(proxyPrefix, File(acceleratedDir, fileName).readBytes())
    }

    @Test
    fun `invalid accelerator ranges fall back without appending any bytes`() {
        val acceleratedDir = File(directory, "accelerated")
        val prefix = apk.copyOf(400)
        for (header in listOf("bytes 401-999/1000", "bytes 400-999/*", "bytes 400-999/1001", "bytes 400-998/999")) {
            seedPartial(acceleratedDir, acceleratedUrl, prefix, "\"proxy\"")
            var officialRequests = 0
            val downloader = routedDownloader(official = { request ->
                officialRequests++
                assertNull(request.header("Range"))
                assertNull(request.header("If-Range"))
                request.response()
            }) { request ->
                assertEquals("bytes=400-", request.header("Range"))
                request.response(206, apk.copyOfRange(400, apk.size), "application/octet-stream",
                    "Content-Range" to header)
            }
            assertArrayEquals(apk, downloader.download(candidate()) { _, _ -> }.readBytes())
            assertEquals(1, officialRequests)
            assertArrayEquals(prefix, File(acceleratedDir, fileName).readBytes())
            // 下一轮不把上次的官方整包当成这次的预先下载结果。
            target().writeBytes(byteArrayOf())
        }
    }

    @Test
    fun `proxy 206 must honor strong If Range when no official digest is available`() {
        val acceleratedDir = File(directory, "accelerated")
        val prefix = apk.copyOf(400)
        seedPartial(acceleratedDir, acceleratedUrl, prefix, "\"proxy-old\"")
        val downloader = routedDownloader(official = { it.response() }) { request ->
            assertEquals("\"proxy-old\"", request.header("If-Range"))
            request.response(206, apk.copyOfRange(400, apk.size), "application/octet-stream",
                "Content-Range" to "bytes 400-999/1000", "ETag" to "\"proxy-new\"")
        }
        assertEquals(target(), downloader.download(candidate(withDigest = false)) { _, _ -> })
        assertArrayEquals(prefix, File(acceleratedDir, fileName).readBytes())
    }

    @Test
    fun `proxy 200 replaces its partial while correct 206 resumes its partial`() {
        val acceleratedDir = File(directory, "accelerated")
        for (honorRange in listOf(false, true)) {
            seedPartial(acceleratedDir, acceleratedUrl,
                if (honorRange) apk.copyOf(400) else ByteArray(400), "\"proxy\"")
            val downloader = routedDownloader { request ->
                assertEquals("bytes=400-", request.header("Range"))
                if (honorRange) request.response(206, apk.copyOfRange(400, apk.size), "application/octet-stream",
                    "Content-Range" to "bytes 400-999/1000", "ETag" to "\"proxy\"")
                else request.response()
            }
            assertArrayEquals(apk, downloader.download(candidate()) { _, _ -> }.readBytes())
        }
    }

    @Test
    fun `proxy HTTP error HTML redirect raw error page or wrong digest falls back to direct`() {
        val wrongApk = apk.copyOf().apply { this[lastIndex] = 1 }
        for (scenario in listOf<(Request) -> Response>(
            { it.response(404) },
            { it.response(302, byteArrayOf(), "text/html", "Location" to "https://example.invalid/elsewhere") },
            { it.response(200, apk, "text/html") },
            { it.response(200, ByteArray(apk.size)) },
            { it.response(200, wrongApk) }
        )) {
            var officialRequests = 0
            val downloader = routedDownloader(official = {
                officialRequests++
                it.response()
            }, accelerator = scenario)
            assertArrayEquals(apk, downloader.download(candidate()) { _, _ -> }.readBytes())
            assertEquals(1, officialRequests)
            target().writeBytes(byteArrayOf())
        }
    }

    @Test
    fun `cancellation does not trigger a new official download and a complete verified asset can be reused`() {
        val downloader = routedDownloader { it.response() }
        assertThrows(DownloadCancelledException::class.java) {
            downloader.download(candidate()) { done, _ -> if (done > 0L) downloader.cancel() }
        }
        val retry = routedDownloader { error("Complete matching asset should not require a request") }
        assertArrayEquals(apk, retry.download(candidate()) { _, _ -> }.readBytes())
    }

    @Test
    fun `proxy 416 invalidates only its checkpoint and retry starts a new proxy transfer`() {
        val acceleratedDir = File(directory, "accelerated")
        seedPartial(acceleratedDir, acceleratedUrl, apk.copyOf(400), "\"proxy\"")
        val first = routedDownloader(official = { it.response(503) }) { request ->
            assertEquals("bytes=400-", request.header("Range"))
            request.response(416)
        }
        assertThrows(IOException::class.java) { first.download(candidate()) { _, _ -> } }
        val retry = routedDownloader { request ->
            assertNull(request.header("Range"))
            request.response()
        }
        assertArrayEquals(apk, retry.download(candidate()) { _, _ -> }.readBytes())
    }

    @Test
    fun `local write failure does not trigger the official download`() {
        File(directory, "accelerated").writeText("not a directory")
        val downloader = routedDownloader { error("Unexpected accelerator request") }
        assertThrows(IOException::class.java) { downloader.download(candidate()) { _, _ -> } }
    }

    /**
     * 最小 HTTP/1.1 服务：GET 就回整份 body（或按 Range 回 206 / 416）。
     * 每个响应都带 `Connection: close` 并关掉 socket，省得处理 keep-alive。
     */
    private class TinyHttpServer(initialBody: ByteArray) {

        private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        private val thread = Thread(::loop).apply { isDaemon = true }

        /** 可换：模拟同名原地换包。 */
        @Volatile
        var body: ByteArray = initialBody

        /** 服务端当前内容的 ETag（null = 不发 ETag / 不认 If-Range）。 */
        @Volatile
        var etag: String? = null

        val rangeHeaders: MutableList<String?> = Collections.synchronizedList(mutableListOf())
        val ifRangeHeaders: MutableList<String?> = Collections.synchronizedList(mutableListOf())

        /** false = 假装不认 Range（永远回 200 + 整包），用来验证客户端会整体覆盖。 */
        @Volatile
        var honorRange = true

        /** true = 回 206 时谎报 Content-Range 起点，用来验证客户端不拼接不可信的残包。 */
        @Volatile
        var mangleRangeStart = false

        /** true = 认 If-Range：与当前 ETag 不符就回 200 + 整包。 */
        @Volatile
        var honorIfRange = false

        /** 发出完整 Content-Length，但只写这些字节就断开连接。 */
        @Volatile
        var truncateAfterBytes: Int? = null

        @Volatile
        var disconnectBeforeHeaders = false

        val port: Int get() = socket.localPort

        fun start() = thread.start()

        fun stop() {
            runCatching { socket.close() }
        }

        private fun loop() {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    return
                }
                runCatching { handle(client) }
            }
        }

        private fun handle(client: Socket) {
            client.use { s ->
                val reader = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                if (reader.readLine() == null) return
                var range: String? = null
                var ifRange: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        range = line.substringAfter(':').trim()
                    } else if (line.startsWith("If-Range:", ignoreCase = true)) {
                        ifRange = line.substringAfter(':').trim()
                    }
                }
                rangeHeaders += range
                ifRangeHeaders += ifRange
                if (disconnectBeforeHeaders) return

                val serverBody = body
                var start = if (honorRange) {
                    range?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                } else {
                    0
                }
                // If-Range 与当前 ETag 不符 → 服务端忽略 Range，回整包。
                if (honorIfRange && ifRange != null && (etag == null || ifRange != etag)) {
                    start = 0
                }

                val out = s.getOutputStream()
                if (honorRange && start >= serverBody.size) {
                    out.write(
                        ("HTTP/1.1 416 Range Not Satisfiable\r\n" +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n")
                            .toByteArray(Charsets.ISO_8859_1)
                    )
                    out.flush()
                    return
                }

                val slice = serverBody.copyOfRange(start, serverBody.size)
                val reportedStart = if (start > 0 && mangleRangeStart) start + 7 else start
                val header = buildString {
                    append(if (start > 0) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Content-Length: ${slice.size}\r\n")
                    if (etag != null) append("ETag: $etag\r\n")
                    if (start > 0) {
                        append("Content-Range: bytes $reportedStart-${serverBody.size - 1}/${serverBody.size}\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.ISO_8859_1))
                out.write(slice, 0, truncateAfterBytes?.coerceAtMost(slice.size) ?: slice.size)
                out.flush()
            }
        }
    }
}
