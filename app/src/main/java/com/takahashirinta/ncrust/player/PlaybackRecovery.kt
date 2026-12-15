package com.takahashirinta.ncrust.player

import androidx.media3.common.Player
import com.takahashirinta.ncrust.account.EntitlementReason
import com.takahashirinta.ncrust.account.PlaybackEntitlement
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.account.SongPrivilege
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** One playback command stream, on Main, independent of Activity/ViewModel lifetime. */
internal class PlaybackRecovery(
    private val host: Host,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long,
    private val stallMs: Long = 25_000L,
    private val budgetMs: Long = 55_000L,
    private val healthyMs: Long = 10_000L,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    data class Target(
        val songId: Long,
        val title: String,
        val artist: String,
        val artwork: String,
        val level: String, // Requested by this attempt, before any device/server fallback.
        val privilege: SongPrivilege?,
        val position: Long = 0L,
        val autoPlay: Boolean = true,
        val keepLive: Boolean = false,
        val preload: SongUrlResult? = null,
        val session: PlaybackStateManager.PlaybackSession? = null,
        val sessionBase: PlaybackStateManager.PlaybackSession? = null,
    )

    data class Stream(val url: String, val level: String, val trial: Boolean, val localOnly: Boolean,
        val entitlement: PlaybackEntitlement? = null)
    sealed interface Resolution {
        data class Play(val stream: Stream) : Resolution
        data class Reject(val reason: EntitlementReason) : Resolution
        data object Retry : Resolution
        data object Obsolete : Resolution
    }

    data class Live(
        val item: Any,
        val target: Target,
        val requestId: Long,
        val localOnly: Boolean,
        val state: Int,
        val position: Long,
        val wantsPlay: Boolean,
        val playing: Boolean,
        val actualLevel: String,
        val suppressed: Boolean = false,
    )

    interface Host {
        fun nextId(): Long
        fun live(): Live?
        suspend fun resolve(target: Target, retry: Boolean): Resolution
        fun commit(target: Target, stream: Stream, retry: Boolean, requestId: Long)
        /** Invalidate the failed entry even if the playback candidate is no longer allowed to retry. */
        fun evict(songId: Long, actualLevel: String): Job
        suspend fun next(failed: Target, tried: Set<Long>): Target?
        fun onChange()
        fun notice(notice: PlaybackNotice)
        fun unavailable(target: Target, reason: EntitlementReason)
        fun abandon(item: Any)
        fun pause()
    }

    private enum class Phase { RESOLVING, COMMITTING, PLAYBACK, BACKOFF }
    private class Candidate(var target: Target, val policy: PlaybackRetryPolicy) {
        var phase = Phase.RESOLVING
        var attemptId = 0L
        var stream: Stream? = null
        var boundItem: Any? = null
        var lastPlaying: Boolean? = null
        var lastLoading = false
        var playingAt: Long? = null
        var playingPosition = 0L
        var healthy = false
    }

    private var candidate: Candidate? = null
    private var attempt: Job? = null
    private var deadline: Job? = null
    private var stall: Job? = null
    private var health: Job? = null
    private var advance: Job? = null
    private val failedIds = linkedSetOf<Long>()
    private var ignoredItem: Any? = null
    private var lastFailed: Target? = null

    val pending: Target? get() = candidate?.takeIf { it.phase != Phase.PLAYBACK }?.target
    val isAdvancing: Boolean get() = advance?.isActive == true
    val currentTarget: Target? get() = candidate?.target
    val currentStream: Stream? get() = candidate?.takeIf { it.phase == Phase.COMMITTING }?.stream
    val navigationTarget: Target? get() = pending ?: lastFailed.takeIf { candidate == null }

    fun resetFailures() {
        failedIds.clear()
        lastFailed = null
    }

    fun start(target: Target, user: Boolean = true) {
        if (user) resetFailures()
        cancelWork()
        begin(target)
    }

    /** Used for explicit pause/seek-to-other/next and Service shutdown, never Activity detach. */
    fun cancel(resetFailures: Boolean = false) {
        ignoredItem = host.live()?.item
        if (resetFailures) resetFailures()
        cancelWork()
        host.onChange()
    }

    fun canCommit(requestId: Long): Boolean = candidate?.let {
        it.phase == Phase.COMMITTING && it.attemptId == requestId && it.policy.remainingMs() > 0L
    } == true

    fun onCommitFailed(requestId: Long) {
        if (canCommit(requestId)) candidate?.let { fail(it, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO) }
    }

    fun resumeDuringQualitySwitch(songId: Long) {
        val current = candidate ?: return
        if (pending?.keepLive == true && current.target.songId == songId && !current.target.autoPlay) {
            current.target = current.target.copy(autoPlay = true)
            host.onChange()
        }
    }

    /** Bind only the item that actually reached Exo. Followers (gapless/controller items) start here. */
    fun onPlayerChanged(live: Live?, discontinuity: Boolean = false) {
        if (live == null || live.item === ignoredItem) return
        var current = candidate
        if (current?.phase == Phase.COMMITTING && live.requestId == current.attemptId) {
            if (!canCommit(live.requestId)) return
            current.phase = Phase.PLAYBACK
            current.stream = null
            current.boundItem = live.item
            ignoredItem = null
            // The actual item now anchors navigation, but only healthy playback resets failedIds.
            lastFailed = null
            stall?.cancel()
            if (!current.target.autoPlay && !live.wantsPlay) {
                // A paused quality switch is committed; no autoplay recovery while paused.
                cancel()
                return
            }
            host.onChange()
        } else if (current?.boundItem !== live.item) {
            if (!live.wantsPlay || pending != null || isAdvancing) return
            cancelWork()
            current = newCandidate(live.target)
            current.phase = Phase.PLAYBACK
            current.attemptId = live.requestId
            current.boundItem = live.item
            lastFailed = null
            candidate = current
            armDeadline(current)
        }
        if (current.phase != Phase.PLAYBACK) return
        when {
            live.state == Player.STATE_ENDED -> {
                if (live.wantsPlay && (current.healthy || live.position > current.playingPosition && current.playingAt != null)) {
                    resetFailures()
                }
                cancel()
            }
            !live.wantsPlay -> cancel()
            else -> updatePlayback(current, live, discontinuity)
        }
    }

    /** A deliberate play of the same live item may follow an explicit pause or previous seek. */
    fun resume(live: Live?) {
        if (live == null) return
        ignoredItem = null
        onPlayerChanged(live)
    }

    fun onPlayerError(live: Live?, kind: PlaybackRetryPolicy.FailureKind) {
        if (live == null || !live.wantsPlay || live.item === ignoredItem) return
        if (candidate?.phase != Phase.PLAYBACK || candidate?.boundItem !== live.item) onPlayerChanged(live)
        val current = candidate ?: return
        if (current.phase != Phase.PLAYBACK || current.boundItem !== live.item) return
        fail(current, kind)
    }

    private fun newCandidate(target: Target) = Candidate(target, PlaybackRetryPolicy(
        maxElapsedMs = budgetMs, clockMs = clockMs,
    ).apply { beginSong(target.songId, target.level) })

    private fun begin(target: Target) {
        val current = newCandidate(target)
        candidate = current
        ignoredItem = host.live()?.item
        armDeadline(current)
        launchAttempt(current, retry = false)
    }

    private fun launchAttempt(current: Candidate, retry: Boolean, eviction: Job? = null) {
        current.phase = Phase.RESOLVING
        current.stream = null
        current.boundItem = null
        current.lastPlaying = null
        current.lastLoading = false
        current.playingAt = null
        current.attemptId = host.nextId()
        val requestId = current.attemptId
        armStall(current)
        host.onChange()
        // Do not join a cancelled resolver; the next candidate can start even if IO is still unwinding.
        attempt = scope.launch(start = CoroutineStart.LAZY) {
            val result = try {
                eviction?.join()
                host.resolve(current.target, retry)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Resolution.Retry
            }
            if (candidate !== current || current.attemptId != requestId || current.phase != Phase.RESOLVING) return@launch
            attempt = null
            if (current.policy.remainingMs() == 0L) {
                giveUp(current)
                return@launch
            }
            when (result) {
                Resolution.Obsolete -> cancel()
                Resolution.Retry -> fail(current, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
                is Resolution.Reject -> {
                    host.unavailable(current.target, result.reason)
                    giveUp(current, notify = false)
                }
                is Resolution.Play -> {
                    val target = current.target
                    val live = host.live()
                    val preserve = live?.takeIf { target.keepLive && it.target.songId == target.songId &&
                        it.state != Player.STATE_IDLE && it.state != Player.STATE_ENDED }
                    current.target = target.copy(position = preserve?.position ?: target.position,
                        autoPlay = preserve?.wantsPlay ?: target.autoPlay, keepLive = false, preload = null)
                    current.stream = result.stream
                    current.phase = Phase.COMMITTING
                    try {
                        host.commit(current.target, result.stream, retry, requestId)
                    } catch (_: Exception) {
                        fail(current, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
                    }
                }
            }
        }
        attempt?.start()
    }

    private fun updatePlayback(current: Candidate, live: Live, discontinuity: Boolean) {
        if (discontinuity || live.playing != current.lastPlaying) {
            if (!discontinuity && !live.playing && hasPlayed(current, live)) markHealthy(current)
            current.lastPlaying = live.playing
            current.playingAt = if (live.playing) clockMs() else null
            current.playingPosition = live.position
            health?.cancel()
            if (live.playing && !current.healthy) {
                health = scope.launch {
                    wait(healthyMs)
                    val latest = host.live()
                    if (candidate === current && latest?.item === current.boundItem && latest?.playing == true &&
                        hasPlayed(current, latest)) markHealthy(current)
                }
            }
        }
        // A READY item suppressed by temporary audio focus needs no loading. Leave it alone,
        // without marking it healthy or extending the deadline for a later loading failure.
        if (!current.healthy && current.policy.remainingMs() == 0L &&
            !live.playing && !live.waitingForFocus()) {
            giveUp(current)
            return
        }
        val loading = live.state == Player.STATE_BUFFERING
        if (loading != current.lastLoading) {
            current.lastLoading = loading
            if (loading) {
                if (current.healthy) beginRecoveryWindow(current)
                if (current.policy.remainingMs() == 0L) giveUp(current) else armStall(current)
            } else stall?.cancel()
        }
    }

    private fun Live.waitingForFocus(): Boolean = suppressed && state == Player.STATE_READY

    private fun hasPlayed(current: Candidate, live: Live): Boolean =
        current.playingAt?.let { clockMs() - it >= healthyMs } == true && live.position > current.playingPosition

    private fun markHealthy(current: Candidate) {
        resetFailures()
        current.healthy = true
        deadline?.cancel()
    }

    private fun beginRecoveryWindow(current: Candidate) {
        current.healthy = false
        current.policy.onPlaybackHealthy(current.target.songId)
        armDeadline(current)
    }

    private fun armDeadline(current: Candidate) {
        deadline?.cancel()
        deadline = scope.launch {
            wait(current.policy.remainingMs())
            if (candidate === current && !current.healthy) {
                val live = host.live()
                val bound = live?.takeIf { current.phase == Phase.PLAYBACK && it.item === current.boundItem }
                when {
                    bound?.waitingForFocus() == true -> Unit
                    bound?.playing == true -> if (hasPlayed(current, bound)) markHealthy(current) else Unit
                    else -> giveUp(current)
                }
            }
        }
    }

    private fun armStall(current: Candidate) {
        stall?.cancel()
        stall = scope.launch {
            wait(stallMs)
            if (candidate === current) fail(current, PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
        }
    }

    private fun fail(current: Candidate, kind: PlaybackRetryPolicy.FailureKind) {
        if (candidate !== current || current.phase == Phase.BACKOFF) return
        val live = host.live()?.takeIf { it.item === current.boundItem }
        if (current.healthy || live?.let { hasPlayed(current, it) } == true) {
            resetFailures()
            beginRecoveryWindow(current)
        }
        if (live != null) current.target = current.target.copy(position = live.position, autoPlay = live.wantsPlay)
        attempt?.cancel()
        stall?.cancel()
        health?.cancel()
        val failure = if (live?.localOnly == true) PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO else kind
        // IO retries the request; decoding must not resolve back to the same broken stream.
        val retryFrom = when (failure) {
            PlaybackRetryPolicy.FailureKind.DECODER_OR_FORMAT -> live?.actualLevel.orEmpty().ifBlank { current.target.level }
            PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO -> current.target.level
        }
        when (val decision = current.policy.onFailure(current.target.songId, retryFrom, failure)) {
            is PlaybackRetryPolicy.RetryDecision.GiveUpAndSkip -> giveUp(current)
            is PlaybackRetryPolicy.RetryDecision.Retry -> {
                current.phase = Phase.BACKOFF
                val eviction = live?.let { abandon(current, it) }
                current.target = current.target.copy(level = decision.nextLevel, preload = null)
                host.onChange()
                attempt = scope.launch(start = CoroutineStart.LAZY) {
                    if (decision.delayMs > 0L) wait(decision.delayMs)
                    if (candidate === current) {
                        if (current.policy.remainingMs() == 0L) giveUp(current)
                        else launchAttempt(current, retry = true, eviction = eviction)
                    }
                }
                attempt?.start()
            }
        }
    }

    private fun abandon(current: Candidate, live: Live): Job? {
        ignoredItem = live.item
        current.boundItem = null
        host.abandon(live.item)
        return if (live.localOnly) host.evict(live.target.songId, live.actualLevel) else null
    }

    private fun giveUp(current: Candidate, notify: Boolean = true) {
        val source = host.live()
        val bound = source?.takeIf { it.item === current.boundItem }
        val target = if (bound != null) current.target.copy(position = bound.position, autoPlay = bound.wantsPlay)
            else current.target
        ignoredItem = source?.item
        cancelWork()
        if (bound != null) abandon(current, bound)
        if (notify && target.title.isNotBlank()) host.notice(PlaybackNotice.LoadFailed(target.songId, target.title))
        if (target.keepLive && source?.target?.songId == target.songId &&
            source.state != Player.STATE_IDLE && source.state != Player.STATE_ENDED) {
            if (source.wantsPlay) resume(source)
            host.onChange()
            return
        }
        if (!target.autoPlay) {
            host.onChange()
            return
        }
        failedIds.add(target.songId)
        lastFailed = target
        advance = scope.launch(start = CoroutineStart.LAZY) {
            val next = try {
                if (failedIds.size >= PlaybackRetryPolicy.MAX_CONSECUTIVE_AUTO_SKIPS) null
                else host.next(target, failedIds.toSet())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            // A previously cancelled lookup may finish after a newer user command.
            ensureActive()
            advance = null
            if (next != null && next.songId !in failedIds) begin(next) else {
                host.pause()
                host.notice(PlaybackNotice.LoadFailedStopped(target.songId))
                host.onChange()
            }
        }
        advance?.start()
        host.onChange()
    }

    private fun cancelWork() {
        candidate = null
        attempt?.cancel()
        deadline?.cancel()
        stall?.cancel()
        health?.cancel()
        advance?.cancel()
        attempt = null
        deadline = null
        stall = null
        health = null
        advance = null
    }
}
