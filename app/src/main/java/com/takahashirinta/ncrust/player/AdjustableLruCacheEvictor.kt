package com.takahashirinta.ncrust.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * 支持运行期动态调整容量上限的 LRU 音频缓存淘汰器。
 *
 * Media3 内置的 `LeastRecentlyUsedCacheEvictor` 将 `maxBytes` 写死为不可变字段，用户在设置页
 * 调低缓存上限时无法即时生效。本实现按 `lastTouchTimestamp` 升序维护全部 [CacheSpan]，
 * 既在每次写入前按 LRU 腾出空间，也支持通过 [updateMaxBytes] 立即按 LRU 淘汰超出新上限的旧条目。
 */
@OptIn(UnstableApi::class)
class AdjustableLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {

    @Volatile
    private var maxBytes: Long = initialMaxBytes.coerceAtLeast(0L)

    private val leastRecentlyUsed = TreeSet<CacheSpan> { lhs, rhs ->
        val d = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
        when {
            d < 0L -> -1
            d > 0L -> 1
            else -> lhs.compareTo(rhs)
        }
    }

    private var currentSize: Long = 0L

    fun maxBytes(): Long = maxBytes

    @Synchronized
    fun currentSizeBytes(): Long = currentSize

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    @Synchronized
    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    @Synchronized
    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.add(span)
        currentSize += span.length
        evictCache(cache, 0L)
    }

    @Synchronized
    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.remove(span)
        currentSize = (currentSize - span.length).coerceAtLeast(0L)
    }

    @Synchronized
    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    /**
     * 动态更新缓存上限，并立即按 LRU 顺序淘汰超额数据（无需重启进程或重建 SimpleCache）。
     */
    @Synchronized
    fun updateMaxBytes(cache: Cache?, newMaxBytes: Long) {
        maxBytes = newMaxBytes.coerceAtLeast(0L)
        if (cache != null) {
            evictCache(cache, 0L)
        }
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        val limit = maxBytes
        while (currentSize + requiredSpace > limit && leastRecentlyUsed.isNotEmpty()) {
            val oldest = leastRecentlyUsed.first()
            // removeSpan 会同步触发 onSpanRemoved，从 TreeSet 与 currentSize 中移除该 span；
            // 若底层因并发锁未能移除，直接 break 防止死循环。
            val sizeBefore = leastRecentlyUsed.size
            runCatching { cache.removeSpan(oldest) }
            if (leastRecentlyUsed.size == sizeBefore) {
                leastRecentlyUsed.remove(oldest)
                currentSize = (currentSize - oldest.length).coerceAtLeast(0L)
            }
        }
    }
}
