package com.takahashirinta.ncrust

import android.app.Application
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.takahashirinta.ncrust.account.FreeTrialInfo
import com.takahashirinta.ncrust.account.PlaybackEntitlement
import com.takahashirinta.ncrust.account.PlaybackItem
import com.takahashirinta.ncrust.lyric.CachedLyrics
import com.takahashirinta.ncrust.lyric.LyricsCache
import com.takahashirinta.ncrust.player.PlaybackRecovery
import com.takahashirinta.ncrust.player.PlaybackRetryPolicy
import com.takahashirinta.ncrust.player.PlaybackService
import com.takahashirinta.ncrust.player.SongUrlResult
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import kotlin.coroutines.resume

@RunWith(AndroidJUnit4::class)
class PlaybackCommitQualityTest {
    @Test
    fun committedStreamUsesActualQualityAndKeepsTrialSeparateFromCacheBypass() = onMain {
        val songId = 900_042L
        val preferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getBoolean", "getLong", "getString" -> args!![1]
                else -> error("Unexpected preference call: ${method.name}")
            }
        } as SharedPreferences
        val app = object : Application() {
            override fun getSharedPreferences(name: String, mode: Int) = preferences
        }
        val requests = mutableListOf<String>()
        var actual = "lossless"
        var trial: FreeTrialInfo? = null
        val host = PlaybackService.RecoveryHost(app, isFullyCached = { _, _ -> false }, fetchSongUrl = { _, level, _ ->
            requests.add(level)
            SongUrlResult(URL, actual, level, PlaybackItem(url = URL, code = 200, level = actual, freeTrialInfo = trial), null)
        })
        val scope = CoroutineScope(Dispatchers.Unconfined)
        var runBackoff: (() -> Unit)? = null
        val recovery = PlaybackRecovery(host, scope, { 0L }, wait = { millis ->
            suspendCancellableCoroutine { continuation ->
                if (millis == PlaybackRetryPolicy.DEFAULT_BASE_BACKOFF_MS) runBackoff = { continuation.resume(Unit) }
            }
        })
        val player = PlayerStub()
        val service = PlaybackService().apply { this.player = player.exoPlayer }
        check(PlaybackService.instance == null && PlaybackService.callbackOwner == null)
        val serviceFields = listOf("recovery", "latestStartRequestId").map {
            PlaybackService::class.java.getDeclaredField(it).apply { isAccessible = true }
        }
        val previousValues = serviceFields.map { it.get(null) }
        val lyricsMemory = LyricsCache::class.java.getDeclaredField("memory").apply { isAccessible = true }
        val previousLyrics = lyricsMemory.get(LyricsCache)
        val store = ViewModelStore()
        try {
            // A known cached empty lyric keeps the real VM offline without touching disk.
            lyricsMemory.set(LyricsCache, mutableMapOf(songId.toString() to CachedLyrics("", "", 0L)))
            serviceFields.first().set(null, recovery)
            PlaybackService.instance = service
            val vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[PlayerViewModel::class.java]
            val target = PlaybackRecovery.Target(songId, "Test track", "", "", "hires", null, position = 12_345L)

            recovery.start(target) // production resolver → coordinator → Service → Exo item
            assertEquals("song_${songId}_lossless", player.item?.localConfiguration?.customCacheKey)
            assertEquals(12_345L, player.position)
            assertEquals("hires", host.live()?.target?.level)
            publishToViewModel(service)
            assertEquals(3, vm.currentQualityIndex.value) // lossless, not hires
            assertFalse(vm.currentIsTrial.value)

            actual = "exhigh"
            recovery.onPlayerError(host.live(), PlaybackRetryPolicy.FailureKind.NETWORK_OR_IO)
            requireNotNull(runBackoff).invoke()
            assertEquals(listOf("hires", "hires"), requests)
            assertEquals("nocache:$songId", player.item?.localConfiguration?.customCacheKey)
            assertEquals(12_345L, player.position)
            publishToViewModel(service)
            assertEquals(2, vm.currentQualityIndex.value)
            assertFalse(vm.currentIsTrial.value)

            actual = "higher"
            trial = FreeTrialInfo(start = 0, end = 45)
            recovery.start(target)
            assertEquals("nocache:$songId", player.item?.localConfiguration?.customCacheKey)
            assertEquals(45, (player.item?.localConfiguration?.tag as? PlaybackEntitlement.Trial)?.seconds)
            publishToViewModel(service)
            assertEquals(1, vm.currentQualityIndex.value)
            assertTrue(vm.currentIsTrial.value)
        } finally {
            store.clear()
            scope.cancel()
            PlaybackService.instance = null
            serviceFields.zip(previousValues).forEach { (field, value) -> field.set(null, value) }
            lyricsMemory.set(LyricsCache, previousLyrics)
        }
    }

    private fun publishToViewModel(service: PlaybackService) {
        // Supply the registered VM callback with the same Service snapshot as a Media3 transition.
        PlaybackService.onSongTransitioned!!.invoke(requireNotNull(service.currentNowPlaying()))
    }

    private fun onMain(block: () -> Unit) {
        var result: Result<Unit>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(block) }
        requireNotNull(result).getOrThrow()
    }

    private class PlayerStub {
        var item: MediaItem? = null
            private set
        var position = 0L
            private set
        private var playWhenReady = false
        private var state = Player.STATE_IDLE
        val exoPlayer = Proxy.newProxyInstance(ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItem" -> item
                "getCurrentPosition" -> position
                "getDuration" -> 180_000L
                "getPlaybackState" -> state
                "getPlayWhenReady" -> playWhenReady
                "isPlaying" -> false
                "getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
                "setMediaItem" -> {
                    item = args!![0] as MediaItem
                    position = args.getOrNull(1) as? Long ?: 0L
                    null
                }
                "prepare" -> { state = Player.STATE_BUFFERING; null }
                "stop" -> { state = Player.STATE_IDLE; null }
                "setPlayWhenReady" -> { playWhenReady = args!![0] as Boolean; null }
                else -> error("Unexpected player call: ${method.name}")
            }
        } as ExoPlayer
    }

    private companion object {
        const val URL = "https://cdn.invalid/test-audio"
    }
}
