package com.takahashirinta.ncrust.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * 听歌本地缓存管理器：基于 Media3 [SimpleCache] 与 [AdjustableLruCacheEvictor] 实现按歌曲 + 音质
 * 的磁盘 LRU 缓存。
 *
 * 关键设计：
 * - 网易云音频直链带时效签名，每次取链 URL 都会变化；因此以 `song_<songId>_<level>` 作为稳定缓存键，
 *   重播同一首歌时直接命中本地磁盘，不再重复下载。
 * - 45 秒试听片段通过 `nocache:` 前缀绕过写入，防止非会员时期的试听片段污染缓存。
 * - 设置页调整最大缓存上限时即时触发 LRU 淘汰，无需重启播放器。
 */
@OptIn(UnstableApi::class)
object AudioCacheManager {
    private const val TAG = "AudioCacheManager"
    private const val PREFS_NAME = "ncrust_settings"
    private const val KEY_MAX_CACHE_MB = "audio_cache_max_mb"
    private const val CACHE_DIR_NAME = "audio_cache"
    private const val NOCACHE_PREFIX = "nocache:"
    private const val MB_TO_BYTES = 1024L * 1024L

    const val DEFAULT_MAX_CACHE_MB = 512

    /** 设置页可选的缓存上限档位（MB），0 表示关闭听歌缓存。 */
    val MAX_CACHE_PRESETS_MB: List<Int> = listOf(0, 256, 512, 1024, 2048, 4096)

    @Volatile
    private var simpleCache: SimpleCache? = null
    @Volatile
    private var evictor: AdjustableLruCacheEvictor? = null
    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    fun getMaxCacheMb(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getInt(KEY_MAX_CACHE_MB, DEFAULT_MAX_CACHE_MB)
        return if (saved in MAX_CACHE_PRESETS_MB) saved else DEFAULT_MAX_CACHE_MB
    }

    fun getMaxCacheIndex(context: Context): Int {
        val mb = getMaxCacheMb(context)
        return MAX_CACHE_PRESETS_MB.indexOf(mb).coerceAtLeast(0)
    }

    /**
     * 更新最大缓存上限（MB）并立即按 LRU 淘汰超额数据；设为 0 时清空已有音频缓存。
     */
    @Synchronized
    fun setMaxCacheMb(context: Context, maxMb: Int) {
        val normalized = if (maxMb in MAX_CACHE_PRESETS_MB) maxMb else DEFAULT_MAX_CACHE_MB
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MAX_CACHE_MB, normalized)
            .apply()

        val newBytes = normalized.toLong() * MB_TO_BYTES
        val activeCache = simpleCache
        val activeEvictor = evictor
        if (activeEvictor != null) {
            activeEvictor.updateMaxBytes(activeCache, newBytes)
            if (newBytes == 0L && activeCache != null) {
                clearLocked(activeCache)
            }
        } else if (newBytes == 0L) {
            // SimpleCache 尚未打开时直接清理残留缓存目录。
            runCatching { cacheDir(context).deleteRecursively() }
        }
    }

    /** 生成与时效 URL 解耦的稳定缓存键；不可缓存项（如 VIP 试听片段）打上绕过前缀。 */
    fun cacheKey(songId: Long, level: String, cacheable: Boolean = true): String {
        if (!cacheable || songId <= 0L) return "$NOCACHE_PREFIX$songId"
        val tier = level.ifBlank { "default" }
        return "song_${songId}_$tier"
    }

    /** 全量命中本地缓存时的合成 URI（CacheDataSource 全量由本地满足，不会发起真实网络请求）。 */
    fun cachedSyntheticUri(songId: Long, level: String): String =
        "https://cache.ncrust.local/song/$songId/${level.ifBlank { "default" }}"

    /**
     * 判断该歌曲在指定音质档是否已完整落盘，可直接本地起播而无需再次向网易云取链。
     */
    fun isFullyCached(context: Context, songId: Long, level: String): Boolean {
        if (songId <= 0L || getMaxCacheMb(context) <= 0) return false
        return runCatching {
            val cache = getOrCreateCache(context)
            val key = cacheKey(songId, level, cacheable = true)
            val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
            length > 0L && length != C.LENGTH_UNSET.toLong() && cache.isCached(key, 0L, length)
        }.getOrDefault(false)
    }

    /** 播放/解码出错时驱逐对应歌曲缓存，防止损坏或截断的缓存片段反复触发错误。 */
    fun evictSong(context: Context, songId: Long, level: String) {
        if (songId <= 0L) return
        val activeCache = simpleCache ?: return
        val key = cacheKey(songId, level, cacheable = true)
        runCatching { activeCache.removeResource(key) }
            .onFailure { Log.w(TAG, "evictSong failed for $key", it) }
    }

    /** 返回当前音频缓存已占用的字节数。 */
    fun usedBytes(context: Context): Long {
        simpleCache?.let { return it.cacheSpace }
        val dir = cacheDir(context)
        return if (dir.exists()) folderSize(dir) else 0L
    }

    /** 安全清空全部音频缓存（通过 SimpleCache API 逐项删除，避免破坏运行中的缓存索引）。 */
    @Synchronized
    fun clear(context: Context) {
        val activeCache = simpleCache
        if (activeCache != null) {
            clearLocked(activeCache)
        } else {
            runCatching { cacheDir(context).deleteRecursively() }
        }
    }

    /**
     * 提供给 ExoPlayer `DefaultMediaSourceFactory` 的数据源工厂：
     * - 缓存开启且为可缓存曲目时，自动先读本地缓存并在流式播放的同时增量落盘；
     * - 缓存关闭（上限=0）或标记 `nocache:`（试听片段）时直连 HTTP 上游，不写入磁盘。
     */
    fun dataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val upstreamFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val cache = getOrCreateCache(appContext)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        return DataSource.Factory {
            RoutingAudioDataSource(
                cacheFactory = cacheDataSourceFactory,
                directFactory = upstreamFactory,
                isCacheEnabled = { (evictor?.maxBytes() ?: 0L) > 0L },
            )
        }
    }

    @Synchronized
    private fun getOrCreateCache(context: Context): SimpleCache {
        simpleCache?.let { return it }
        val appContext = context.applicationContext
        val dir = cacheDir(appContext).apply { mkdirs() }
        val maxBytes = getMaxCacheMb(appContext).toLong() * MB_TO_BYTES
        val newEvictor = AdjustableLruCacheEvictor(maxBytes)
        val db = StandaloneDatabaseProvider(appContext)
        val created = SimpleCache(dir, newEvictor, db)
        databaseProvider = db
        evictor = newEvictor
        simpleCache = created
        return created
    }

    private fun clearLocked(cache: SimpleCache) {
        runCatching {
            for (key in cache.keys.toList()) {
                cache.removeResource(key)
            }
        }.onFailure { Log.w(TAG, "clear audio cache failed", it) }
    }

    private fun cacheDir(context: Context): File = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)

    private fun folderSize(dir: File): Long {
        var total = 0L
        dir.listFiles()?.forEach { f ->
            total += if (f.isDirectory) folderSize(f) else f.length()
        }
        return total
    }

    /**
     * 按请求维度决定是否走 CacheDataSource：试听片段与缓存关闭时直连上游，避免写盘。
     */
    private class RoutingAudioDataSource(
        private val cacheFactory: DataSource.Factory,
        private val directFactory: DataSource.Factory,
        private val isCacheEnabled: () -> Boolean,
    ) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            active?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val bypass = !isCacheEnabled() || dataSpec.key?.startsWith(NOCACHE_PREFIX) == true
            val delegate = if (bypass) directFactory.createDataSource() else cacheFactory.createDataSource()
            for (listener in listeners) {
                delegate.addTransferListener(listener)
            }
            active = delegate
            return delegate.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = active?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            active?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                active?.close()
            } finally {
                active = null
            }
        }
    }
}
