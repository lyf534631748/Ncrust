package com.takahashirinta.ncrust.ui

import com.takahashirinta.ncrust.ui.screen.CacheSizeRefresh
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CacheSizeRefreshTest {
    @Test
    fun slowInitialScanAndInFlightClearCannotPublishOldStatsAfterSelection() = runBlocking {
        val refresh = CacheSizeRefresh()
        val initialStarted = CompletableDeferred<Unit>()
        val releaseInitial = CountDownLatch(1)
        val clear = Job()
        val resize = Job()
        val scanCount = AtomicInteger()
        val published = Channel<Long>(Channel.UNLIMITED)
        val collect = launch {
            refresh.collect(readBytes = {
                if (scanCount.incrementAndGet() == 1) {
                    initialStarted.complete(Unit)
                    check(releaseInitial.await(5, TimeUnit.SECONDS))
                    900L
                } else {
                    check(clear.isCompleted && resize.isCompleted)
                    300L
                }
            }) { published.trySend(it).getOrThrow() }
        }
        try {
            withTimeout(5_000L) {
                initialStarted.await()
                refresh.after(clear)
                refresh.after(resize)
                resize.complete()
                releaseInitial.countDown()
                clear.complete()
                assertEquals(300L, published.receive())
                assertEquals(2, scanCount.get())
                assertEquals(null, published.tryReceive().getOrNull())
            }
        } finally {
            releaseInitial.countDown()
            collect.cancelAndJoin()
        }
    }
}
