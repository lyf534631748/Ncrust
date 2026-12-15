package com.takahashirinta.ncrust.player

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.File
import java.io.IOException

/** Media3 磁盘 LRU：按歌曲 + 实际音质而非时效 URL 索引，试听片段不读写缓存。 */
@OptIn(UnstableApi::class)
object AudioCacheManager {
    private const val TAG = "AudioCacheManager"
    private const val PREFS_NAME = "ncrust_settings"
    private const val KEY_MAX_CACHE_MB = "audio_cache_max_mb"
    private const val CACHE_DIR_NAME = "audio_cache"
    private const val NOCACHE_PREFIX = "nocache:"
    private const val CACHE_ONLY_HOST = "cache.ncrust.local"
    private const val MB_TO_BYTES = 1024L * 1024L

    const val DEFAULT_MAX_CACHE_MB = 512

    /** 设置页可选的缓存上限档位（MB），0 表示关闭听歌缓存。 */
    val MAX_CACHE_PRESETS_MB: List<Int> = listOf(0, 256, 512, 1024, 2048, 4096)

    @Volatile
    private var production: Storage? = null

    private fun storage(context: Context): Storage = production ?: synchronized(this) {
        production ?: context.applicationContext.let { app ->
            Storage(
                directory = { File(app.cacheDir, CACHE_DIR_NAME) },
                databaseProvider = { StandaloneDatabaseProvider(app) },
                preferences = { app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) },
            ).also { production = it }
        }
    }

    fun getMaxCacheMb(context: Context): Int = storage(context).getMaxCacheMb()

    fun getMaxCacheIndex(context: Context): Int = MAX_CACHE_PRESETS_MB.indexOf(getMaxCacheMb(context))

    fun requestMaxCacheMb(context: Context, maxMb: Int): Job = storage(context).requestMaxCacheMb(maxMb)

    /** 生成与时效 URL 解耦的稳定缓存键；不可缓存项（如 VIP 试听片段）打上绕过前缀。 */
    fun cacheKey(songId: Long, level: String, cacheable: Boolean = true): String {
        if (!cacheable || songId <= 0L) return "$NOCACHE_PREFIX$songId"
        val tier = level.ifBlank { "default" }
        return "song_${songId}_$tier"
    }

    /** 全量命中本地缓存时的合成 URI。该主机绝不会被交给 HTTP 数据源。 */
    fun cachedSyntheticUri(songId: Long, level: String): String =
        "https://$CACHE_ONLY_HOST/song/$songId/${level.ifBlank { "default" }}"

    fun isFullyCached(context: Context, songId: Long, level: String): Boolean =
        storage(context).isFullyCached(songId, level)

    /** 播放/解码出错时驱逐对应歌曲缓存，防止损坏或截断的缓存片段反复触发错误。 */
    fun evictSong(context: Context, songId: Long, level: String) = storage(context).evictSong(songId, level)

    fun clear(context: Context) = storage(context).clear()

    /** 供 ExoPlayer 使用；创建工厂不初始化磁盘，首次 open 在加载线程路由。 */
    fun dataSourceFactory(context: Context): DataSource.Factory = storage(context).dataSourceFactory()

    internal class Storage(
        private val directory: () -> File,
        private val databaseProvider: () -> DatabaseProvider,
        private val preferences: () -> SharedPreferences,
        private val ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : Closeable {
        @Volatile
        private var store: OpenCache? = null

        private class OpenCache(val cache: SimpleCache, val evictor: AdjustableLruCacheEvictor)

        fun getMaxCacheMb(): Int = normalized(preferences().getInt(KEY_MAX_CACHE_MB, DEFAULT_MAX_CACHE_MB))

        private fun normalized(maxMb: Int): Int = if (maxMb in MAX_CACHE_PRESETS_MB) maxMb else DEFAULT_MAX_CACHE_MB

        private fun maxBytes(): Long = getMaxCacheMb() * MB_TO_BYTES

        fun requestMaxCacheMb(maxMb: Int): Job {
            // 在点击回调里按意图顺序更新内存偏好；apply 异步落盘，不把写入顺序交给 IO 调度。
            preferences().edit().putInt(KEY_MAX_CACHE_MB, normalized(maxMb)).apply()
            return ioScope.launch { applyLatestLimit() }
        }

        @Synchronized
        private fun applyLatestLimit() {
            val active = store ?: if (directory().exists()) openCache() else null
            if (active != null) synchronized(active.cache) {
                // IO 任务可能倒序启动，拿到缓存锁以后只读取最新意图。
                active.evictor.updateMaxBytes(active.cache, maxBytes())
            }
        }

        /** 只有已知总长且无缺口的条目才可用合成 URI；检查与后续 open 之间仍可能淘汰。 */
        fun isFullyCached(songId: Long, level: String): Boolean {
            if (songId <= 0L || getMaxCacheMb() <= 0) return false
            val cache = openCache()?.cache ?: return false
            val key = cacheKey(songId, level)
            return synchronized(cache) {
                val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
                getMaxCacheMb() > 0 && length > 0L && cache.isCached(key, 0L, length)
            }
        }

        fun evictSong(songId: Long, level: String) {
            if (songId <= 0L) return
            val activeCache = store?.cache ?: return
            val key = cacheKey(songId, level)
            runCatching { activeCache.removeResource(key) }
                .onFailure { Log.w(TAG, "evictSong failed for $key", it) }
        }

        @Synchronized
        fun clear() {
            val cache = (store ?: if (directory().exists()) openCache() else null)?.cache ?: return
            runCatching { synchronized(cache) { cache.keys.forEach(cache::removeResource) } }
                .onFailure { Log.w(TAG, "clear audio cache failed", it) }
        }

        fun dataSourceFactory(upstreamFactory: DataSource.Factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000),
        ): DataSource.Factory = DataSource.Factory {
            RoutingAudioDataSource { spec ->
                val diskOnly = CACHE_ONLY_HOST.equals(spec.uri.host, ignoreCase = true)
                val cache = if (spec.key?.startsWith(NOCACHE_PREFIX) != true && getMaxCacheMb() > 0) {
                    openCache()?.cache
                } else null
                if (cache == null) {
                    if (diskOnly) throw IOException("Audio cache unavailable")
                    upstreamFactory.createDataSource()
                } else {
                    val factory = CacheDataSource.Factory().setCache(cache)
                    if (!diskOnly) {
                        factory.setUpstreamDataSourceFactory(upstreamFactory)
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    }
                    factory.createDataSource()
                }
            }
        }

        private fun openCache(): OpenCache? = store ?: synchronized(this) {
            store ?: runCatching {
                // 先装载索引，再按最新档位淘汰：慢启动扫描不能拿旧限额删除条目。
                val evictor = AdjustableLruCacheEvictor(Long.MAX_VALUE)
                val cache = SimpleCache(directory(), evictor, databaseProvider())
                try {
                    cache.checkInitialization()
                    evictor.updateMaxBytes(cache, maxBytes())
                } catch (e: Exception) {
                    cache.release()
                    throw e
                }
                OpenCache(cache, evictor).also { store = it }
            }.onFailure { Log.w(TAG, "Audio disk cache unavailable", it) }.getOrNull()
        }

        /** 独立实例（例如测试）用完再关闭；应用实例随进程存活。 */
        @Synchronized
        override fun close() {
            store?.cache?.release()
            store = null
        }
    }

    private class RoutingAudioDataSource(
        private val sourceFor: (DataSpec) -> DataSource,
    ) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            active?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val delegate = sourceFor(dataSpec)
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
