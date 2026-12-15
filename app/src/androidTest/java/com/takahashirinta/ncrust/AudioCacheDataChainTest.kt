package com.takahashirinta.ncrust

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.takahashirinta.ncrust.player.AudioCacheManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class AudioCacheDataChainTest {
    // Instrumentation runs as the target app; the test APK's private directory is not writable.
    private val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferencesName = "audio-cache-test-${UUID.randomUUID()}"
    private val preferences by lazy { appContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE) }

    @get:Rule
    val temp = TemporaryFolder(appContext.cacheDir)

    @After
    fun removeTestPreferences() {
        appContext.deleteSharedPreferences(preferencesName)
    }

    @Test
    fun completeBytesReplayFromDiskAcrossSignedUrlsAndCacheReopen() = fixture { dir, database ->
        val original = stream("original", LOSSLESS)
        val refreshed = stream("refreshed", LOSSLESS)
        val upper = stream("different-quality", HIGHER)
        val lossless = payload(1)
        val higher = payload(2)
        val upstream = LocalUpstream(original.uri to lossless, upper.uri to higher)
        storage(dir, database).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            assertFalse(cache.isFullyCached(SONG, LOSSLESS))
            assertArrayEquals(lossless, readAll(factory, original))
            assertTrue(cache.isFullyCached(SONG, LOSSLESS))
            assertFalse(cache.isFullyCached(SONG, HIGHER))
            assertArrayEquals(higher, readAll(factory, upper))
        }
        storage(dir, database).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            assertTrue(cache.isFullyCached(SONG, HIGHER))
            assertArrayEquals(lossless, readAll(factory, refreshed))
            val factoriesBeforeLocalReads = upstream.created
            assertArrayEquals(lossless, readAll(factory, synthetic(LOSSLESS)))
            assertArrayEquals(higher, readAll(factory, synthetic(HIGHER)))
            assertEquals(factoriesBeforeLocalReads, upstream.created)
            assertEquals(listOf(original.uri, upper.uri), upstream.opened)
        }
    }

    @Test
    fun trialNeitherReadsFullSongNorCreatesAPlayableCacheEntry() = fixture { dir, database ->
        val fullSpec = stream("full", LOSSLESS)
        val trialSpec = stream("trial", LOSSLESS, cacheable = false)
        val otherTrial = stream("another-trial", LOSSLESS, song = SONG + 1, cacheable = false)
        val full = payload(1)
        val trial = payload(3).copyOf(128)
        val upstream = LocalUpstream(fullSpec.uri to full, trialSpec.uri to trial, otherTrial.uri to trial)
        storage(dir, database).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            assertArrayEquals(full, readAll(factory, fullSpec))
            repeat(2) { assertArrayEquals(trial, readAll(factory, trialSpec)) }
            assertArrayEquals(trial, readAll(factory, otherTrial))
            assertTrue(cache.isFullyCached(SONG, LOSSLESS))
            assertFalse(cache.isFullyCached(SONG + 1, LOSSLESS))
            assertArrayEquals(full, readAll(factory, synthetic(LOSSLESS)))
            assertEquals(listOf(fullSpec.uri, trialSpec.uri, trialSpec.uri, otherTrial.uri), upstream.opened)
        }
        SimpleCache(dir, NoOpCacheEvictor(), database).useCache { cache ->
            assertEquals(setOf(fullSpec.key), cache.keys)
            assertEquals(full.size.toLong(), cache.cacheSpace)
        }
    }

    @Test
    fun partialAndEvictedSyntheticReadsNeverCreateAnHttpSource() = fixture { dir, database ->
        val spec = stream("split", LOSSLESS)
        val bytes = payload(4)
        val upstream = LocalUpstream(spec.uri to bytes)
        val prefix = 1_024
        storage(dir, database).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            // An unbounded open establishes the full length; a short read only commits the prefix.
            factory.createDataSource().let { source ->
                try {
                    assertEquals(bytes.size.toLong(), source.open(spec))
                    assertEquals(prefix, source.read(ByteArray(prefix), 0, prefix))
                } finally {
                    source.close()
                }
            }
            assertFalse(cache.isFullyCached(SONG, LOSSLESS))
            val local = synthetic(LOSSLESS)
            val noMoreFactories = upstream.created
            assertThrows(IOException::class.java) { readAll(factory, local) }
            assertEquals(noMoreFactories, upstream.created)

            assertArrayEquals(bytes.copyOfRange(prefix, bytes.size), readAll(factory, spec.subrange(prefix.toLong())))
            assertTrue(cache.isFullyCached(SONG, LOSSLESS))
            val beforeEviction = upstream.created
            val source = factory.createDataSource()
            val worker = Executors.newSingleThreadExecutor()
            try {
                assertEquals(bytes.size.toLong(), source.open(local))
                val firstSpan = ByteArray(prefix)
                assertEquals(prefix, source.read(firstSpan, 0, prefix))
                assertArrayEquals(bytes.copyOf(prefix), firstSpan)
                // Remove the second span on another thread while the first file is still open.
                worker.submit { cache.evictSong(SONG, LOSSLESS) }.get(5, TimeUnit.SECONDS)
                assertThrows(IOException::class.java) { readToEnd(source) }
            } finally {
                worker.shutdown()
                source.close()
            }
            assertFalse(cache.isFullyCached(SONG, LOSSLESS))
            assertThrows(IOException::class.java) { readAll(factory, local) }
            assertEquals(beforeEviction, upstream.created)
            assertEquals(listOf(spec.uri, spec.uri), upstream.opened)
        }
    }

    @Test
    fun shrinkingDropsLeastRecentlyUsedAndDisablingBypassesDiskIncludingAnOpenWriter() = fixture { dir, database ->
        val oldSong = SONG - 1
        val sparseLength = 128L * 1024 * 1024 + 1
        SimpleCache(dir, NoOpCacheEvictor(), database).useCache { cache ->
            seedSparseSpan(cache, SONG, sparseLength)
            seedSparseSpan(cache, oldSong, sparseLength)
        }
        val disabledSpec = stream("disabled", LOSSLESS, song = SONG + 1)
        val openWriter = stream("open-writer", LOSSLESS, song = SONG + 2)
        val data = payload(5)
        val upstream = LocalUpstream(disabledSpec.uri to data, openWriter.uri to data)
        storage(dir, database).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            assertTrue(cache.isFullyCached(oldSong, LOSSLESS))
            assertArrayEquals(byteArrayOf(0), readAll(factory, synthetic(LOSSLESS).buildUpon().setLength(1).build()))
            await(cache.requestMaxCacheMb(256))
            assertFalse(cache.isFullyCached(oldSong, LOSSLESS))
            assertTrue(cache.isFullyCached(SONG, LOSSLESS))

            val source = factory.createDataSource()
            try {
                assertEquals(data.size.toLong(), source.open(openWriter))
                await(cache.requestMaxCacheMb(0))
                val beforeDisabledLocal = upstream.created
                assertThrows(IOException::class.java) { readAll(factory, synthetic(LOSSLESS, uppercaseHost = true)) }
                assertEquals(beforeDisabledLocal, upstream.created)
                assertArrayEquals(data, readAll(factory, disabledSpec))
                assertArrayEquals(data, readToEnd(source))
            } finally {
                source.close()
            }
            await(cache.requestMaxCacheMb(512))
            assertFalse(cache.isFullyCached(SONG, LOSSLESS))
            assertFalse(cache.isFullyCached(SONG + 1, LOSSLESS))
            assertFalse(cache.isFullyCached(SONG + 2, LOSSLESS))
        }
        SimpleCache(dir, NoOpCacheEvictor(), database).useCache { cache -> assertEquals(0L, cache.cacheSpace) }
    }

    @Test
    fun latestLimitWinsEvenIfIoExecutesInReverseOrder() = fixture { dir, database ->
        val dispatcher = ReverseDispatcher()
        val spec = stream("fill", LOSSLESS)
        val data = payload(6)
        val upstream = LocalUpstream(spec.uri to data)
        storage(dir, database, CoroutineScope(dispatcher)).use { cache ->
            val factory = cache.dataSourceFactory(upstream)
            assertArrayEquals(data, readAll(factory, spec))
            val old = cache.requestMaxCacheMb(0)
            val latest = cache.requestMaxCacheMb(1024)
            assertEquals(1024, cache.getMaxCacheMb())
            dispatcher.runLast()
            dispatcher.runLast()
            assertTrue(old.isCompleted && latest.isCompleted)
            assertEquals(1024, cache.getMaxCacheMb())
            assertTrue(cache.isFullyCached(SONG, LOSSLESS))
            assertArrayEquals(data, readAll(factory, synthetic(LOSSLESS)))
        }
        storage(dir, database).use { cache -> assertEquals(1024, cache.getMaxCacheMb()) }
    }

    @Test
    fun coldCacheAppliesNewLimitBeforeItEvictsTheRestoredIndex() = fixture { dir, database ->
        val sparseLength = 128L * 1024 * 1024 + 1
        SimpleCache(dir, NoOpCacheEvictor(), database).useCache { cache ->
            seedSparseSpan(cache, SONG, sparseLength)
            seedSparseSpan(cache, SONG - 1, sparseLength)
        }
        val databaseRequested = CountDownLatch(1)
        val allowOpen = CountDownLatch(1)
        val dispatcher = ReverseDispatcher()
        val worker = Executors.newSingleThreadExecutor()
        AudioCacheManager.Storage({ dir }, {
            databaseRequested.countDown()
            check(allowOpen.await(5, TimeUnit.SECONDS))
            database
        }, { preferences }, CoroutineScope(dispatcher)).use { cache ->
            try {
                cache.requestMaxCacheMb(256)
                val reopened = worker.submit<Boolean> {
                    cache.isFullyCached(SONG, LOSSLESS) && cache.isFullyCached(SONG - 1, LOSSLESS)
                }
                assertTrue(databaseRequested.await(5, TimeUnit.SECONDS))
                cache.requestMaxCacheMb(512)
                allowOpen.countDown()
                assertTrue("Cold initialization must not evict against the superseded 256 MB limit",
                    reopened.get(5, TimeUnit.SECONDS))
                dispatcher.runLast()
                dispatcher.runLast()
                assertTrue(cache.isFullyCached(SONG, LOSSLESS))
                assertTrue(cache.isFullyCached(SONG - 1, LOSSLESS))
            } finally {
                allowOpen.countDown()
                worker.shutdown()
            }
        }
    }

    private class ReverseDispatcher : CoroutineDispatcher() {
        private val queued = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queued.addLast(block) }
        fun runLast() = queued.removeLast().run()
    }

    private class LocalUpstream(vararg data: Pair<Uri, ByteArray>) : DataSource.Factory {
        val opened = mutableListOf<Uri>()
        var created = 0
            private set
        private val payloads = data.toMap()
        override fun createDataSource(): DataSource {
            created++
            return ByteArrayDataSource { uri ->
                opened += uri
                payloads[uri] ?: throw AssertionError("Unexpected upstream open: $uri")
            }
        }
    }

    private fun fixture(run: (File, DatabaseProvider) -> Unit) {
        val dir = temp.newFolder("media")
        SQLiteDatabase.openOrCreateDatabase(temp.newFile("media.db"), null).use { db ->
            run(dir, object : DatabaseProvider {
                override fun getReadableDatabase(): SQLiteDatabase = db
                override fun getWritableDatabase(): SQLiteDatabase = db
            })
        }
    }

    private fun storage(dir: File, database: DatabaseProvider, scope: CoroutineScope? = null): AudioCacheManager.Storage =
        if (scope == null) AudioCacheManager.Storage({ dir }, { database }, { preferences })
        else AudioCacheManager.Storage({ dir }, { database }, { preferences }, scope)

    private fun SimpleCache.useCache(run: (SimpleCache) -> Unit) {
        try {
            checkInitialization()
            run(this)
        } finally {
            release()
        }
    }

    private fun seedSparseSpan(cache: SimpleCache, song: Long, length: Long) {
        val key = AudioCacheManager.cacheKey(song, LOSSLESS)
        val hole = cache.startReadWrite(key, 0, length)
        try {
            val file = cache.startFile(key, 0, length)
            RandomAccessFile(file, "rw").use { it.setLength(length) }
            val mutations = ContentMetadataMutations()
            ContentMetadataMutations.setContentLength(mutations, length)
            cache.applyContentMetadataMutations(key, mutations)
            cache.commitFile(file, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }

    private fun stream(id: String, level: String, song: Long = SONG, cacheable: Boolean = true): DataSpec =
        DataSpec.Builder().setUri("https://fixture.invalid/audio?token=$id")
            .setKey(AudioCacheManager.cacheKey(song, level, cacheable)).build()

    private fun synthetic(level: String, uppercaseHost: Boolean = false): DataSpec {
        val url = AudioCacheManager.cachedSyntheticUri(SONG, level)
        return DataSpec.Builder().setUri(if (uppercaseHost) url.replace("cache.ncrust.local", "CACHE.NCRUST.LOCAL") else url)
            .setKey(AudioCacheManager.cacheKey(SONG, level)).build()
    }

    private fun readAll(factory: DataSource.Factory, spec: DataSpec): ByteArray {
        val source = factory.createDataSource()
        return try {
            source.open(spec)
            readToEnd(source)
        } finally {
            source.close()
        }
    }

    private fun readToEnd(source: DataSource): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = source.read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) return out.toByteArray()
            out.write(buffer, 0, count)
        }
    }

    private fun payload(seed: Int) = ByteArray(32 * 1024) { (it * 31 + seed).toByte() }

    private fun await(job: Job) = runBlocking { withTimeout(5_000L) { job.join() } }

    private companion object {
        const val SONG = 42L
        const val LOSSLESS = "lossless"
        const val HIGHER = "higher"
    }
}
