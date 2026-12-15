package com.takahashirinta.ncrust.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.NavigableSet
import java.util.TreeSet

@OptIn(UnstableApi::class)
class AdjustableLruCacheEvictorTest {

    private class RecordingCache(private val evictor: AdjustableLruCacheEvictor) : Cache {
        val removedKeys = mutableListOf<String>()
        private val spans = mutableMapOf<String, MutableSet<CacheSpan>>()

        fun addSpan(span: CacheSpan) = synchronized(this) {
            spans.getOrPut(span.key) { mutableSetOf() }.add(span)
            evictor.onSpanAdded(this, span)
        }

        fun touchSpan(oldSpan: CacheSpan, newLastTouch: Long): CacheSpan = synchronized(this) {
            val touched = CacheSpan(oldSpan.key, oldSpan.position, oldSpan.length, newLastTouch, oldSpan.file)
            spans[oldSpan.key]?.remove(oldSpan)
            spans.getOrPut(oldSpan.key) { mutableSetOf() }.add(touched)
            evictor.onSpanTouched(this, oldSpan, touched)
            touched
        }

        override fun removeSpan(span: CacheSpan) {
            assertTrue("The cache monitor must be held before eviction", Thread.holdsLock(this))
            removedKeys += span.key
            spans[span.key]?.remove(span)
            evictor.onSpanRemoved(this, span)
        }

        override fun getUid(): Long = 1L
        override fun release() = Unit
        override fun addListener(key: String, listener: Cache.Listener): NavigableSet<CacheSpan> = TreeSet()
        override fun removeListener(key: String, listener: Cache.Listener) = Unit
        override fun getCachedSpans(key: String): NavigableSet<CacheSpan> = TreeSet(spans[key].orEmpty())
        override fun getKeys(): MutableSet<String> = spans.keys
        override fun getCacheSpace(): Long = evictor.currentSizeBytes()
        override fun startReadWrite(key: String, position: Long, length: Long): CacheSpan = error("unused")
        override fun startReadWriteNonBlocking(key: String, position: Long, length: Long): CacheSpan? = null
        override fun startFile(key: String, position: Long, length: Long): File = error("unused")
        override fun commitFile(file: File, length: Long) = Unit
        override fun releaseHoleSpan(holeSpan: CacheSpan) = Unit
        override fun removeResource(key: String) = Unit
        override fun isCached(key: String, position: Long, length: Long): Boolean = false
        override fun getCachedLength(key: String, position: Long, length: Long): Long = 0L
        override fun getCachedBytes(key: String, position: Long, length: Long): Long = 0L
        override fun applyContentMetadataMutations(key: String, mutations: ContentMetadataMutations) = Unit
        override fun getContentMetadata(key: String): ContentMetadata = error("unused")
    }

    private fun span(key: String, length: Long, touchTs: Long): CacheSpan =
        CacheSpan(key, 0L, length, touchTs, File("/tmp/$key"))

    @Test
    fun evictsLeastRecentlyUsedAndPromotesTouchedSpan() {
        val evictor = AdjustableLruCacheEvictor(initialMaxBytes = 100L)
        val cache = RecordingCache(evictor)

        val a = span("song_1_lossless", 40L, touchTs = 10L)
        val b = span("song_2_lossless", 40L, touchTs = 20L)
        cache.addSpan(a)
        cache.addSpan(b)

        // 重听 song_1，使其跃升为 MRU；此时 song_2 成为最久未用。
        cache.touchSpan(a, newLastTouch = 30L)

        // 写入 40B 的 song_3（总计 120B > 100B），应优先淘汰 song_2 而保留 song_1。
        cache.addSpan(span("song_3_lossless", 40L, touchTs = 40L))

        assertEquals(listOf("song_2_lossless"), cache.removedKeys)
        assertEquals(80L, evictor.currentSizeBytes())
    }

    @Test
    fun updateMaxBytesImmediatelyShrinksByLruOrder() {
        val evictor = AdjustableLruCacheEvictor(initialMaxBytes = 300L)
        val cache = RecordingCache(evictor)

        cache.addSpan(span("song_a", 100L, touchTs = 1L))
        cache.addSpan(span("song_b", 100L, touchTs = 2L))
        cache.addSpan(span("song_c", 100L, touchTs = 3L))
        assertEquals(300L, evictor.currentSizeBytes())

        // 设置页把上限调低到 150B：按 LRU 依次淘汰 song_a 和 song_b，仅留 song_c。
        evictor.updateMaxBytes(cache, 150L)

        assertEquals(listOf("song_a", "song_b"), cache.removedKeys)
        assertEquals(100L, evictor.currentSizeBytes())

        // 关闭缓存（上限 0B）：立即清空剩余条目。
        evictor.updateMaxBytes(cache, 0L)
        assertEquals(listOf("song_a", "song_b", "song_c"), cache.removedKeys)
        assertEquals(0L, evictor.currentSizeBytes())
    }

    @Test
    fun cacheKeySeparatesQualityAndBypassesNonCacheable() {
        assertEquals("song_42_lossless", AudioCacheManager.cacheKey(42L, "lossless", cacheable = true))
        assertEquals("song_42_higher", AudioCacheManager.cacheKey(42L, "higher", cacheable = true))
        assertTrue(AudioCacheManager.cacheKey(42L, "lossless", cacheable = false).startsWith("nocache:"))
        assertTrue(AudioCacheManager.cacheKey(-1L, "lossless", cacheable = true).startsWith("nocache:"))
    }
}
