package com.takahashirinta.ncrust

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.decode.DataSource
import coil3.imageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.google.common.util.concurrent.ListenableFuture
import com.takahashirinta.ncrust.account.PlaybackItem
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.lyric.CachedLyrics
import com.takahashirinta.ncrust.lyric.LyricsCache
import com.takahashirinta.ncrust.network.CookieJarStore
import com.takahashirinta.ncrust.network.NcmApi
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.AudioCacheManager
import com.takahashirinta.ncrust.player.PlaybackRecovery
import com.takahashirinta.ncrust.player.PlaybackService
import com.takahashirinta.ncrust.player.PlaybackStateManager
import com.takahashirinta.ncrust.player.PlaybackStateManager.PlaybackSession
import com.takahashirinta.ncrust.player.SongUrlResult
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.zhCN
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Uses the installed debug app Service, real Media3 Binder and rendering, and only local PCM. */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class PlaybackServiceDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext
    private val component = ComponentName(app, PlaybackService::class.java)

    @Test
    fun singlePreviousSeeksCurrentSongWithoutResumingOrReplacingIt() = withPlayback(A, B) { controller, _ ->
        val queue = PlaybackSession(listOf(track(A), track(B)), queueIndex = 1, playMode = QueueModes.SINGLE)
        startAt(queue, B)

        await("B is playing cached PCM and its position advances") {
            val live = service.player
            controller.currentMediaItem?.mediaId == B.toString() && live.isPlaying && live.currentPosition >= 800L
        }
        onMain { controller.pause() }
        await("B is paused but not at the start") {
            !service.player.playWhenReady && !controller.playWhenReady && controller.currentPosition >= 800L
        }
        val installed = onMain { service.player.currentMediaItem }
        onMain {
            assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS))
            controller.seekToPrevious()
        }
        await("SINGLE previous seeks the real player and controller to zero") {
            service.player.currentPosition == 0L && controller.currentPosition == 0L
        }
        onMain {
            assertSame(installed, service.player.currentMediaItem)
            assertEquals(B.toString(), controller.currentMediaItem?.mediaId)
            assertFalse(service.player.playWhenReady)
            assertFalse(service.player.isPlaying)
            assertEquals(queue, PlaybackStateManager.latestSession)
        }
    }

    @Test
    fun transientAudioFocusReleasesTheReadyPlayerLockAndResumesWithoutActivity() {
        val screenOff = InstrumentationRegistry.getArguments().getString("checkScreenOff") == "true"
        withPlayback(A, B, fixtureLengthSeconds = if (screenOff) 210 else 10) { controller, activity ->
            checkFocusAndWakeTransitions(controller, activity, screenOff)
        }
    }

    private fun checkFocusAndWakeTransitions(
        controller: MediaController,
        activity: ActivityScenario<ComponentActivity>,
        screenOff: Boolean,
    ) {
        val power = app.getSystemService(PowerManager::class.java)
        val manager = app.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener { }
            .build()
        val automation = instrumentation.uiAutomation
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        val uid = app.applicationInfo.uid
        val uidPattern = Regex("uid=$uid(?:[, )]|$)")
        fun lockHeld(): Boolean = shell("dumpsys power").lineSequence().any {
            it.contains("PARTIAL_WAKE_LOCK") && it.contains("ExoPlayer:WakeLockManager") && uidPattern.containsMatchIn(it)
        }
        startAt(PlaybackSession(listOf(track(A), track(B)), queueIndex = 0, playMode = QueueModes.LINE), A)
        awaitPlaying(controller, A)
        val installed = onMain { service.player.currentMediaItem }
        activity.moveToState(Lifecycle.State.CREATED)
        if (screenOff) check(power.isInteractive) { "Start this dedicated device probe with the screen on" }
        try {
            if (screenOff) {
                shell("input keyevent KEYCODE_SLEEP")
                await("screen is no longer interactive") { !power.isInteractive }
            }
            val beforePlayback = onMain { service.player.currentPosition }
            SystemClock.sleep(800)
            val duringPlayback = onMain { service.player.currentPosition }
            assertTrue("background playback should advance and retain its CPU lock", duringPlayback > beforePlayback && lockHeld())
            assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, onMain { manager.requestAudioFocus(focus) })
            await("ready player retains its intention but is suppressed by transient focus loss") {
                val live = service.player
                live.playbackState == Player.STATE_READY && live.playWhenReady && !live.isPlaying &&
                    live.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            }
            val heldWhileSuppressed = lockHeld()
            Log.i(TAG, "Wake lock during transient focus loss: $heldWhileSuppressed; playback position=$duringPlayback; screenOff=$screenOff")
            assertFalse("focus-suppressed READY item must not hold its CPU lock", heldWhileSuppressed)
            val position = onMain { service.player.currentPosition }
            SystemClock.sleep(if (screenOff) 15_000L else 250L)
            assertFalse("the CPU lock must remain released during focus suppression", lockHeld())
            assertEquals(position, onMain { service.player.currentPosition })
            onMain { manager.abandonAudioFocusRequest(focus) }
            await("same item resumes after returning focus, without the Activity") {
                service.player.currentMediaItem === installed && service.player.isPlaying && service.player.currentPosition > position
            }
            assertTrue("resumed playback reacquires its CPU lock", lockHeld())
            if (screenOff) assertFalse("playback must not turn on the display", power.isInteractive)
            onMain { pressLegacyMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE) }
            await("media session pause stops the renderer") { !service.player.playWhenReady && !service.player.isPlaying }
            assertFalse("manual pause releases the CPU lock", lockHeld())
            onMain { pressLegacyMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY) }
            awaitPlaying(controller, A)
            assertTrue("media session play reacquires the CPU lock", lockHeld())
            Log.i(TAG, "Wake lock: playing held; transient loss released; resumed held; paused released; media play held; screenOff=$screenOff")
            if (screenOff) {
                // Sparse samples keep the test outside the playback loop while crossing a real track boundary.
                repeat(6) { sample ->
                    SystemClock.sleep(60_000)
                    assertFalse("display turned on during background playback", power.isInteractive)
                    val (id, offset) = onMain {
                        assertTrue("expected active background playback at minute ${sample + 1}", service.player.isPlaying)
                        service.player.currentMediaItem?.mediaId to service.player.currentPosition
                    }
                    val expected = if (sample < 3) A else B
                    assertEquals(expected.toString(), id)
                    assertTrue("expected playback to advance in $id", offset > 15_000L)
                    Log.i(TAG, "Screen-off minute ${sample + 1}: item=$id, positionMs=$offset")
                }
            }
        } finally {
            onMain { manager.abandonAudioFocusRequest(focus) }
            if (screenOff) shell("input keyevent KEYCODE_WAKEUP")
        }
    }

    @Test
    fun rapidControllerAndLegacyNextConfirmOneInFlightShuffleRoundWithoutActivity() {
        val first = CacheProbeGate()
        val second = CacheProbeGate()
        val third = CacheProbeGate()
        withPlayback(A, B, C, D, gates = mapOf(B to first, D to second, C to third)) { controller, activity ->
            val oldRound = PlaybackSession(
                listOf(track(A), track(B), track(C), track(D)), queueIndex = 0, playMode = QueueModes.SHUFFLE,
                shuffledIndices = listOf(3, 2, 1, 0), shuffledPosition = 3,
            )
            startAt(oldRound, A)
            // Acquire audio focus and start the media foreground service while the Activity is visible.
            awaitPlaying(controller, A)

            val upcoming = oldRound.copy(queueIndex = 1, shuffledIndices = listOf(1, 3, 2, 0), shuffledPosition = 0)
            val expected = upcoming.copy(queueIndex = 2, shuffledPosition = 2)
            val transitions = mutableListOf<String>()
            onMain {
                assertNoActivityCallbacks()
                recordTransitions(transitions)
                // Seed the selected next round at the production handoff. Fix B → D → C → A
                // rather than borrowing expectations from the production random generator.
                PlaybackService.startSelection(target(B).copy(session = upcoming, sessionBase = oldRound))
            }
            await("B's unconfirmed shuffle target is blocked") { first.entered }
            activity.moveToState(Lifecycle.State.CREATED)
            onMain {
                assertFalse((app as NcrustApplication).hasStartedActivity)
                assertUnconfirmedRound(controller, oldRound)
                assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
                controller.seekToNext()
            }
            await("AndroidX NEXT advances the pending round to D") { second.entered }
            onMain { pressLegacyNext() }
            await("legacy NEXT advances the pending round to C") { third.entered }
            onMain {
                assertUnconfirmedRound(controller, oldRound)
                third.release()
            }
            awaitPlaying(controller, C)
            onMain {
                assertNoActivityCallbacks()
                assertEquals(expected, PlaybackStateManager.latestSession)
                assertEquals(C, PlaybackStateManager.getState(app)?.songId)
                first.release()
                second.release()
            }
            await("both obsolete cache probes return after C was installed") { first.returned && second.returned }
            onMain {
                assertTrue(isCurrent(controller, C))
                assertEquals(listOf(C.toString()), transitions)
                assertEquals(expected, PlaybackStateManager.latestSession)
            }
        }
    }

    @Test
    fun stalePreloadAutoTransitionAlignsNewQueueWithoutRestoringOldRound() =
        withPlayback(A, B, C, D, gapless = true) { controller, _ ->
            val base = PlaybackSession(
                listOf(track(A), track(B), track(C)), queueIndex = 0, playMode = QueueModes.SHUFFLE,
                shuffledIndices = listOf(0, 1, 2), shuffledPosition = 0,
            )
            val planned = base.copy(queueIndex = 1, shuffledPosition = 1)
            val newer = PlaybackSession(
                listOf(track(D), track(A), track(B)), queueIndex = 1, playMode = QueueModes.SHUFFLE,
                shuffledIndices = listOf(1, 0, 2), shuffledPosition = 0,
            )
            val expected = newer.copy(queueIndex = 2, shuffledPosition = 2)
            startAt(base, A)
            awaitPlaying(controller, A)

            var autoTransitioned = false
            val staged = onMain {
                val live = service.player
                live.addListener(object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (mediaItem?.mediaId == B.toString() && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                            autoTransitioned = true
                        }
                    }
                })
                assertTrue(
                    "The original queue's B must actually be staged before publishing the new queue",
                    service.enqueuePreload(
                        source = checkNotNull(live.currentMediaItem), url = AudioCacheManager.cachedSyntheticUri(B, LEVEL),
                        songId = B, title = track(B).name, artist = "", artwork = "", level = LEVEL,
                        isTrial = false, entitlement = null, base = base, next = planned, requestedLevel = "higher",
                    ),
                )
                assertEquals(2, live.mediaItemCount)
                val nextItem = live.getMediaItemAt(1)
                assertEquals(B.toString(), nextItem.mediaId)
                PlaybackStateManager.saveSession(app, newer)
                // Shorten the wait without using NEXT (which deliberately clears the staged preload).
                live.seekTo(live.duration - 700L)
                nextItem
            }
            await("the previously staged B is confirmed by a real automatic Media3 transition") {
                autoTransitioned && isCurrent(controller, B) && service.player.isPlaying && controller.isPlaying
            }
            onMain {
                assertNoActivityCallbacks()
                assertSame(staged, service.player.currentMediaItem)
                assertEquals(1, service.player.mediaItemCount)
                assertEquals(expected, PlaybackStateManager.latestSession)
                assertEquals(B, PlaybackStateManager.getState(app)?.songId)
                val now = checkNotNull(service.currentNowPlaying())
                assertEquals(LEVEL, now.actualLevel)
                assertEquals("higher", now.requestedLevel)
            }
        }

    @Test
    fun nextRealignsNewShuffleSnapshotFromInstalledTrackWhenNothingIsPending() =
        withPlayback(A, B, C, D) { controller, _ ->
            val original = PlaybackSession(listOf(track(A), track(B)), queueIndex = 0, playMode = QueueModes.LINE)
            startAt(original, A)
            awaitPlaying(controller, A)

            // A is installed, but the replacement snapshot points to C in A → D → C → B.
            // NEXT from A must take D; following the unaligned cursor would take B.
            val replacement = PlaybackSession(
                listOf(track(A), track(B), track(C), track(D)), queueIndex = 2, playMode = QueueModes.SHUFFLE,
                shuffledIndices = listOf(0, 3, 2, 1), shuffledPosition = 2,
            )
            onMain {
                assertNoActivityCallbacks()
                assertNull(PlaybackService.recovery.pending)
                PlaybackStateManager.saveSession(app, replacement)
                assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
                controller.seekToNext()
            }
            awaitPlaying(controller, D)
            onMain {
                assertEquals(replacement.copy(queueIndex = 3, shuffledPosition = 1), PlaybackStateManager.latestSession)
            }
        }

    @Test
    fun pausedQualitySwitchAndSameSongReselectionPreservePosition() =
        withPlayback(A, extraCacheEntries = listOf(A to "higher")) { controller, _ ->
            val queue = PlaybackSession(listOf(track(A)), queueIndex = 0, playMode = QueueModes.LINE)
            startAt(queue, A)
            awaitPlaying(controller, A)
            onMain {
                controller.pause()
                controller.seekTo(3_500L)
            }
            await("A is paused and ready at the nonzero seek point") {
                val live = service.player
                !live.playWhenReady && !controller.playWhenReady && live.playbackState == Player.STATE_READY &&
                    live.currentPosition in 3_450L..3_550L && controller.currentPosition in 3_450L..3_550L
            }

            val store = ViewModelStore()
            val lyricsMemory = LyricsCache::class.java.getDeclaredField("memory").apply { isAccessible = true }
            val previousLyrics = onMain {
                // The real ViewModel must not scrobble to a signed-in account or fetch fixture lyrics.
                check(!RetrofitClient.getCookie().orEmpty().contains("MUSIC_U")) { "Use a signed-out debug install" }
                lyricsMemory.get(LyricsCache).also {
                    lyricsMemory.set(LyricsCache, mutableMapOf(A.toString() to CachedLyrics("", "", 0L)))
                }
            }
            try {
                val vm = onMain {
                    ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app as Application))
                        .get(PlayerViewModel::class.java)
                }
                val (oldItem, pausedAt) = onMain {
                    val live = service.player
                    assertEquals(0, vm.currentQualityIndex.value)
                    (checkNotNull(live.currentMediaItem) to live.currentPosition).also { vm.switchCurrentSongQuality(1) }
                }
                await("the higher-tier cache item is installed and ready") {
                    service.currentNowPlaying()?.actualLevel == "higher" && service.player.playbackState == Player.STATE_READY &&
                        controller.playbackState == Player.STATE_READY && vm.currentQualityIndex.value == 1
                }
                val resumedItem = onMain {
                    val live = service.player
                    val switched = checkNotNull(live.currentMediaItem)
                    assertTrue("Quality switch must install a different source for A", switched !== oldItem)
                    assertEquals(AudioCacheManager.cacheKey(A, "higher"), switched.localConfiguration?.customCacheKey)
                    assertTrue(isCurrent(controller, A))
                    assertFalse(live.playWhenReady)
                    assertFalse(controller.playWhenReady)
                    assertFalse(live.isPlaying)
                    assertFalse(controller.isPlaying)
                    val positionRange = (pausedAt - 100L)..(pausedAt + 100L)
                    assertTrue("Exo lost the paused position: ${live.currentPosition}", live.currentPosition in positionRange)
                    assertTrue("Media3 lost the paused position: ${controller.currentPosition}", controller.currentPosition in positionRange)

                    // Default in-app reselection must not call a seek/restart or replace the paused item.
                    vm.playSong(A, title = track(A).name)
                    assertNull(PlaybackService.recovery.pending)
                    assertSame(switched, live.currentMediaItem)
                    assertTrue("Reselection reset the position: ${live.currentPosition}", live.currentPosition in positionRange)
                    switched
                }
                await("reselecting A resumes playback and advances from its preserved position") {
                    isCurrent(controller, A) && service.player.isPlaying && controller.isPlaying &&
                        service.player.currentPosition > pausedAt + 150L && controller.currentPosition > pausedAt + 150L
                }
                onMain {
                    assertSame(resumedItem, service.player.currentMediaItem)
                    assertEquals(1, service.player.mediaItemCount)
                    assertEquals(queue, PlaybackStateManager.latestSession)
                }
            } finally {
                onMain {
                    store.clear()
                    lyricsMemory.set(LyricsCache, previousLyrics)
                }
            }
        }

    @Test
    fun cachedAutoAdvanceDefersLyricsUntilActivityReturns() = withPlayback(A, B) { controller, activity ->
        val fixture = app.getSharedPreferences("ncrust_lyrics_cache", Context.MODE_PRIVATE)
        val apiDelegate = RetrofitClient::class.java.getDeclaredField("api\$delegate").apply { isAccessible = true }
        val lyricsMemory = LyricsCache::class.java.getDeclaredField("memory").apply { isAccessible = true }
        val store = ViewModelStore()
        val calls = ConcurrentHashMap<Long, AtomicInteger>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.url.encodedPath == "/api/song/lyric")
            val form = request.body as FormBody
            val id = (0 until form.size).first { form.name(it) == "id" }.let { form.value(it).toLong() }
            val count = calls.computeIfAbsent(id) { AtomicInteger() }.incrementAndGet()
            val body = if (id == A && count == 1) """{"code":503}"""
                else """{"code":200,"lrc":{"lyric":"[00:01.00]Fixture lyric $id"}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(NcmApi::class.java)
        val previousDisk = fixture.getString("entries", null)
        val (previousApi, previousLyrics) = onMain {
            check(!RetrofitClient.getCookie().orEmpty().contains("MUSIC_U"))
            (apiDelegate.get(null) to lyricsMemory.get(LyricsCache)).also {
                apiDelegate.set(null, lazyOf(api))
                lyricsMemory.set(LyricsCache, mutableMapOf<String, CachedLyrics>())
            }
        }
        try {
            val vm = onMain {
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app as Application))
                    .get(PlayerViewModel::class.java)
            }
            startAt(PlaybackSession(listOf(track(A), track(B)), queueIndex = 0, playMode = QueueModes.LINE), A)
            awaitPlaying(controller, A)
            await("visible Activity requests the first song's lyrics") { calls[A]?.get() == 1 }
            activity.moveToState(Lifecycle.State.CREATED)
            onMain { assertFalse((app as NcrustApplication).hasStartedActivity) }
            // Wait past the first retry deadline without changing tracks, so a track change cannot cancel it.
            runBlocking { delay(1_100L) }
            onMain { controller.seekTo(9_500L) }
            await("B naturally advances in the background and has time to request lyrics") {
                isCurrent(controller, B) && service.player.isPlaying && service.player.currentPosition >= 1_200L
            }
            assertEquals("Cached background advance must not request B's lyrics", 0, calls[B]?.get() ?: 0)
            assertEquals("Stopping the Activity cancels retries for A", 1, calls[A]?.get())
            activity.moveToState(Lifecycle.State.RESUMED)
            await("returning to the Activity loads lyrics for the current song only") {
                vm.lyricsSongId.value == B && !vm.lyricsLoading.value
            }
            assertEquals(1, calls[B]?.get())
        } finally {
            onMain {
                store.clear()
                apiDelegate.set(null, previousApi)
                lyricsMemory.set(LyricsCache, previousLyrics)
                fixture.edit().putString("entries", previousDisk).apply()
            }
        }
    }

    @Test
    fun allUnavailableCyclicQueueStopsAndNewSelectionPlays() =
        withPlayback(A, C, unavailableInOrder = listOf(B, D)) { controller, _ ->
            startAt(PlaybackSession(listOf(track(A)), queueIndex = 0, playMode = QueueModes.LINE), A)
            awaitPlaying(controller, A)
            val unavailable = PlaybackSession(listOf(track(B), track(D)), queueIndex = 0, playMode = QueueModes.CYCLE)
            val transitions = mutableListOf<String>()
            try {
                onMain {
                    assertNoActivityCallbacks()
                    PlaybackService.clearRecoveryNotice()
                    recordTransitions(transitions)
                }
                startAt(unavailable, B)
                await("the cyclic queue exhausts B and D and pauses A without installing either") {
                    PlaybackService.lastRecoveryNotice == PlaybackNotice.LoadFailedStopped(D) &&
                        PlaybackService.recovery.pending == null && !PlaybackService.recovery.isAdvancing &&
                        isCurrent(controller, A) && !service.player.playWhenReady && !controller.playWhenReady
                }
                onMain {
                    assertTrue("Unavailable songs must not be installed: $transitions", transitions.isEmpty())
                    assertEquals(unavailable, PlaybackStateManager.latestSession)
                }
                val replacement = PlaybackSession(listOf(track(C)), queueIndex = 0, playMode = QueueModes.LINE)
                startAt(replacement, C)
                awaitPlaying(controller, C)
                onMain {
                    assertEquals(listOf(C.toString()), transitions)
                    assertEquals(replacement, PlaybackStateManager.latestSession)
                    assertEquals(C, PlaybackStateManager.getState(app)?.songId)
                }
            } finally {
                onMain { PlaybackService.clearRecoveryNotice() }
            }
        }

    @Test
    fun appStopClearsItemsAndSessionDespiteLateNextResult() {
        val delayed = CacheProbeGate()
        withPlayback(A, B, gates = mapOf(B to delayed)) { controller, _ ->
            val queue = PlaybackSession(listOf(track(A), track(B)), queueIndex = 0, playMode = QueueModes.LINE)
            startAt(queue, A)
            awaitPlaying(controller, A)
            // This case tests app stop; the other navigation cases exercise AndroidX NEXT itself.
            onMain { sendServiceAction("next") }
            await("B's cache probe is in flight when the app receives stop") { delayed.entered }
            val transitions = mutableListOf<String>()
            val stopping = onMain {
                assertTrue(isCurrent(controller, A))
                assertEquals(B, PlaybackService.recovery.pending?.songId)
                assertEquals(queue, PlaybackStateManager.latestSession)
                assertEquals(A, PlaybackStateManager.getState(app)?.songId)
                recordTransitions(transitions)
                service.also { sendServiceAction("stop") }
            }
            // Assert stop canceled the work before releasing either the resolver or the binding.
            await("app stop cancels pending B and clears both timelines and saved playback while bound") {
                PlaybackService.instance === stopping && controller.isConnected &&
                    PlaybackService.recovery.pending == null && !PlaybackService.recovery.isAdvancing &&
                    stopping.player.mediaItemCount == 0 && stopping.player.playbackState == Player.STATE_IDLE &&
                    controller.mediaItemCount == 0 && controller.currentMediaItem == null &&
                    PlaybackStateManager.latestSession == null && PlaybackStateManager.getState(app) == null
            }
            onMain { delayed.release() }
            await("the canceled probe returns while the Service is still bound") { delayed.returned }
            onMain {
                assertSame(stopping, PlaybackService.instance)
                assertTrue(controller.isConnected)
                assertEquals(0, stopping.player.mediaItemCount)
                assertEquals(Player.STATE_IDLE, stopping.player.playbackState)
                assertEquals(0, controller.mediaItemCount)
                assertNull(PlaybackService.recovery.pending)
                assertTrue("Unexpected media transitions after stop: $transitions", transitions.isEmpty())
                assertNull(PlaybackStateManager.latestSession)
                assertNull(PlaybackStateManager.getState(app))
                controller.release()
            }
            await("app-stopped Service is destroyed after releasing its controller") { serviceIsGone() }
            assertNull(runBlocking { PlaybackStateManager.getSession(app) })
        }
    }

    @Test
    fun lateControllerSetMediaItemDoesNotReplaceOrClearNewAppSelection() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val responded = CountDownLatch(1)
        // Miss B at the requested standard tier, but return a playable, disk-only URL at the actual tier.
        val actualLevel = "higher"
        val oldUrl = AudioCacheManager.cachedSyntheticUri(B, actualLevel)
        val fake = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val isSongUrl = request.url.encodedPath == "/eapi/song/enhance/player/url/v1"
            val body = if (isSongUrl) {
                entered.countDown()
                check(release.await(30, TimeUnit.SECONDS)) { "Song URL response was never released" }
                """{"data":[{"id":$B,"code":200,"level":"$actualLevel","url":"$oldUrl"}]}"""
            } else """{"code":404}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build().also {
                    if (isSongUrl) responded.countDown()
                }
        }.build()
        val transport = RetrofitClient::class.java.getDeclaredField("plainClient\$delegate").apply { isAccessible = true }
        val original = onMain {
            assertIdleInstall()
            transport.get(null).also { transport.set(null, lazyOf(fake)) }
        }
        try {
            withPlayback(C, extraCacheEntries = listOf(B to actualLevel)) { controller, _ ->
                try {
                    onMain {
                        assertTrue(controller.isCommandAvailable(Player.COMMAND_SET_MEDIA_ITEM))
                        controller.setMediaItem(MediaItem.Builder().setMediaId("song:$B").build())
                    }
                    assertTrue("B did not reach the real song URL lookup", entered.await(10, TimeUnit.SECONDS))
                    val newer = PlaybackSession(listOf(track(C)), queueIndex = 0, playMode = QueueModes.LINE)
                    onMain {
                        // Match the app's explicit selection handoff without mounting MainScreen.
                        PlaybackService.invalidateQueueLoads()
                        PlaybackStateManager.saveSession(app, newer)
                        PlaybackService.startSelection(target(C))
                    }
                    await("the app installs and plays C while B is still resolving") {
                        service.player.currentMediaItem?.mediaId == C.toString() && service.player.isPlaying
                    }
                    val staleTransitions = mutableListOf<String?>()
                    val installed = onMain {
                        val live = service.player
                        val item = checkNotNull(live.currentMediaItem)
                        live.addListener(object : Player.Listener {
                            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                                if (mediaItem !== item) staleTransitions += mediaItem?.mediaId
                            }
                        })
                        assertEquals(Player.REPEAT_MODE_OFF, live.repeatMode)
                        item
                    }
                    release.countDown()
                    assertTrue("The fake did not return B's playable URL", responded.await(10, TimeUnit.SECONDS))
                    // In Media3 1.4.1 this command queues behind setMediaItem on the same controller.
                    // Observe it on Exo, not the controller's optimistic state.
                    onMain {
                        assertTrue(controller.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE))
                        controller.repeatMode = Player.REPEAT_MODE_ALL
                    }
                    await("Media3 finishes the old setMediaItem command") {
                        service.player.repeatMode == Player.REPEAT_MODE_ALL
                    }
                    onMain {
                        assertTrue("The late result changed Exo's item: $staleTransitions", staleTransitions.isEmpty())
                        assertEquals(1, service.player.mediaItemCount)
                        assertSame(installed, service.player.currentMediaItem)
                        assertEquals(newer, PlaybackStateManager.latestSession)
                    }
                } finally {
                    release.countDown()
                }
            }
        } finally {
            // Keep the transport local if a timed-out teardown left the fixture alive.
            if (!fixtureOwnsProcess) onMain { transport.set(null, original) }
        }
    }

    @Test
    fun tappingCurrentHomeSongReusesThePlayingItemAndPosition() {
        val probes = mutableListOf<Long>()
        withPlayback(A, observeCacheProbe = { probes += it }) { controller, activity ->
            val song = track(A)
            val lyricsField = LyricsCache::class.java.getDeclaredField("memory").apply { isAccessible = true }
            val previousLyrics = onMain {
                check(!CookieManager.hasCookie(app) && !CookieJarStore.hasLoginCredential(RetrofitClient.getCookie())) {
                    "Use a signed-out debug install"
                }
                val epoch = RetrofitClient.sessionEpoch()
                ContentCache.putHomeProfile(epoch, PlaylistApi.UserProfile(A, "", ""))
                ContentCache.putHomeDailySongs(epoch, listOf(song))
                ContentCache.putHomeRecommendPlaylists(epoch, emptyList())
                ContentCache.homeNewSongs = emptyList()
                ContentCache.markHomeWarmed(epoch)
                PlaybackStateManager.clearState(app)
                lyricsField.get(LyricsCache).also {
                    lyricsField.set(LyricsCache, mutableMapOf(A.toString() to CachedLyrics("", "", 0L)))
                }
            }
            val positionJumps = mutableListOf<Long>()
            val positionListener = object : Player.Listener {
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int,
                ) { positionJumps += newPosition.positionMs }
            }
            try {
                activity.onActivity { host ->
                    host.enableEdgeToEdge()
                    host.setContent {
                        NcrustTheme(themeIndex = 0, isDark = true) {
                            CompositionLocalProvider(LocalStrings provides zhCN) { MainScreen() }
                        }
                    }
                }
                tapVisibleLabel(zhCN.tabHome)
                val row = tapVisibleLabel(song.name)
                awaitPlaying(controller, A)
                tapVisibleLabel(zhCN.collapsePlayer)
                onMain {
                    controller.pause()
                    controller.seekTo(3_500L)
                }
                await("the current row's song is paused at 3.5 seconds") {
                    isCurrent(controller, A) && !controller.playWhenReady && !service.player.playWhenReady &&
                        controller.currentPosition in 3_450L..3_550L && service.player.currentPosition in 3_450L..3_550L
                }
                val installed = onMain {
                    service.player.addListener(positionListener)
                    checkNotNull(service.player.currentMediaItem)
                }
                val reselection = tapVisibleLabel(song.name, near = row)
                assertTrue("The second tap must land on the same Home tile", Rect.intersects(row, reselection))
                await("the second Home tap resumes from the retained position", timeoutMs = 2_000L) {
                    isCurrent(controller, A) && controller.isPlaying && service.player.isPlaying &&
                        controller.currentPosition >= 3_450L && service.player.currentPosition >= 3_450L
                }
                onMain {
                    assertSame(installed, service.player.currentMediaItem)
                    assertTrue("The second tap sought below the retained position: $positionJumps",
                        positionJumps.none { it < 3_450L })
                    assertEquals(listOf(A), probes)
                }
            } finally {
                try {
                    onMain { service.player.removeListener(positionListener) }
                } finally {
                    try {
                        activity.close()
                    } finally {
                        onMain {
                            lyricsField.set(LyricsCache, previousLyrics)
                            ContentCache.clearAll()
                        }
                    }
                }
            }
        }
    }

    private fun tapVisibleLabel(label: String, near: Rect? = null): Rect {
        val automation = instrumentation.uiAutomation
        fun descendants(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
            yield(node)
            repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(descendants(child)) } }
        }
        val deadline = SystemClock.uptimeMillis() + 5_000L
        var previous: Rect? = null
        var since = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            // The page stays composed under the full player; do not reuse its covered accessibility bounds.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) automation.clearCache()
            val bounds = automation.rootInActiveWindow?.let(::descendants)?.firstNotNullOfOrNull { node ->
                if (!node.isVisibleToUser || (node.text?.toString() != label && node.contentDescription?.toString() != label)) {
                    null
                } else {
                    generateSequence(node) { it.parent }.firstOrNull { it.isClickable }?.let { clickable ->
                        Rect().also(clickable::getBoundsInScreen).takeIf { !it.isEmpty && (near == null || Rect.intersects(it, near)) }
                    }
                }
            }
            val now = SystemClock.uptimeMillis()
            if (bounds != previous) { previous = bounds; since = now }
            if (bounds != null && now - since >= 250) {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val touch = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action,
                        bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    try {
                        touch.source = InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(automation.injectInputEvent(touch, true))
                    } finally {
                        touch.recycle()
                    }
                }
                return bounds
            }
            SystemClock.sleep(20)
        }
        throw AssertionError("No visible clickable Home/player node for '$label'")
    }

    @Test
    fun media3AndNotificationShareOneArtworkGet() = withPlayback(A) { controller, _ ->
        ArtworkServer().use { server ->
            val controlUri = server.url("control")
            val control = runBlocking {
                app.imageLoader.execute(ImageRequest.Builder(app).data(controlUri).size(1024, 1024)
                    .allowHardware(false).build())
            }
            assertTrue(control is SuccessResult)
            assertEquals(1, server.gets("control"))

            val artwork = server.url("playing")
            val modernField = PlaybackService::class.java.getDeclaredField("mediaSession").apply { isAccessible = true }
            val compatField = PlaybackService::class.java.getDeclaredField("mediaSessionCompat").apply { isAccessible = true }
            val (bitmap, compat) = onMain {
                val modern = modernField.get(service) as MediaLibrarySession
                val legacy = compatField.get(service) as MediaSessionCompat
                val request = modern.bitmapLoader.loadBitmap(Uri.parse(artwork))
                PlaybackStateManager.saveSession(app, PlaybackSession(listOf(track(A)), 0, QueueModes.LINE))
                PlaybackService.startSelection(target(A).copy(artwork = artwork))
                request to MediaControllerCompat(app, legacy.sessionToken)
            }
            assertEquals(ART_COLOR, bitmap.get(10, TimeUnit.SECONDS).getPixel(0, 0))
            awaitPlaying(controller, A)
            await("notification/legacy session receives the fixture artwork") {
                compat.metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_ART)?.getPixel(0, 0) == ART_COLOR
            }
            val actual = server.gets("playing")
            Log.i(TAG, "Artwork GETs: Coil-only=${server.gets("control")}, Coil+Media3=$actual")
            assertEquals("The same artwork must not be downloaded twice", 1, actual)
        }
    }

    @Test
    fun artworkCacheRetriesNotFoundAndKeepsSuccessfulResponsesIgnoringCacheControl() = runBlocking {
        ArtworkServer(notFoundOnce = "cover").use { server ->
            val url = server.url("cover")
            val loader = app.imageLoader
            val request = ImageRequest.Builder(app).data(url).size(128, 128).allowHardware(false).build()
            try {
                assertTrue(loader.execute(request) is ErrorResult)
                val recovered = loader.execute(request) as SuccessResult
                assertEquals(DataSource.NETWORK, recovered.dataSource)
                assertEquals(2, server.gets("cover"))

                loader.memoryCache?.remove(checkNotNull(recovered.memoryCacheKey))
                val cached = loader.execute(request) as SuccessResult
                assertEquals(DataSource.DISK, cached.dataSource)
                assertEquals(2, server.gets("cover"))
            } finally {
                loader.diskCache?.remove(url)
            }
        }
    }

    private class ArtworkServer(private val notFoundOnce: String? = null) : AutoCloseable {
        private val counts = ConcurrentHashMap<String, AtomicInteger>()
        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val png = ByteArrayOutputStream().apply {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(ART_COLOR)
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, this))
            } finally {
                bitmap.recycle()
            }
        }.toByteArray()
        private val worker = thread(name = "artwork-loopback", isDaemon = true) {
            try {
                while (true) socket.accept().use { connection ->
                    connection.soTimeout = 5_000
                    val input = connection.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val parts = input.readLine()?.split(' ').orEmpty()
                    while (!input.readLine().isNullOrEmpty()) { /* consume request headers */ }
                    val notFound = if (parts.firstOrNull() == "GET") {
                        val path = parts[1].substringBefore('?').substringAfterLast('/')
                        val count = counts.computeIfAbsent(path) { AtomicInteger() }.incrementAndGet()
                        path == notFoundOnce && count == 1
                    } else false
                    val status = if (notFound) "404 Not Found" else "200 OK"
                    val body = if (notFound) byteArrayOf() else png
                    val cacheControl = if (notFound) "max-age=3600" else "no-store"
                    val headers = "HTTP/1.1 $status\r\nContent-Type: image/png\r\nCache-Control: $cacheControl\r\n" +
                        "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    connection.getOutputStream().apply { write(headers.toByteArray(Charsets.US_ASCII)); write(body); flush() }
                }
            } catch (e: SocketException) {
                if (!socket.isClosed) throw e
            }
        }

        // An explicit size query avoids differing CDN normalization between the two consumers.
        fun url(name: String) = "http://127.0.0.1:${socket.localPort}/${System.nanoTime()}/$name?param=1080y1080"
        fun gets(name: String) = counts[name]?.get() ?: 0
        override fun close() { socket.close(); worker.join(6_000) }
    }

    private fun withPlayback(
        vararg songs: Long,
        gates: Map<Long, CacheProbeGate> = emptyMap(),
        gapless: Boolean = false,
        extraCacheEntries: List<Pair<Long, String>> = emptyList(),
        unavailableInOrder: List<Long> = emptyList(),
        observeCacheProbe: (Long) -> Unit = {},
        fixtureLengthSeconds: Int = 10,
        test: (MediaController, ActivityScenario<ComponentActivity>) -> Unit,
    ) {
        onMain { assertIdleInstall() }
        val entries = songs.map { it to LEVEL } + extraCacheEntries
        val temp = TemporaryFolder(app.cacheDir)
        temp.create()
        var db: SQLiteDatabase? = null
        var fixtureStorage: AudioCacheManager.Storage? = null
        try {
            val dir = temp.newFolder("audio")
            val index = SQLiteDatabase.openOrCreateDatabase(temp.newFile("index.db"), null).also { db = it }
            val database = object : DatabaseProvider {
                override fun getReadableDatabase() = index
                override fun getWritableDatabase() = index
            }
            val cache = SimpleCache(dir, NoOpCacheEvictor(), database)
            try {
                cache.checkInitialization()
                entries.forEach { (id, level) -> seedWav(cache, id, level, fixtureLengthSeconds) }
            } finally {
                cache.release()
            }
            val storage = AudioCacheManager.Storage({ dir }, { database }, {
                app.getSharedPreferences("media3_device_test_cache", Context.MODE_PRIVATE)
            }).also { fixtureStorage = it }
            val cacheField = AudioCacheManager::class.java.getDeclaredField("production").apply { isAccessible = true }
            val recoveryField = PlaybackService::class.java.getDeclaredField("recovery").apply { isAccessible = true }
            val previousSession = runBlocking { PlaybackStateManager.getSession(app) }
            val settings = app.getSharedPreferences("ncrust_settings", Context.MODE_PRIVATE)
            val previousSettings = settings.all.filterKeys { it in FIXTURE_SETTINGS }
            val unexpectedFetches = mutableListOf<Pair<Long, String>>()
            val unavailableFetches = mutableListOf<Long>()
            val job = SupervisorJob()
            val host = PlaybackService.RecoveryHost(app, isFullyCached = { id, level ->
                observeCacheProbe(id)
                val cached = withContext(Dispatchers.IO) { storage.isFullyCached(id, level) }
                gates[id]?.hold()
                cached
            }, fetchSongUrl = { id, level, _ ->
                if (id in unavailableInOrder) {
                    unavailableFetches += id
                    // A definitive entitlement rejection exercises queue exhaustion without network retry delays.
                    SongUrlResult(null, null, level, PlaybackItem(code = 404, fee = 4), null)
                } else {
                    unexpectedFetches += id to level
                    SongUrlResult(null, null, level, null, null, networkError = true)
                }
            })
            val recovery = PlaybackRecovery(host, CoroutineScope(Dispatchers.Main + job), SystemClock::elapsedRealtime)
            val (previousRecovery, previousStorage, previousSong) = onMain {
                assertIdleInstall()
                PlaybackService.initializeRecovery(app)
                val baseline = PlaybackService.recovery
                // A prior UI fixture can request a song without ever creating a Service.
                if (baseline.currentTarget != null || baseline.isAdvancing) {
                    Log.i(TAG, "Canceling orphan playback: pending=${baseline.pending?.songId}, advancing=${baseline.isAdvancing}")
                    PlaybackService.invalidateQueueLoads()
                    baseline.cancel(resetFailures = true)
                }
                val original = Triple(baseline, cacheField.get(AudioCacheManager), PlaybackStateManager.getState(app))
                fixtureOwnsProcess = true
                cacheField.set(AudioCacheManager, storage)
                recoveryField.set(null, recovery)
                original
            }
            var activity: ActivityScenario<ComponentActivity>? = null
            var future: ListenableFuture<MediaController>? = null
            var failure: Throwable? = null
            try {
                settings.edit().putInt("wifi_quality", 0).putInt("mobile_quality", 0)
                    .putBoolean("gapless_playback", gapless).apply()
                entries.forEach { (id, level) -> check(storage.isFullyCached(id, level)) }
                // An empty foreground Activity allows foreground-service startup without a ViewModel.
                val foreground = ActivityScenario.launch(ComponentActivity::class.java).also { activity = it }
                val connection = onMain { MediaController.Builder(app, SessionToken(app, component)).buildAsync() }
                    .also { future = it }
                test(connection.get(10, TimeUnit.SECONDS), foreground)
                onMain {
                    assertTrue("Unexpected URL requests: $unexpectedFetches", unexpectedFetches.isEmpty())
                    assertEquals("Unavailable songs must be resolved once in queue order", unavailableInOrder, unavailableFetches)
                }
            } catch (error: Throwable) {
                failure = error
                throw error
            } finally {
                try {
                    onMain {
                        try {
                            // Quiesce the player before unbinding: Media3's own notification can start the Service.
                            PlaybackService.instance?.stopPlaybackService() ?: recovery.cancel(resetFailures = true)
                        } finally {
                            job.cancel()
                            gates.values.forEach { it.release() }
                            try {
                                future?.let { MediaController.releaseFuture(it) }
                            } finally {
                                app.stopService(Intent().setComponent(component))
                            }
                        }
                    }
                    // Media3 1.4.1 may defer unbinding by up to 30 s with outstanding commands.
                    // SystemUI's media-resume probe can briefly bind/destroy the Service after its
                    // media button session disappears. Require sustained absence, not one gap.
                    var goneSince = 0L
                    await("fixture Service destroyed and resolver drained", timeoutMs = 35_000L) {
                        val now = SystemClock.uptimeMillis()
                        if (serviceIsGone() && job.isCompleted) {
                            if (goneSince == 0L) goneSince = now
                            now - goneSince >= 500L
                        } else {
                            goneSince = 0L
                            false
                        }
                    }
                    instrumentation.waitForIdleSync()
                    onMain {
                        check(serviceIsGone()) { "PlaybackService restarted during fixture teardown" }
                        recoveryField.set(null, previousRecovery)
                        cacheField.set(AudioCacheManager, previousStorage)
                        settings.edit().apply {
                            FIXTURE_SETTINGS.forEach { key ->
                                when (val old = previousSettings[key]) {
                                    is Int -> putInt(key, old)
                                    is Boolean -> putBoolean(key, old)
                                    else -> remove(key)
                                }
                            }
                        }.apply()
                        PlaybackStateManager.clearState(app)
                        previousSession?.let { PlaybackStateManager.saveSession(app, it) }
                        previousSong?.let {
                            PlaybackStateManager.saveState(app, it.songId, it.songName, it.songArtist, it.songArtwork, it.isPlaying)
                        }
                        fixtureOwnsProcess = false
                    }
                } catch (cleanup: Throwable) {
                    // Keep the first failure, and fail closed instead of swapping a live Service's dependencies.
                    if (failure == null) throw cleanup else failure.addSuppressed(cleanup)
                } finally {
                    activity?.close()
                }
            }
        } finally {
            // A teardown timeout leaves the Service's cache available and prevents another test from taking it over.
            if (!fixtureOwnsProcess) {
                try {
                    fixtureStorage?.close()
                } finally {
                    db?.close()
                    temp.delete()
                }
            }
        }
    }

    private fun assertIdleInstall() {
        check(!fixtureOwnsProcess) { "Previous PlaybackService fixture did not shut down; restart the test process" }
        check(!(app as NcrustApplication).hasStartedActivity && serviceIsGone()) {
            "Run on a dedicated debug install with no active Ncrust playback or Activity"
        }
        assertNoActivityCallbacks()
    }

    @Suppress("DEPRECATION") // On Android 8+ this lists only our own services.
    private fun serviceIsGone(): Boolean = PlaybackService.instance == null &&
        app.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE).none { it.service == component }

    private fun sendServiceAction(action: String) {
        checkNotNull(app.startService(Intent().setComponent(component).putExtra("action", action)))
    }

    private fun seedWav(cache: SimpleCache, songId: Long, level: String, seconds: Int = 10) {
        val sampleRate = 48_000
        val dataSize = seconds * sampleRate * 2 // Silence, mono signed 16-bit PCM.
        val wav = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(dataSize)
        }.array()
        val key = AudioCacheManager.cacheKey(songId, level)
        val length = wav.size.toLong()
        val hole = cache.startReadWrite(key, 0L, length)
        try {
            val file = cache.startFile(key, 0L, length)
            file.writeBytes(wav)
            val metadata = ContentMetadataMutations()
            ContentMetadataMutations.setContentLength(metadata, length)
            cache.applyContentMetadataMutations(key, metadata)
            cache.commitFile(file, length)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }

    private val service get() = checkNotNull(PlaybackService.instance)

    private fun startAt(session: PlaybackSession, id: Long) = onMain {
        PlaybackStateManager.saveSession(app, session)
        PlaybackService.startSelection(target(id))
    }

    private fun target(id: Long) = PlaybackRecovery.Target(id, track(id).name, "", "", LEVEL, null)

    private fun isCurrent(controller: MediaController, id: Long) =
        service.player.currentMediaItem?.mediaId == id.toString() && controller.currentMediaItem?.mediaId == id.toString()

    private fun awaitPlaying(controller: MediaController, id: Long) = await("fixture $id is playing in Exo and Media3") {
        isCurrent(controller, id) && service.player.isPlaying && controller.isPlaying
    }

    private fun assertNoActivityCallbacks() {
        assertNull("MainActivity/ViewModel must not own playback callbacks", PlaybackService.callbackOwner)
        assertNull(PlaybackService.onPlaybackNext)
        assertNull(PlaybackService.onPlaybackPrevious)
        assertNull(PlaybackService.onPlaybackEnded)
        assertNull(PlaybackService.onSongTransitioned)
    }

    private fun assertUnconfirmedRound(controller: MediaController, expected: PlaybackSession) {
        assertTrue("Pending commands must leave A installed until the new target is confirmed", isCurrent(controller, A))
        assertEquals(A, PlaybackStateManager.getState(app)?.songId)
        assertEquals(expected, PlaybackStateManager.latestSession)
    }

    private fun recordTransitions(ids: MutableList<String>) {
        service.player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let { ids += it.mediaId }
            }
        })
    }

    private fun pressLegacyNext() = pressLegacyMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)

    private fun pressLegacyMediaKey(keyCode: Int) {
        // Read only the app's token; dispatch through the framework, not the callback or a global key.
        val field = PlaybackService::class.java.getDeclaredField("mediaSessionCompat").apply { isAccessible = true }
        val session = field.get(service) as MediaSessionCompat
        val legacy = MediaControllerCompat(app, session.sessionToken)
        val now = SystemClock.uptimeMillis()
        assertTrue(legacy.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)))
        legacy.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    /** Hold a real cache hit at its return boundary, including after the caller cancels. Main only. */
    private class CacheProbeGate {
        var entered = false
            private set
        var returned = false
            private set
        private var released = false
        private var continuation: Continuation<Unit>? = null

        suspend fun hold() {
            check(!entered) { "The same suspended cache probe was unexpectedly repeated" }
            entered = true
            // Non-cancellable on purpose, to model an IO result arriving after its request is obsolete.
            if (!released) suspendCoroutine<Unit> { continuation = it }
            returned = true
        }

        fun release() {
            released = true
            val waiting = continuation
            continuation = null
            waiting?.resume(Unit)
        }
    }

    private fun await(description: String, timeoutMs: Long = 10_000L, predicate: () -> Boolean) = runBlocking {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!withContext(Dispatchers.Main) { predicate() }) {
            if (SystemClock.elapsedRealtime() >= deadline) throw AssertionError("Timed out: $description")
            delay(20)
        }
    }

    private fun <T> onMain(action: () -> T): T = runBlocking { withContext(Dispatchers.Main) { action() } }

    private fun track(id: Long) = SongItem(id, "Fixture $id", null, null, null)

    private companion object {
        const val TAG = "PlaybackServiceDeviceTest"
        const val ART_COLOR = 0xff336699.toInt()
        var fixtureOwnsProcess = false
        const val A = 908_000_001L
        const val B = 908_000_002L
        const val C = 908_000_003L
        const val D = 908_000_004L
        const val LEVEL = "standard"
        val FIXTURE_SETTINGS = setOf("wifi_quality", "mobile_quality", "gapless_playback")
    }
}
