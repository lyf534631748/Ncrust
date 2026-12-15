package com.takahashirinta.ncrust.player

import android.app.Application
import androidx.media3.common.Player
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.account.EntitlementReason
import com.takahashirinta.ncrust.account.PlaybackEntitlement
import com.takahashirinta.ncrust.account.PlaybackItem
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.PlaybackRecovery.Live
import com.takahashirinta.ncrust.player.PlaybackRecovery.Resolution
import com.takahashirinta.ncrust.player.PlaybackRecovery.Stream
import com.takahashirinta.ncrust.player.PlaybackRecovery.Target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class PlaybackRecoveryTest {
    private val rig = RecoveryTestRig()
    private val recovery = rig.recovery

    @After fun cleanUp() = rig.close()

    @Test fun `candidate deadline includes backoff buffering and unacknowledged service start`() {
        rig.resolveResult = { _, _ -> Resolution.Play(RecoveryTestRig.remote) }
        recovery.start(testTarget(1))
        val first = rig.bind()
        recovery.onPlayerChanged(first)
        rig.clock.advanceTo(25_000) // no Exo error: permanently buffering
        assertEquals(listOf(first.item), rig.abandoned)
        rig.clock.advanceTo(25_600)
        val retry = rig.commits.last()
        assertTrue(retry.retry)
        assertTrue(recovery.canCommit(retry.id))
        rig.live = null // simulate a lost / delayed foreground service commit
        rig.clock.advanceTo(50_600)
        rig.clock.advanceTo(51_800)
        val last = rig.commits.last()
        assertTrue(recovery.canCommit(last.id))
        rig.clock.advanceTo(55_000)
        assertFalse(recovery.canCommit(last.id))
        assertEquals(1, rig.pauses)
        assertEquals(3, rig.attempts.size)
        rig.clock.advanceTo(100_000)
        assertEquals(3, rig.attempts.size)
    }

    @Test fun `late resolver and late queue lookup cannot replace a user selection`() {
        val staleUrls = mutableListOf<Continuation<Resolution>>()
        lateinit var staleNext: Continuation<Target?>
        rig.resolveResult = { target, _ ->
            if (target.songId == 1L) suspendCoroutine { staleUrls.add(it) }
            else Resolution.Play(RecoveryTestRig.remote)
        }
        rig.next = { _, _ -> suspendCoroutine { staleNext = it } }
        recovery.start(testTarget(1))
        rig.clock.advanceTo(55_000)
        assertTrue(recovery.isAdvancing)
        recovery.start(testTarget(2))
        staleUrls.forEach { it.resume(Resolution.Play(RecoveryTestRig.remote)) }
        staleNext.resume(testTarget(3))
        assertEquals(listOf(2L), rig.commits.map { it.target.songId })
        assertEquals(2L, recovery.pending?.songId)
    }

    @Test fun `all bad cyclic queue stops at eight distinct candidates and manual next starts new run`() {
        rig.session = testSession(QueueModes.CYCLE, 12)
        recovery.start(testTarget(1))
        rig.clock.advanceTo(50_000)
        assertEquals((1L..8L).toList(), rig.attempts.map { it.songId }.distinct())
        assertTrue(rig.attempts.groupingBy { it.songId }.eachCount().values.all { it == 4 })
        assertEquals(listOf(0L, 600L, 1_800L, 3_600L), rig.attempts.take(4).map { it.time })
        assertEquals(1, rig.pauses)
        assertEquals(PlaybackNotice.LoadFailedStopped(8), rig.notices.last())

        val origin = recovery.navigationTarget?.songId
        assertEquals(8L, origin)
        val manual = PlaybackQueueLogic.planWithoutUi(rig.session!!, origin, forward = true) as PlaybackQueueLogic.Plan.Play
        recovery.start(testTarget(manual.queue[manual.index].id))
        rig.clock.advanceTo(100_000)
        assertEquals(listOf(9L, 10L, 11L, 12L, 1L, 2L, 3L, 4L), rig.attempts.drop(32).map { it.songId }.distinct())
        assertEquals(2, rig.pauses)
    }

    @Test fun `suppression and a seek do not erase the earlier failures or grant a fresh budget`() {
        rig.session = testSession(QueueModes.CYCLE, 2)
        rig.resolveResult = { target, _ -> if (target.songId == 1L) Resolution.Retry else Resolution.Play(RecoveryTestRig.remote) }
        recovery.start(testTarget(1))
        rig.clock.advanceTo(3_600)
        val started = rig.bind(state = Player.STATE_READY, playing = true)
        recovery.onPlayerChanged(started)
        rig.clock.advanceTo(5_000)
        val seeked = started.copy(position = 60_000)
        rig.live = seeked
        recovery.onPlayerChanged(seeked, discontinuity = true)
        val suppressed = seeked.copy(playing = false, suppressed = true)
        rig.live = suppressed
        recovery.onPlayerChanged(suppressed)
        rig.clock.advanceTo(20_000)
        val buffering = suppressed.copy(state = Player.STATE_BUFFERING, suppressed = false)
        rig.live = buffering
        recovery.onPlayerChanged(buffering)
        rig.clock.advanceTo(3_600 + 55_000L) // the second candidate has its own deadline, starting at t=3,600
        assertEquals(listOf(PlaybackNotice.LoadFailedStopped(2)), rig.notices.filterIsInstance<PlaybackNotice.LoadFailedStopped>())
        assertEquals(4, rig.attempts.count { it.songId == 1L })
    }

    @Test fun `focus can return after the deadline without skipping a ready item or allowing more attempts`() {
        rig.resolveResult = { _, _ -> Resolution.Play(RecoveryTestRig.remote) }
        recovery.start(testTarget(1))
        val ready = rig.bind(state = Player.STATE_READY)
        val suppressed = ready.copy(suppressed = true)
        rig.live = suppressed
        recovery.onPlayerChanged(suppressed)
        rig.clock.advanceTo(70_000)
        assertTrue(rig.abandoned.isEmpty())

        val playing = ready.copy(playing = true)
        rig.live = playing
        recovery.onPlayerChanged(playing)
        val failed = playing.copy(state = Player.STATE_IDLE, playing = false)
        rig.live = failed
        recovery.onPlayerError(failed, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(1, rig.attempts.size)
        assertEquals(PlaybackNotice.LoadFailedStopped(1), rig.notices.last())
    }

    @Test fun `synthetic IO failure abandons item and refetches a full stream at the same level and position`() {
        rig.resolveResult = { _, retry -> Resolution.Play(if (retry) RecoveryTestRig.remote else RecoveryTestRig.local) }
        recovery.start(testTarget(42))
        val local = rig.bind(position = 12_345)
        recovery.onPlayerChanged(local)
        recovery.onPlayerError(local, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        assertEquals(listOf(local.item), rig.abandoned)
        rig.clock.advanceTo(600)
        assertEquals(listOf(42L to "lossless"), rig.evictions)
        val retry = rig.commits.last()
        assertEquals(12_345L, retry.target.position)
        assertEquals("lossless", retry.target.level)
        assertTrue(retry.target.autoPlay)
        assertTrue(retry.retry)
        assertEquals(RecoveryTestRig.remote, retry.stream)
    }

    @Test fun `cache failure evicts the resolved quality but refetches the requested quality`() {
        val requested = testTarget(42).copy(level = "hires")
        val cached = RecoveryTestRig.local.copy(level = "lossless")
        val requests = mutableListOf<String>()
        rig.resolveResult = { target, retry ->
            requests.add(target.level)
            Resolution.Play(if (retry) RecoveryTestRig.remote else cached)
        }

        recovery.start(requested)
        val live = rig.bind(position = 12_345)
        recovery.onPlayerChanged(live)
        recovery.onPlayerError(live, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        rig.clock.advanceTo(600)

        assertEquals(listOf(42L to "lossless"), rig.evictions)
        assertEquals(listOf("hires", "hires"), requests)
        assertEquals(12_345L, rig.commits.last().target.position)
    }

    @Test fun `decoder failure downgrades below the stream that actually failed`() {
        val requested = testTarget(42).copy(level = "hires")
        val capped = RecoveryTestRig.remote.copy(level = "exhigh")
        val requests = mutableListOf<String>()
        rig.resolveResult = { target, _ ->
            requests.add(target.level)
            Resolution.Play(capped)
        }

        recovery.start(requested)
        val live = rig.bind()
        recovery.onPlayerChanged(live)
        recovery.onPlayerError(live, PlaybackRetryPolicy.FailureKind.DECODER_OR_FORMAT)

        assertEquals(listOf("hires", "higher"), requests)
        assertTrue(rig.evictions.isEmpty())
    }

    @Test fun `service resolver bypasses both preload and disk on retry`() = runBlocking {
        val level = "lossless"
        fun stream(url: String) = SongUrlResult(url, level, level, PlaybackItem(url = url, code = 200, level = level), null)
        val preload = stream("https://cdn.invalid/expired.flac")
        val fresh = stream("https://cdn.invalid/fresh.flac")
        val target = testTarget(42).copy(preload = preload)
        val probes = mutableListOf<Pair<Long, String>>()
        val fetches = mutableListOf<Pair<Long, String>>()
        val host = PlaybackService.RecoveryHost(
            Application(),
            isFullyCached = { id, quality ->
                probes.add(id to quality)
                probes.size > 1 // a second disk probe would return a local-only stream
            },
            fetchSongUrl = { id, quality, _ ->
                fetches.add(id to quality)
                fresh
            },
        )

        assertEquals(preload.url, (host.resolve(target, retry = false) as Resolution.Play).stream.url)
        assertTrue(fetches.isEmpty())

        val retry = (host.resolve(target, retry = true) as Resolution.Play).stream
        assertEquals(fresh.url, retry.url)
        assertEquals(level, retry.level)
        assertEquals(listOf(42L to level), probes)
        assertEquals(listOf(42L to level), fetches)
        assertFalse(retry.localOnly)
        assertFalse(retry.trial)
        assertTrue(retry.entitlement is PlaybackEntitlement.Full)
    }

    @Test fun `synthetic failure at deadline evicts even when no retry is allowed`() {
        rig.resolveResult = { _, _ -> Resolution.Play(RecoveryTestRig.local) }
        recovery.start(testTarget(42))
        val local = rig.bind(state = Player.STATE_READY)
        recovery.onPlayerChanged(local) // READY without actual progress never qualifies as healthy
        rig.clock.advanceTo(55_000)
        assertEquals(listOf(local.item), rig.abandoned)
        assertEquals(listOf(42L to "lossless"), rig.evictions)
        assertEquals(1, rig.attempts.size)
    }

    @Test fun `failure navigation uses manual single semantics stops at tails and skips tried shuffle entries`() {
        fun next(session: PlaybackStateManager.PlaybackSession, from: Long, tried: Set<Long>) =
            PlaybackService.nextFailedSelection(session, testTarget(from), tried) { "lossless" }
        assertEquals(2L, next(testSession(QueueModes.SINGLE, 2), 1, setOf(1))?.songId)
        assertNull(next(testSession(QueueModes.SINGLE, 1), 1, setOf(1)))
        for (mode in listOf(QueueModes.LINE, QueueModes.INFINITY)) {
            assertNull(next(testSession(mode, 2), 2, setOf(2)))
        }
        val shuffle = testSession(QueueModes.SHUFFLE, 4).copy(shuffledIndices = listOf(0, 2, 1, 3), shuffledPosition = 0)
        // Actual failed item is 3, not the stored shuffle cursor (1); 2 has already failed.
        assertEquals(4L, next(shuffle, 3, setOf(3, 2))?.songId)
        assertNull(next(shuffle, 3, setOf(1, 2, 3, 4)))

        val newRound = shuffle.copy(shuffledIndices = listOf(2, 3, 0, 1))
        val pending = testTarget(3).copy(session = newRound, sessionBase = shuffle)
        assertSame(newRound, PlaybackService.navigationSession(shuffle, pending))
        val edited = shuffle.copy(playMode = QueueModes.LINE)
        assertSame(edited, PlaybackService.navigationSession(edited, pending))
    }

    @Test fun `a playing candidate uses the live item for navigation instead of the last failed song`() {
        rig.session = testSession(QueueModes.CYCLE, 2)
        rig.resolveResult = { target, _ -> if (target.songId == 1L) Resolution.Retry else Resolution.Play(RecoveryTestRig.remote) }
        recovery.start(testTarget(1))
        rig.clock.advanceTo(3_600)
        assertEquals(2L, recovery.navigationTarget?.songId)
        recovery.onPlayerChanged(rig.bind(state = Player.STATE_READY, playing = true))
        assertNull(recovery.pending) // the matching commit has reached Exo; it is no longer a pending selection
        recovery.cancel() // pause; next command should resolve from actual MediaItem, not from failed song 1
        assertNull(recovery.navigationTarget)
    }
}

internal fun testTarget(id: Long) = Target(id, "Song $id", "", "", "lossless", null)

private fun testSession(mode: Int, size: Int) = PlaybackStateManager.PlaybackSession(
    (1L..size.toLong()).map { SongItem(it, "Song $it", null, null, null) }, 0, mode, false, emptyList(), 0,
)

internal class RecoveryTestRig : PlaybackRecovery.Host {
    data class Attempt(val songId: Long, val time: Long)
    data class Commit(val target: Target, val stream: Stream, val retry: Boolean, val id: Long)

    val clock = TestClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    val recovery = PlaybackRecovery(this, scope, { clock.now }, wait = clock::wait)
    var live: Live? = null
    var session: PlaybackStateManager.PlaybackSession? = null
    var resolveResult: suspend (Target, Boolean) -> Resolution = { _, _ -> Resolution.Retry }
    var next: suspend (Target, Set<Long>) -> Target? = { failed, tried ->
        PlaybackService.nextFailedSelection(session, failed, tried) { "lossless" }
    }
    val attempts = mutableListOf<Attempt>()
    val commits = mutableListOf<Commit>()
    val abandoned = mutableListOf<Any>()
    val notices = mutableListOf<PlaybackNotice>()
    val evictions = mutableListOf<Pair<Long, String>>()
    var pauses = 0
        private set
    private var id = 0L

    fun close() = scope.cancel()
    fun bind(state: Int = Player.STATE_BUFFERING, position: Long = 0, playing: Boolean = false): Live {
        val commit = commits.last()
        return Live(Any(), commit.target, commit.id, commit.stream.localOnly, state, position, true, playing,
            actualLevel = commit.stream.level).also { live = it }
    }

    override fun nextId() = ++id
    override fun live() = live
    override suspend fun resolve(target: Target, retry: Boolean): Resolution {
        attempts.add(Attempt(target.songId, clock.now))
        return resolveResult(target, retry)
    }
    override fun evict(songId: Long, actualLevel: String): Job = Job().apply {
        evictions.add(songId to actualLevel)
        complete()
    }
    override fun commit(target: Target, stream: Stream, retry: Boolean, requestId: Long) {
        commits.add(Commit(target, stream, retry, requestId))
    }
    override suspend fun next(failed: Target, tried: Set<Long>) = next.invoke(failed, tried)
    override fun onChange() = Unit
    override fun notice(notice: PlaybackNotice) { notices.add(notice) }
    override fun unavailable(target: Target, reason: EntitlementReason) {
        notices.add(PlaybackNotice.Skipped(target.songId, target.title, reason))
    }
    override fun abandon(item: Any) { abandoned.add(item) }
    override fun pause() { pauses++ }

    companion object {
        val remote = Stream("https://cdn.invalid/full.flac", "lossless", trial = false, localOnly = false)
        val local = Stream("https://cache.ncrust.local/full.flac", "lossless", trial = false, localOnly = true)
    }
}

/** Drives coroutine delays and the injected deadline clock from one timeline, without wall-clock sleeps. */
internal class TestClock {
    private data class Timer(val time: Long, val resume: () -> Unit)
    private val timers = mutableListOf<Timer>()
    var now = 0L
        private set

    suspend fun wait(ms: Long) = suspendCancellableCoroutine<Unit> { cont ->
        val timer = Timer(now + ms) { cont.resume(Unit) }
        timers.add(timer)
        cont.invokeOnCancellation { timers.remove(timer) }
    }

    fun advanceTo(time: Long) {
        require(time >= now)
        while (true) {
            val timer = timers.minByOrNull { it.time }?.takeIf { it.time <= time } ?: break
            timers.remove(timer)
            now = timer.time
            timer.resume()
        }
        now = time
    }
}
