package com.takahashirinta.ncrust.player

import android.app.Application
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.PlaybackStateManager.PlaybackSession
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/** 检查真实 Service → ViewModel 接线，而非只验证 advanceIndex 的模式分支。 */
class PlaybackNavigationCallbackTest {
    private val rig = RecoveryTestRig()
    private val recoveryField = PlaybackService::class.java.getDeclaredField("recovery").apply { isAccessible = true }
    private val previousRecovery = recoveryField.get(null)

    @Before fun installRecovery() { recoveryField.set(null, rig.recovery) }

    private val preferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)
    ) { _, method, args ->
        when (method.name) {
            "getBoolean", "getString" -> args!![1]
            else -> error("Unexpected preferences access: ${method.name}")
        }
    } as SharedPreferences

    private val testApp = object : Application() {
        override fun getSharedPreferences(name: String, mode: Int) = preferences
        override fun getSystemService(name: String): Any? =
            if (name == android.content.Context.CONNECTIVITY_SERVICE) null
            else error("Selecting the current playable item must not resolve a fresh stream")
    }

    private fun player() = PlayerViewModel(testApp)

    @After
    fun clearServiceCallbacks() {
        PlaybackService.instance = null
        PlaybackService.callbackOwner = null
        PlaybackService.nextBackgroundSampleDelay = null
        PlaybackService.onServicePaused = null
        PlaybackService.onProgressUpdate = null
        PlaybackService.onPlaybackEnded = null
        PlaybackService.onPlaybackNext = null
        PlaybackService.onPlaybackPrevious = null
        PlaybackService.onIsPlayingChanged = null
        PlaybackService.onSongTransitioned = null
        PlaybackService.onBufferingChanged = null
        PlaybackService.onRecoveryChanged = null
        PlaybackService.onRecoveryNotice = null
        PlaybackService.clearRecoveryNotice()
        recoveryField.set(null, previousRecovery)
        rig.close()
    }

    private fun attachPlayer(state: Int, playWhenReady: Boolean): List<String> {
        val commands = mutableListOf<String>()
        var currentState = state
        var wantsPlay = playWhenReady
        val item = MediaItem.Builder().setMediaId("42").build()
        PlaybackService.instance = PlaybackService().apply {
            player = Proxy.newProxyInstance(
                ExoPlayer::class.java.classLoader,
                arrayOf(ExoPlayer::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "getCurrentMediaItem" -> item
                    "getPlaybackState" -> currentState
                    "getPlayWhenReady" -> wantsPlay
                    "getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
                    "getCurrentPosition" -> 7_000L
                    "isPlaying" -> currentState == Player.STATE_READY && wantsPlay
                    "play" -> { commands += "play"; wantsPlay = true; null }
                    "prepare" -> { commands += "prepare"; currentState = Player.STATE_BUFFERING; null }
                    "seekTo" -> { commands += "seekTo:${args!!.single()}"; null }
                    else -> error("Unexpected player call: ${method.name}")
                }
            } as ExoPlayer
        }
        return commands
    }

    @Test
    fun `selecting a live song keeps the item and its playback position`() {
        val vm = player()
        val commands = attachPlayer(Player.STATE_READY, playWhenReady = false)
        vm.playSong(42L)
        assertEquals(listOf("play"), commands)
    }

    @Test
    fun `reselecting paused song resumes without cancelling its pending quality change`() {
        val vm = player()
        val commands = attachPlayer(Player.STATE_READY, playWhenReady = false)
        rig.recovery.start(testTarget(42).copy(keepLive = true, autoPlay = false))
        vm.playSong(42L)
        assertEquals(listOf("play"), commands)
        assertEquals(42L, rig.recovery.pending?.songId)
        assertEquals(true, rig.recovery.pending?.autoPlay)
    }

    @Test
    fun `detaching view model clears observers but playback recovery still advances`() {
        val vm = player()
        rig.next = { failed, _ -> testTarget(2).takeIf { failed.songId == 1L } }
        rig.resolveResult = { target, _ ->
            if (target.songId == 1L) PlaybackRecovery.Resolution.Retry
            else PlaybackRecovery.Resolution.Play(RecoveryTestRig.remote)
        }
        rig.recovery.start(testTarget(1))
        assertNotNull(PlaybackService.onRecoveryChanged)
        PlayerViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
        assertNull(PlaybackService.onRecoveryChanged)
        assertNull(PlaybackService.onPlaybackNext)
        rig.clock.advanceTo(3_600)
        assertEquals(listOf(2L), rig.commits.map { it.target.songId })
    }

    @Test
    fun `selecting a playing or buffering song does not dispatch a player command`() {
        val vm = player()
        for (state in listOf(Player.STATE_READY, Player.STATE_BUFFERING)) {
            val commands = attachPlayer(state, playWhenReady = true)
            vm.playSong(42L)
            assertEquals(emptyList<String>(), commands)
        }
    }

    @Test
    fun `repeat after natural end seeks to zero without replacing media`() {
        val vm = player()
        val commands = attachPlayer(Player.STATE_ENDED, playWhenReady = true)
        vm.playSong(42L, restart = true)
        assertEquals(listOf("seekTo:0", "prepare", "play"), commands)
    }

    @Test
    fun `seek-only previous leaves a paused item paused`() {
        val vm = player()
        val commands = attachPlayer(Player.STATE_READY, playWhenReady = false)
        vm.currentSongId.value = 42L
        vm.seekTo(0L)
        assertEquals(listOf("seekTo:0"), commands)
    }

    @Test
    fun `system next advances single repeat immediately without ending the song`() {
        val player = player()
        var currentIndex = 0
        var ended = 0
        player.setOnSongNextCallback {
            currentIndex = PlaybackQueueLogic.advanceIndex(2, currentIndex, QueueModes.SINGLE, natural = false)
        }
        player.setOnSongEndedCallback { ended++ }

        PlaybackService.onPlaybackNext!!.invoke()

        // 没有运行 Compose、没有等重组或帧时钟，手动下一首已经生效。
        assertEquals(1, currentIndex)
        assertEquals("手动跳过不能进入自然结束及补报整首播放的分支", 0, ended)

        PlaybackService.onPlaybackNext!!.invoke()
        assertEquals("连续按键不能合并成一次 songEnded 状态变化", 0, currentIndex)
        assertEquals(0, ended)
    }

    @Test
    fun `system next computes its step from the pending selection and its shuffle round`() {
        val vm = player()
        attachPlayer(Player.STATE_READY, playWhenReady = true)
        val queue = (41L..44L).map { SongItem(it, "Song $it", null, null, null) }
        val old = PlaybackSession(queue, 1, QueueModes.SHUFFLE,
            shuffledIndices = listOf(0, 2, 3, 1), shuffledPosition = 3)
        val round = old.copy(queueIndex = 2, shuffledIndices = listOf(2, 0, 1, 3), shuffledPosition = 0)
        rig.recovery.start(testTarget(43).copy(session = round, sessionBase = old))
        var nextId: Long? = null
        vm.setOnSongNextCallback {
            val session = PlaybackService.sessionForNavigation(old)
            val plan = PlaybackQueueLogic.planWithoutUi(session, actualSongId = null, forward = true)
                as PlaybackQueueLogic.Plan.Play
            nextId = plan.queue[plan.index].id
            assertEquals(round.shuffledIndices, plan.shuffledIndices)
        }

        PlaybackService::class.java.getDeclaredMethod("navigate", Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(PlaybackService.instance, true)

        assertEquals(41L, nextId)
        val edited = old.copy(queueIndex = 1, queue = queue.filterNot { it.id == 43L }, playMode = QueueModes.LINE)
        assertSame(edited, PlaybackService.sessionForNavigation(edited))
        rig.recovery.cancel()
        assertSame(old, PlaybackService.sessionForNavigation(old))
    }

    @Test
    fun `navigation without pending selection aligns a stale queue cursor to installed media`() {
        attachPlayer(Player.STATE_READY, playWhenReady = false) // Exo still has 42, not the cancelled 43 selection.
        val queue = (41L..44L).map { SongItem(it, "Song $it", null, null, null) }
        val selection = PlaybackSession(queue, 2, QueueModes.SHUFFLE,
            shuffledIndices = listOf(2, 0, 1, 3), shuffledPosition = 0)
        val cursor = PlaybackService.sessionForNavigation(selection)
        assertEquals(1, cursor.queueIndex)
        assertEquals(2, cursor.shuffledPosition)
        val plan = PlaybackQueueLogic.planWithoutUi(cursor, actualSongId = null, forward = true)
            as PlaybackQueueLogic.Plan.Play
        assertEquals(44L, plan.queue[plan.index].id)
    }

    @Test
    fun `rejected media installation cannot publish the planned shuffle round`() {
        val service = PlaybackService()
        val queue = (41L..44L).map { SongItem(it, "Song $it", null, null, null) }
        val old = PlaybackSession(queue, 1, QueueModes.SHUFFLE,
            shuffledIndices = listOf(0, 2, 3, 1), shuffledPosition = 3)
        val round = old.copy(queueIndex = 2, shuffledIndices = listOf(2, 0, 1, 3), shuffledPosition = 0)
        val sessionField = PlaybackStateManager::class.java.getDeclaredField("latestSession").apply { isAccessible = true }
        val previous = sessionField.get(null)
        sessionField.set(null, old)
        val commands = mutableListOf<String>()
        service.player = Proxy.newProxyInstance(ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, _ ->
            commands += method.name
            error("Media installation refused")
        } as ExoPlayer
        try {
            rig.resolveResult = { _, _ -> PlaybackRecovery.Resolution.Play(RecoveryTestRig.remote) }
            rig.recovery.start(testTarget(43).copy(session = round, sessionBase = old))
            val commit = rig.commits.single()
            val install = PlaybackService::class.java.getDeclaredMethod("commitRecovery", PlaybackRecovery.Target::class.java,
                PlaybackRecovery.Stream::class.java, Boolean::class.javaPrimitiveType, Long::class.javaPrimitiveType)
                .apply { isAccessible = true }
            org.junit.Assert.assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
                install.invoke(service, commit.target, commit.stream, false, commit.id)
            }
            assertSame(old, PlaybackStateManager.latestSession)
            assertEquals(listOf("setMediaItem"), commands)
        } finally {
            sessionField.set(null, previous)
        }
    }

    @Test
    fun `natural end repeats the single song and never dispatches manual next`() {
        val player = player()
        var currentIndex = 0
        var manualNext = 0
        var ended = 0
        player.setOnSongNextCallback { manualNext++ }
        player.setOnSongEndedCallback {
            ended++
            currentIndex = PlaybackQueueLogic.advanceIndex(2, currentIndex, QueueModes.SINGLE, natural = true)
        }

        PlaybackService.onPlaybackEnded!!.invoke()

        assertEquals(0, currentIndex)
        assertEquals(0, manualNext)
        assertEquals(1, ended)
    }
}
