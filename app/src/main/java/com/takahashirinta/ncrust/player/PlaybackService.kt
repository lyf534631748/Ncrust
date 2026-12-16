package com.takahashirinta.ncrust.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession as M3MediaSession
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.takahashirinta.ncrust.MainActivity
import com.takahashirinta.ncrust.QueueModes
import com.takahashirinta.ncrust.account.EntitlementReason
import com.takahashirinta.ncrust.NcrustApplication
import com.takahashirinta.ncrust.account.PlaybackEntitlement
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.account.PlaybackNoticeTracker
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.account.SongPrivilege
import com.takahashirinta.ncrust.account.classifyPlayback
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.player.PlaybackStateManager.PlaybackSession
import com.takahashirinta.ncrust.ui.i18n.getSavedLanguageCode
import com.takahashirinta.ncrust.ui.i18n.stringsForCode
import kotlinx.coroutines.*
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * 一次「当前播放曲目」的完整快照。元数据与音频同源于 ExoPlayer 的当前 MediaItem，
 * 不再靠单独的 pending 标量槽对位——这样 UI/通知显示的标题、封面、音质档位
 * 永远与真正在响的那一首一致，不会出现「元数据跳了音源没跳」。
 *
 * [auto] = 本次是 ExoPlayer 自己的自然衔接（MEDIA_ITEM_TRANSITION_REASON_AUTO）。
 * 手动 setMediaItem / 系统媒体控件与车机经 media3 会话 seek 过来的过渡不是 AUTO，
 * 那时应用队列并没有跟着推进，UI 层只能按身份回查索引。
 */
data class NowPlaying(
    val songId: Long,
    val title: String,
    val artist: String,
    val artwork: String,
    val actualLevel: String,
    val auto: Boolean = false,
    val isTrial: Boolean = false,
    val requestId: Long = 0L,
    val localOnly: Boolean = false,
    val requestedLevel: String = actualLevel,
)

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    lateinit var player: ExoPlayer
    private var mediaSession: MediaLibrarySession? = null
    private var mediaSessionCompat: MediaSessionCompat? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressJob: Job? = null
    private val wakeMode = PlaybackWakeMode { localEnabled ->
        player.setWakeMode(if (localEnabled) C.WAKE_MODE_LOCAL else C.WAKE_MODE_NONE)
    }
    private var isServiceStarted = false
    private var currentArtworkUrl: String? = null
    private var currentArtworkBitmap: Bitmap? = null
    private var currentDominantColor: Int = 0xFF1DB954.toInt()
    // 封面加载代数: 每次 loadArtwork 自增, 完成时若代数已过期(期间又切了歌)
    // 则丢弃结果 —— 否则慢加载的上一首封面会覆盖新歌封面, 任务栏/锁屏
    // 显示上一首的图(切歌封面错位)。
    private var artworkGeneration = 0
    private var artworkJob: Job? = null
    private val artworkLoader = SessionArtworkLoader()
    private val navigationScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private var backgroundNavigationJob: Job? = null
    private data class QueuePreload(val item: MediaItem, val base: PlaybackSession, val next: PlaybackSession)
    private var queuePreload: QueuePreload? = null
    private val preloadedItem get() = queuePreload?.item
    private var committedRecoveryTarget: Pair<Long, PlaybackRecovery.Target>? = null
    private var installingRecoveryItem = false
    private var lastStartedItem: MediaItem? = null

    companion object {
        private const val TAG = "PlaybackService"
        private const val ARTWORK_SIZE = 1024
        // 输出路由摘要的缓存窗口：onAudioUnderrun 在播放线程上，不能每次都查系统设备表。
        private const val ROUTE_CACHE_MS = 5_000L
        // 车机浏览树节点 id。
        const val ROOT_ID = "ncrust_root"
        const val DAILY_ID = "ncrust_daily"
        const val FM_ID = "ncrust_fm"
        const val LIKED_ID = "ncrust_liked"

        // MediaItem extras：随 item 携带原始封面 URL 与实际音质档位。
        const val EXTRA_ARTWORK = "ncrust_artwork"
        const val EXTRA_ACTUAL_LEVEL = "ncrust_actual_level"
        private const val EXTRA_REQUESTED_LEVEL = "ncrust_requested_level"
        internal const val PROGRESS_SAMPLE_MS = 500L
        private const val EXTRA_TRIAL = "isTrial"
        internal const val EXTRA_REQUEST_ID = "playbackRequestId"
        internal var latestStartRequestId = 0L
            private set

        // 显式命令在主线程使旧的列表取数和续播失效；自动切歌不递增。
        private var queueLoadGeneration = 0L

        internal fun invalidateQueueLoads() { queueLoadGeneration++ }

        internal fun queueLoadStamp() = queueLoadGeneration to RetrofitClient.sessionEpoch()

        private fun nextStartRequestId(): Long = ++latestStartRequestId

        internal lateinit var recovery: PlaybackRecovery
            private set
        private val recoveryScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        private val notices = PlaybackNoticeTracker()
        internal var onRecoveryChanged: (() -> Unit)? = null
        internal var onRecoveryNotice: ((PlaybackNotice) -> Unit)? = null
        internal var lastRecoveryNotice: PlaybackNotice? = null
            private set

        internal fun clearRecoveryNotice() { lastRecoveryNotice = null }

        internal fun initializeRecovery(context: Context) {
            if (::recovery.isInitialized) return
            recovery = PlaybackRecovery(RecoveryHost(context.applicationContext ?: context),
                recoveryScope, SystemClock::elapsedRealtime)
        }

        internal fun startSelection(target: PlaybackRecovery.Target) {
            instance?.cancelBackgroundNavigation()
            instance?.clearUpcomingPreload()
            recovery.start(target)
        }

        internal fun nextFailedSelection(session: PlaybackStateManager.PlaybackSession?, failed: PlaybackRecovery.Target,
            tried: Set<Long>, preferred: () -> String): PlaybackRecovery.Target? {
            val base = session ?: failed.session ?: return null
            var cursor = navigationSession(base, failed) ?: return null
            if (cursor.queue.none { it.id == failed.songId } || cursor.queue.all { it.id in tried }) return null
            var from = failed.songId
            // A partial shuffle round followed by a full round must reach any remaining untried song.
            val steps = if (cursor.playMode == QueueModes.SHUFFLE) cursor.queue.size * 2 else cursor.queue.size
            repeat(steps) {
                val plan = PlaybackQueueLogic.planWithoutUi(PlaybackQueueLogic.alignSession(cursor, from), from, forward = true)
                    as? PlaybackQueueLogic.Plan.Play ?: return null
                val next = plan.queue.getOrNull(plan.index) ?: return null
                if (next.id !in tried) return targetForPlan(cursor, plan, preferred(), base)
                from = next.id
                cursor = cursor.copy(queueIndex = plan.index, shuffledIndices = plan.shuffledIndices,
                    shuffledPosition = plan.shuffledPosition)
            }
            return null
        }

        internal fun preferredQuality(context: Context): String {
            val levels = listOf("standard", "higher", "exhigh", "lossless", "hires", "jyeffect", "dolby")
            val prefs = context.getSharedPreferences("ncrust_settings", 0) ?: return "higher"
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val wifi = cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            return if (wifi) levels.getOrElse(prefs.getInt("wifi_quality", 3)) { "lossless" }
            else levels.getOrElse(prefs.getInt("mobile_quality", 1)) { "higher" }
        }

        internal fun navigationSession(latest: PlaybackStateManager.PlaybackSession?, target: PlaybackRecovery.Target?) =
            target?.session?.takeIf { latest == null || latest === target.sessionBase } ?: latest

        internal fun sessionForNavigation(latest: PlaybackSession): PlaybackSession {
            val target = recovery.navigationTarget
            return PlaybackQueueLogic.alignSession(navigationSession(latest, target) ?: latest,
                target?.songId ?: instance?.currentSongId())
        }

        private fun targetForPlan(session: PlaybackStateManager.PlaybackSession,
            plan: PlaybackQueueLogic.Plan.Play, level: String,
            base: PlaybackStateManager.PlaybackSession): PlaybackRecovery.Target? {
            val song = plan.queue.getOrNull(plan.index) ?: return null
            return PlaybackRecovery.Target(song.id, song.name, song.artists?.joinToString("/") { it.name }.orEmpty(),
                song.album?.picUrl.orEmpty(), level, song.privilege, session = session.copy(queue = plan.queue,
                    queueIndex = plan.index, shuffledIndices = plan.shuffledIndices, shuffledPosition = plan.shuffledPosition),
                sessionBase = base)
        }

        private fun publishRecoveryNotice(notice: PlaybackNotice) {
            lastRecoveryNotice = notice
            onRecoveryNotice?.invoke(notice)
        }

        internal var callbackOwner: Any? = null
        var onProgressUpdate: ((Long, Long) -> Unit)? = null
            set(value) {
                field = value
                instance?.refreshProgressSampling()
            }
        internal var nextBackgroundSampleDelay: ((Long, Long) -> Long?)? = null
        internal var onServicePaused: (() -> Unit)? = null
        var onPlaybackEnded: (() -> Unit)? = null
        var onPlaybackNext: (() -> Unit)? = null
        var onPlaybackPrevious: (() -> Unit)? = null
        var onIsPlayingChanged: ((Boolean) -> Unit)? = null
        // Fired on the main thread when ExoPlayer transitions to a different media item.
        // Carries the full metadata of the item that actually started (same source as audio).
        var onSongTransitioned: ((NowPlaying) -> Unit)? = null
        var onBufferingChanged: ((Boolean) -> Unit)? = null
        var mediaTitle: String = "Ncrust"
        var mediaArtist: String = ""
        var mediaSongId: Long? = null
        var instance: PlaybackService? = null
    }

    @android.annotation.SuppressLint("MissingOnPlayFromSearch")
    override fun onCreate() {
        super.onCreate()
        initializeRecovery(this)
        instance = this
        Log.d("PlaybackService", "onCreate")

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(AudioCacheManager.dataSourceFactory(this)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            // 保留局部 CPU WakeLock，不主动持有 Wi-Fi 高性能锁；实际流式弱网/熄屏表现需设备验证。
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // 弱网缓冲策略：默认 LoadControl 重缓冲后仅攒 5s 就续播，网络略慢于码率时
            // 会"播一点断一点"（拖带感）。这里拉高重缓冲续播阈值到 15s、并把目标缓冲
            // 扩到 30~60s，弱网下宁可多缓冲一小会儿，也不持续卡顿。
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 30_000,
                        /* maxBufferMs = */ 60_000,
                        /* bufferForPlaybackMs = */ 2_500,
                        /* bufferForPlaybackAfterRebufferMs = */ 15_000
                    )
                    .build()
            )
            // 动态调度是默认关闭的实验项：它把播放线程的 doSomeWork 从固定节拍改成「按渲染器
            // 下次可继续的时间点再唤醒」，于是 sink 补给时机取决于内核唤醒延迟 —— 熄屏 + 系统负载高
            // 时（深睡 cgroup、CPU 抢占）正是它掉链子的场景，实测表现为蓝牙 A2DP 断续。
            // 省电收益（约一个核的 10%）不值得用爆音换，保持关闭。
            .experimentalSetDynamicSchedulingEnabled(false)
            .build()

        refreshOffloadPreferences(gaplessEnabled())

        // Media3 命令只走应用队列一次；不能先转发，再让会话默认 seek 到内部预载项。
        val sessionPlayer = object : ForwardingPlayer(player) {
            private val listeners = mutableMapOf<Player.Listener, Player.Listener>()

            override fun play() = resumePlayback()
            override fun pause() = pausePlayback()
            override fun stop() = stopFromController()
            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) resumePlayback() else pausePlayback()
            }
            override fun seekToNext() = navigateNext()
            override fun seekToNextMediaItem() = navigateNext()
            override fun seekToPrevious() = navigatePrevious()
            override fun seekToPreviousMediaItem() = navigatePrevious()

            private fun withQueueCommands(commands: Player.Commands) = commands.buildUpon()
                .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()

            override fun getAvailableCommands() = withQueueCommands(super.getAvailableCommands())
            override fun isCommandAvailable(command: Int) = availableCommands.contains(command)

            // 查询和事件必须发布同一组命令；Exo 的单项时间线没有应用队列的下一项。
            // Player.Listener 是 Java 默认方法；Kotlin 的 by 不会转发这些回调。
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun addListener(listener: Player.Listener) {
                if (listener in listeners) return
                val proxy = object : Player.Listener {
                    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
                        listener.onAvailableCommandsChanged(withQueueCommands(availableCommands))

                    override fun onEvents(player: Player, events: Player.Events) = listener.onEvents(player, events)
                    override fun onTimelineChanged(timeline: Timeline, reason: Int) = listener.onTimelineChanged(timeline, reason)
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = listener.onMediaItemTransition(mediaItem, reason)
                    override fun onTracksChanged(tracks: Tracks) = listener.onTracksChanged(tracks)
                    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = listener.onMediaMetadataChanged(mediaMetadata)
                    override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) = listener.onPlaylistMetadataChanged(mediaMetadata)
                    override fun onIsLoadingChanged(isLoading: Boolean) = listener.onIsLoadingChanged(isLoading)
                    override fun onLoadingChanged(isLoading: Boolean) = listener.onLoadingChanged(isLoading)
                    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
                        listener.onTrackSelectionParametersChanged(parameters)

                    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) =
                        listener.onPlayerStateChanged(playWhenReady, playbackState)

                    override fun onPlaybackStateChanged(playbackState: Int) = listener.onPlaybackStateChanged(playbackState)
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = listener.onPlayWhenReadyChanged(playWhenReady, reason)
                    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
                        listener.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)

                    override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onIsPlayingChanged(isPlaying)
                    override fun onRepeatModeChanged(repeatMode: Int) = listener.onRepeatModeChanged(repeatMode)
                    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = listener.onShuffleModeEnabledChanged(shuffleModeEnabled)
                    override fun onPlayerError(error: PlaybackException) = listener.onPlayerError(error)
                    override fun onPlayerErrorChanged(error: PlaybackException?) = listener.onPlayerErrorChanged(error)
                    override fun onPositionDiscontinuity(reason: Int) = listener.onPositionDiscontinuity(reason)
                    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
                        listener.onPositionDiscontinuity(oldPosition, newPosition, reason)

                    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
                        listener.onPlaybackParametersChanged(playbackParameters)

                    override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = listener.onSeekBackIncrementChanged(seekBackIncrementMs)
                    override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) = listener.onSeekForwardIncrementChanged(seekForwardIncrementMs)
                    override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
                        listener.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)

                    override fun onAudioSessionIdChanged(audioSessionId: Int) = listener.onAudioSessionIdChanged(audioSessionId)
                    override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) = listener.onAudioAttributesChanged(audioAttributes)
                    override fun onVolumeChanged(volume: Float) = listener.onVolumeChanged(volume)
                    override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = listener.onSkipSilenceEnabledChanged(skipSilenceEnabled)
                    override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) = listener.onDeviceInfoChanged(deviceInfo)
                    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = listener.onDeviceVolumeChanged(volume, muted)
                    override fun onVideoSizeChanged(videoSize: VideoSize) = listener.onVideoSizeChanged(videoSize)
                    override fun onSurfaceSizeChanged(width: Int, height: Int) = listener.onSurfaceSizeChanged(width, height)
                    override fun onRenderedFirstFrame() = listener.onRenderedFirstFrame()
                    override fun onCues(cues: List<Cue>) = listener.onCues(cues)
                    override fun onCues(cueGroup: CueGroup) = listener.onCues(cueGroup)
                    override fun onMetadata(metadata: Metadata) = listener.onMetadata(metadata)
                }
                listeners[listener] = proxy
                super.addListener(proxy)
            }

            override fun removeListener(listener: Player.Listener) {
                listeners.remove(listener)?.let { super.removeListener(it) }
            }
        }
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, libraryCallback())
            .setBitmapLoader(artworkLoader)
            .build()

        mediaSessionCompat = MediaSessionCompat(this, "NcrustSession").apply {
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                        MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    Log.d(TAG, "media command play (legacy session)")
                    resumePlayback()
                }
                override fun onPause() {
                    Log.d(TAG, "media command pause (legacy session) playing=${player.isPlaying}")
                    pausePlayback()
                }
                override fun onStop() = stopFromController()
                override fun onSkipToNext() {
                    Log.d(TAG, "media command next (legacy session)")
                    navigateNext()
                }
                override fun onSkipToPrevious() {
                    Log.d(TAG, "media command previous (legacy session)")
                    navigatePrevious()
                }
                override fun onSeekTo(pos: Long) {
                    Log.d(TAG, "media command seekTo=$pos (legacy session)")
                    player.seekTo(pos)
                }
            })
            isActive = true
        }

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && !installingRecoveryItem) {
                    // #29 观测点：走到末尾时播放器里还剩几项、当前是哪一首。若这里
                    // count==1（没有下一首预载项），说明"预载没成功/数据源没给歌"，
                    // 而不是"回调没到 UI 层"——配套看 MainScreen 的 songEnded /
                    // infinity continuation 两条日志即可区分。
                    Log.d(
                        "PlaybackService",
                        "STATE_ENDED count=${player.mediaItemCount} " +
                            "index=${player.currentMediaItemIndex} songId=${currentSongIdFromPlayer()}"
                    )
                    val current = liveForRecovery()
                    recovery.onPlayerChanged(current)
                    if (current?.wantsPlay == true && recovery.pending == null && !recovery.isAdvancing) {
                        onPlaybackEndedOrFallback()
                    }
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                val stateChanged = events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)
                val playingChanged = events.contains(Player.EVENT_IS_PLAYING_CHANGED)
                val suppressionChanged = events.contains(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)
                if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) || suppressionChanged) {
                    wakeMode.update(player.playbackState, player.playbackSuppressionReason)
                }
                if (!installingRecoveryItem && (stateChanged || playingChanged || suppressionChanged ||
                        events.contains(Player.EVENT_POSITION_DISCONTINUITY))) {
                    recovery.onPlayerChanged(liveForRecovery(),
                        discontinuity = events.contains(Player.EVENT_POSITION_DISCONTINUITY))
                    publishPlaybackStarted()
                }
                if (stateChanged) onBufferingChanged?.invoke(player.playbackState == Player.STATE_BUFFERING)
                if (playingChanged) {
                    onIsPlayingChanged?.invoke(player.isPlaying)
                    PlaybackStateManager.updatePlayingState(this@PlaybackService, player.isPlaying)
                    updateNotify()
                }
                val positionJump = events.containsAny(Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)
                if (stateChanged || positionJump || events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED)) {
                    updatePlaybackState(forcePosition = positionJump)
                    // seek/暂停/时长变化立即送达，不能依赖下一次轮询。
                    refreshProgressSampling(publishNow = true)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                // 只有终止播放的错误进入重试；AudioTrack 输出失败仍按原音质重试。
                val sid = currentSongIdFromPlayer()
                val kind = PlaybackRetryPolicy.classifyExoErrorCode(error.errorCode)
                // 数据源异常的 message/cause 可能含签名 URL。
                Log.e(TAG, "Playback error songId=$sid kind=$kind code=${error.errorCodeName}")
                recovery.onPlayerError(liveForRecovery(), kind)
            }
            override fun onMediaItemTransition(
                mediaItem: androidx.media3.common.MediaItem?,
                reason: Int
            ) {
                if (mediaItem == null || player.currentMediaItem !== mediaItem) return
                val now = nowPlayingOf(mediaItem).copy(auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                val pending = recovery.pending
                // 取链中的显式点播优先于旧媒体项事件。
                if (pending != null && !recovery.canCommit(now.requestId)) return
                // 通知元数据以当前项为准；位置与时长在同批 onEvents 推给媒体会话。
                applyNowPlaying(mediaItem)
                val preload = queuePreload?.takeIf { it.item === mediaItem }
                if (preload != null) queuePreload = null
                val auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                Log.d(
                    "PlaybackService",
                    "mediaItemTransition reason=$reason auto=$auto mediaId=${mediaItem.mediaId} " +
                        "count=${player.mediaItemCount} index=${player.currentMediaItemIndex}"
                )
                // 只收缩应用自己的预载队列，不截断车机设置的多项队列。
                if (preload != null && player.currentMediaItemIndex == 1 && player.mediaItemCount == 2) {
                    player.removeMediaItem(0)
                }
                if (now.songId > 0L) {
                    val base = PlaybackStateManager.latestSession
                    val installed = committedRecoveryTarget?.takeIf { it.first == now.requestId }?.second
                    val planned = installed?.session?.takeIf { installed.sessionBase === base }
                        ?: preload?.next?.takeIf { preload.base === base }
                    val next = planned ?: base?.let { PlaybackQueueLogic.alignSession(it, now.songId) }
                    if (next != null && next !== base) PlaybackStateManager.saveSession(this@PlaybackService, next)
                    if (installed?.session != null) {
                        committedRecoveryTarget = now.requestId to installed.copy(session = null, sessionBase = null)
                    }
                    PlaybackStateManager.saveState(this@PlaybackService,
                        now.songId, now.title, now.artist, now.artwork, player.playWhenReady)
                    onSongTransitioned?.invoke(now)
                }
            }
        })
        // Analytics 的 sink 异常可能由 Media3 自行恢复，且可能来自旧项/预载项；
        // 只观测，不据此重取或降档。致命失败由 onPlayerError 处理。
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSinkError(
                eventTime: AnalyticsListener.EventTime,
                audioSinkError: Exception
            ) {
                Log.w(TAG, "AudioSink ${audioSinkError.javaClass.simpleName} route=${outputRouteSummary()}")
            }

            /**
             * #34「蓝牙耳机卡顿」的唯一可靠观测点：每次音频欠载打一行，报障时只抓这一行就够判断方向。
             *
             * - `bufferSizeMs` 小、`elapsedSinceLastFeedMs` 也小 → 喂得及时但缓冲太浅，问题在网络取流。
             * - `elapsedSinceLastFeedMs` 大（几百 ms 以上）→ 音频线程长时间没被喂，通常是主线程被占
             *   或熄屏后 CPU 被省电策略压住，与网络无关；这时改缓冲参数没有用。
             * - `route` 里有 `BLUETOOTH_A2DP` 才说明确实走在蓝牙上；`rate` / `ch` 与源格式不同
             *   意味着输出侧在做重采样（A2DP 常见），那一路的欠载与网络无关。
             * 两首之间的自然切换也会出现少量欠载，所以只在连续出现时才算问题——日志本身带时间戳，
             * 值不值得管由抓包的人合并看。
             */
            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                val format = player.audioFormat
                Log.w(
                    "PlaybackService",
                    "audio underrun songId=${currentSongIdFromPlayer()} " +
                        "buffer=${bufferSize}B/${bufferSizeMs}ms " +
                        "elapsedSinceLastFeed=${elapsedSinceLastFeedMs}ms " +
                        "playing=${player.isPlaying} mime=${format?.sampleMimeType ?: "-"} " +
                        "rate=${format?.sampleRate ?: 0} ch=${format?.channelCount ?: 0} " +
                        "route=${outputRouteSummary()}"
                )
            }
        })
        createNotificationChannel()
    }

    private fun gaplessEnabled(): Boolean = getSharedPreferences("ncrust_settings", 0)
        .getBoolean("gapless_playback", false)

    internal fun refreshOffloadPreferences(requireGapless: Boolean) {
        val current = player.trackSelectionParameters
        val offload = AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
            .setIsGaplessSupportRequired(requireGapless)
            .build()
        if (current.audioOffloadPreferences != offload) {
            player.trackSelectionParameters = current.buildUpon().setAudioOffloadPreferences(offload).build()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        Log.d("PlaybackService", "onStartCommand action=${intent?.getStringExtra("action")}")

        when (intent?.getStringExtra("action")) {
            "pause" -> pausePlayback()
            "resume" -> resumePlayback()
            "stop" -> {
                stopPlaybackService()
                return START_NOT_STICKY
            }
            "seek" -> {
                val pos = intent.getLongExtra("position", 0L)
                player.seekTo(pos)
            }
            "previous" -> navigatePrevious()
            "next" -> navigateNext()
        }

        if (intent?.hasExtra(EXTRA_REQUEST_ID) == true) {
            val requestId = intent.getLongExtra(EXTRA_REQUEST_ID, 0L)
            if (!recovery.canCommit(requestId)) {
                // 即使播放意图已过期，也须兑现 Android 的前台启动约定，不能停止更新的候选。
                if (!isServiceStarted) {
                    updateNotify()
                    if (recovery.pending == null && !recovery.isAdvancing) stopSelf(startId)
                }
                return START_NOT_STICKY
            }
            val target = checkNotNull(recovery.currentTarget)
            val stream = checkNotNull(recovery.currentStream)
            try {
                commitRecovery(target, stream, intent.getBooleanExtra("bypassCache", false), requestId)
            } catch (_: Exception) {
                recovery.onCommitFailed(requestId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onGetSession(controllerInfo: androidx.media3.session.MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    /**
     * 车机浏览树：根 → 每日推荐 / 私人 FM / 我的收藏；文件夹 → 歌曲列表。
     * 车机点播时经 [onAddMediaItems] 把 song:<id> 解析成可播放 URL。
     */
    private fun libraryCallback() = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: M3MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: M3MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            scope.launch {
                val children = runCatching { loadChildren(parentId) }.getOrDefault(emptyList())
                future.set(LibraryResult.ofItemList(ImmutableList.copyOf(children), params))
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: M3MediaSession,
            controller: M3MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = resolveControllerItems(mediaItems) { it }

        override fun onSetMediaItems(
            mediaSession: M3MediaSession,
            controller: M3MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<M3MediaSession.MediaItemsWithStartPosition> = resolveControllerItems(mediaItems) {
            cancelBackgroundNavigation()
            recovery.cancel(resetFailures = true)
            clearUpcomingPreload()
            M3MediaSession.MediaItemsWithStartPosition(it, startIndex, startPositionMs)
        }
    }

    private fun <T> resolveControllerItems(
        mediaItems: List<MediaItem>,
        accepted: (MutableList<MediaItem>) -> T,
    ): ListenableFuture<T> {
        invalidateQueueLoads()
        val stamp = queueLoadStamp()
        val future = SettableFuture.create<T>()
        val job = scope.launch(Dispatchers.Main.immediate) {
            val playable = ArrayList<MediaItem>(mediaItems.size)
            try {
                for (item in mediaItems) {
                    if (stamp != queueLoadStamp() || future.isCancelled) return@launch
                    val resolved = resolveMediaItem(item)
                    if (resolved.localConfiguration == null) {
                        future.setException(UnsupportedOperationException("Media item is not playable"))
                        return@launch
                    }
                    playable += resolved
                }
                // 不能用空列表表示迟到：Media3 会把成功返回的空列表安装为实际时间线。
                if (stamp == queueLoadStamp() && !future.isCancelled) future.set(accepted(playable))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                future.setException(UnsupportedOperationException("Media item could not be resolved"))
            }
        }
        job.invokeOnCompletion { future.cancel(false) }
        return future
    }

    private fun rootItem(): MediaItem = folderItem(ROOT_ID, "Ncrust")

    private fun folderItem(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun songItem(song: SongItem): MediaItem = MediaItem.Builder()
        .setMediaId("song:${song.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.name)
                .setArtist(song.artists?.joinToString("/") { it.name })
                .setArtworkUri(song.album?.picUrl?.takeIf { it.isNotEmpty() }?.let { Uri.parse(CoverUrls.large(it)) })
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(Bundle().apply { putString(EXTRA_ARTWORK, song.album?.picUrl.orEmpty()) })
                .build()
        )
        .build()

    private suspend fun loadChildren(parentId: String): List<MediaItem> {
        val s = stringsForCode(getSavedLanguageCode(this))
        return when (parentId) {
            ROOT_ID -> listOf(
                folderItem(DAILY_ID, s.dailySongsTitle),
                folderItem(FM_ID, s.fmRadioTitleGeneric),
                folderItem(LIKED_ID, s.tabLibrary)
            )
            DAILY_ID -> PlaylistApi.getDailyRecommendSongs().map { songItem(it) }
            FM_ID -> PlaylistApi.getPersonalFm().map { songItem(it) }
            LIKED_ID -> LibraryManager.getSavedSongs(this).map { songItem(it) }
            else -> emptyList()
        }
    }

    /** 车机点播：把 song:<id> 解析成当前音质档的可播放 URL。 */
    private suspend fun resolveMediaItem(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        val songId = item.mediaId.removePrefix("song:").toLongOrNull() ?: return item
        // 取不到可播 URL（无版权 / 需会员）时保持不可播：绝不回退 outer/url 兜底
        // （那个端点返回 302→404 的 HTML，media3 会一直缓冲）。
        val level = currentQualityLevel()
        val cached = withContext(Dispatchers.IO) { AudioCacheManager.isFullyCached(this@PlaybackService, songId, level) }
        val fetched = if (cached) null else SongUrlFetcher.fetch(songId, level)
        val url = if (cached) AudioCacheManager.cachedSyntheticUri(songId, level) else fetched?.url ?: return item
        val actual = fetched?.actualLevel ?: level
        val entitlement = fetched?.let { classifyPlayback(it.requestedLevel, SessionMonitor.state.value is SessionState.Valid,
            it.item, it.privilege) }
        val isTrial = entitlement is PlaybackEntitlement.Trial
        val md = item.mediaMetadata
        return buildMediaItem(url, songId, md.title?.toString().orEmpty(), md.artist?.toString().orEmpty(),
            md.extras?.getString(EXTRA_ARTWORK).orEmpty(), actual, cacheable = !isTrial, entitlement = entitlement,
            requestedLevel = level)
            .buildUpon().setMediaId(item.mediaId).build()
    }

    private fun currentQualityLevel(): String = preferredQuality(this)

    // ---------- 输出路由摘要（#34 诊断用） ----------

    private var routeCache: String = "-"
    private var routeCachedAt = 0L

    /**
     * 当前**可能**在用的输出设备摘要（`BLUETOOTH_A2DP` / `SPEAKER` / `USB` …），只给日志用。
     *
     * 不用 `AudioTrack.routedDevice`：那要拿到 sink 内部实例，media3 没暴露。这里列出所有已连接
     * 的输出设备并优先报外接设备 —— 足以回答「出问题时到底走的是蓝牙还是扬声器」。
     *
     * 5 秒缓存：`onAudioUnderrun` 在播放线程上回调，卡顿风暴里不能每次都做一次系统调用。
     */
    private fun outputRouteSummary(): String {
        val now = SystemClock.elapsedRealtime()
        if (now - routeCachedAt < ROUTE_CACHE_MS) return routeCache
        val summary = try {
            val manager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val devices = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            val builtIn = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            val external = devices
                .filter { it.type !in builtIn }
                .mapNotNull { deviceTypeName(it.type) }
            val names = external.ifEmpty { devices.mapNotNull { deviceTypeName(it.type) } }
            names.distinct().joinToString("|").ifEmpty { "-" }
        } catch (e: Exception) {
            "-"
        }
        routeCache = summary
        routeCachedAt = now
        return summary
    }

    private fun deviceTypeName(type: Int): String? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "EARPIECE"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BLUETOOTH_A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BLUETOOTH_SCO"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED_HEADPHONES"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED_HEADSET"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
        AudioDeviceInfo.TYPE_HEARING_AID -> "HEARING_AID"
        else -> null
    }

    private fun resumePlayback() {
        invalidateQueueLoads()
        val pending = recovery.pending
        if (pending != null) {
            if (pending.keepLive && hasReusableSelection(pending.songId)) playCurrentSelection(restart = false)
            return
        }
        if (recovery.isAdvancing) return
        val live = liveForRecovery() ?: return
        if (live.state == Player.STATE_IDLE) {
            // 系统显式重试保留当前位置，重新取链而不是 prepare 已失效的 URL。
            startSelection(live.target.copy(position = live.position, autoPlay = true))
        } else {
            playCurrentSelection(restart = false)
        }
    }

    /** READY/BUFFERING/ENDED 有可复用的项；IDLE（含失败）走显式重新取链。 */
    internal fun hasReusableSelection(songId: Long): Boolean = songId > 0L &&
        player.currentMediaItem?.let(::songIdOf) == songId && player.playbackState != Player.STATE_IDLE

    internal fun playCurrentSelection(restart: Boolean) {
        val ended = player.playbackState == Player.STATE_ENDED
        val resume = ended || !player.playWhenReady
        val qualitySwitch = recovery.pending?.takeIf { !restart && it.keepLive && it.songId == currentSongId() }
        if (qualitySwitch != null) {
            if (ended) {
                player.seekTo(0)
                player.prepare()
            }
            if (resume) player.play()
            recovery.resumeDuringQualitySwitch(qualitySwitch.songId)
            return
        }
        if (restart || resume) recovery.cancel(resetFailures = true)
        if (restart) clearUpcomingPreload()
        if (restart || ended) player.seekTo(0)
        if (ended) player.prepare()
        if (resume) player.play()
        if (restart || resume) recovery.resume(liveForRecovery())
    }

    private fun cancelBackgroundNavigation() {
        navigationScope.coroutineContext.cancelChildren()
        backgroundNavigationJob = null
    }

    internal fun pausePlayback(userIntent: Boolean = true) {
        if (userIntent) invalidateQueueLoads()
        cancelBackgroundNavigation()
        recovery.cancel()
        player.pause()
        onServicePaused?.invoke()
    }

    private fun stopFromController() {
        pausePlayback()
        player.stop()
    }

    internal fun stopPlaybackService() {
        invalidateQueueLoads()
        cancelBackgroundNavigation()
        recovery.cancel(resetFailures = true)
        onServicePaused?.invoke()
        clearArtwork()
        player.stop()
        player.clearMediaItems()
        PlaybackStateManager.clearState(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun playUrl(
        url: String,
        songId: Long,
        title: String,
        artist: String,
        artwork: String,
        actualLevel: String = "",
        cacheable: Boolean = true,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        requestId: Long = 0L,
        isTrial: Boolean = !cacheable,
        entitlement: PlaybackEntitlement? = null,
        requestedLevel: String = actualLevel,
    ) {
        val mediaItem = buildMediaItem(url, songId, title, artist, artwork, actualLevel, cacheable, requestId, isTrial,
            entitlement, requestedLevel)
        queuePreload = null
        // setMediaItem/prepare may synchronously report IDLE or the old play intent before installation finishes.
        installingRecoveryItem = true
        try {
            if (!autoPlay) player.playWhenReady = false
            if (startPositionMs > 0L) {
                player.setMediaItem(mediaItem, startPositionMs)
            } else {
                player.setMediaItem(mediaItem)
            }
            player.prepare()
            player.playWhenReady = autoPlay
        } finally {
            installingRecoveryItem = false
        }
        recovery.onPlayerChanged(liveForRecovery())
        publishPlaybackStarted()
    }

    private fun commitRecovery(target: PlaybackRecovery.Target, stream: PlaybackRecovery.Stream, retry: Boolean, id: Long) {
        // Media3 确认切入本项后才提交队列计划；取链成功不代表媒体项已安装。
        committedRecoveryTarget = id to target.copy(preload = null)
        playUrl(stream.url, target.songId, target.title, target.artist, target.artwork, actualLevel = stream.level,
            cacheable = !stream.trial && !retry, startPositionMs = target.position, autoPlay = target.autoPlay,
            requestId = id, isTrial = stream.trial, entitlement = stream.entitlement, requestedLevel = target.level)
    }

    // ---------- 系统媒体控件：下一首 / 上一首 ----------

    /**
     * 系统媒体控件（通知栏、锁屏、蓝牙 AVRCP、车机、耳机线控）送来的「下一首」。
     *
     * 有界面时交给 MainScreen 的队列推进（它才知道当前队列、播放模式、FM 续播与
     * 快照/通知等界面态）；界面已经不在了（Activity 在后台被系统回收 →
     * [com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel.onCleared] 清空全部回调）
     * 就走 [backgroundNavigate] 用落盘会话自己推进。
     *
     * 旧实现在回调为 null 时直接 `?.invoke()`，按键被静默吞掉而播放仍在前台服务里继续——
     * 这正是 issue #36「后台下一首没反应」最直接的一种解释：命令到了，能落地的人不在了。
     */
    private fun navigateNext() = navigate(forward = true)

    private fun navigatePrevious() = navigate(forward = false)

    /**
     * 一首播到自然结束。
     *
     * 有界面时交给 MainScreen（它才知道 FM 续播、界面提示与快照）；界面不在了就走同一条兜底，
     * **按自然结束的语义**（SINGLE 重复本曲，其余前进）—— 否则后台播到队尾就停住，而用户
     * 什么都没做错，只是 Activity 被系统回收过。
     */
    private fun onPlaybackEndedOrFallback() {
        val callback = onPlaybackEnded
        if (callback != null) {
            Log.d(TAG, "natural end -> ui")
            callback.invoke()
            return
        }
        Log.d(TAG, "natural end -> background (no ui callback)")
        backgroundNavigate(forward = true, natural = true)
    }

    private fun navigate(forward: Boolean) {
        val callback = if (forward) onPlaybackNext else onPlaybackPrevious
        if (callback != null) {
            // UI 必须先读取在途游标；执行新的播放指令时才替换旧请求。
            Log.d(TAG, "navigate ${if (forward) "next" else "previous"} -> ui")
            callback.invoke()
            return
        }
        invalidateQueueLoads()
        Log.d(TAG, "navigate ${if (forward) "next" else "previous"} -> background (no ui callback)")
        backgroundNavigate(forward)
    }

    /**
     * 没有界面时自己推进队列：会话（队列 + 索引 + 模式 + 乱序表）是整块落盘的，计划复用
     * [PlaybackQueueLogic.planWithoutUi]（内部就是 `stepNext` / `stepPrevious`），与界面走同一份规则。
     *
     * 已知的能力缺口，都是"没有界面就拿不到"的东西，选择降级而不是假装成功：
     *  - INFINITY 到队尾无处续播（续播要调 FM / 相似歌曲接口并由界面接管队列）→ 暂停；
     *  - 不再触发界面侧的预载、播放快照与 FM 标记变化；下次回到界面后由会话恢复对齐。
     */
    private fun backgroundNavigate(forward: Boolean, natural: Boolean = false) {
        val previous = backgroundNavigationJob?.takeIf { it.isActive }
        if (natural && previous != null) return
        backgroundNavigationJob = navigationScope.launch {
            previous?.join()
            val base = PlaybackStateManager.getSession(this@PlaybackService) ?: return@launch
            // 出队执行时读取最新游标：上一条命令可能仍在取链，也可能已确认切歌。
            if (natural && (recovery.pending != null || recovery.isAdvancing || player.playbackState != Player.STATE_ENDED)) {
                return@launch
            }
            val session = sessionForNavigation(base)
            val actualSongId = currentSongId()
            val plan = PlaybackQueueLogic.planWithoutUi(session, actualSongId = null, forward = forward, natural = natural)
            Log.d(
                TAG,
                "background navigate forward=$forward natural=$natural actual=$actualSongId " +
                    "mode=${session.playMode} plan=${planSummary(plan)}"
            )
            when (plan) {
                PlaybackQueueLogic.Plan.Ignore -> return@launch
                PlaybackQueueLogic.Plan.SeekStart -> {
                    if (actualSongId != null && session.queue.getOrNull(session.queueIndex)?.id == actualSongId) {
                        player.seekTo(0)
                    }
                    return@launch
                }
                // 队尾且无处续播（LINE / 无界面的 INFINITY）：保持末曲并暂停。
                PlaybackQueueLogic.Plan.Pause -> {
                    pausePlayback(userIntent = !natural)
                    return@launch
                }
                is PlaybackQueueLogic.Plan.Play -> playBackgroundPlan(session, plan, base, natural)
            }
        }
    }

    /**
     * 日志里只写计划的关键字段。
     *
     * `Plan.Play` 是 data class，`toString()` 会把**整个队列**（歌名 / 歌手 / 专辑 / 封面 URL）
     * 打进 logcat —— 真机上实测一行 8KB 以上，既是日志噪音，也把用户的曲库内容泄进了日志。
     */
    private fun planSummary(plan: PlaybackQueueLogic.Plan): String = when (plan) {
        is PlaybackQueueLogic.Plan.Play ->
            "Play(index=${plan.index} queue=${plan.queue.size} " +
                "shuffle=${plan.shuffledIndices.size}@${plan.shuffledPosition})"
        PlaybackQueueLogic.Plan.Ignore -> "Ignore"
        PlaybackQueueLogic.Plan.Pause -> "Pause"
        PlaybackQueueLogic.Plan.SeekStart -> "SeekStart"
    }

    private fun playBackgroundPlan(session: PlaybackSession, plan: PlaybackQueueLogic.Plan.Play,
        base: PlaybackSession, natural: Boolean) {
        val target = targetForPlan(session, plan, currentQualityLevel(), base) ?: return
        if (hasReusableSelection(target.songId)) {
            playCurrentSelection(restart = true)
            target.session?.takeIf { it != base }?.let { PlaybackStateManager.saveSession(this, it) }
            return
        }
        clearUpcomingPreload()
        recovery.start(target, user = !natural)
    }

    private fun liveForRecovery(): PlaybackRecovery.Live? {
        if (!::player.isInitialized) return null
        val item = player.currentMediaItem ?: return null
        val now = nowPlayingOf(item)
        if (now.songId <= 0L) return null
        val remembered = committedRecoveryTarget?.takeIf { now.requestId != 0L && it.first == now.requestId }?.second
        return PlaybackRecovery.Live(item,
            remembered ?: PlaybackRecovery.Target(now.songId, now.title, now.artist, now.artwork,
                now.requestedLevel.ifBlank { currentQualityLevel() }, null, player.currentPosition, player.playWhenReady),
            now.requestId, now.localOnly, player.playbackState, player.currentPosition,
            player.playWhenReady, player.isPlaying, actualLevel = now.actualLevel,
            suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)
    }

    internal class RecoveryHost(
        private val app: Context,
        private val isFullyCached: suspend (Long, String) -> Boolean = { songId, level ->
            withContext(Dispatchers.IO) { AudioCacheManager.isFullyCached(app, songId, level) }
        },
        private val fetchSongUrl: suspend (Long, String, SongPrivilege?) -> SongUrlResult = SongUrlFetcher::fetch,
    ) : PlaybackRecovery.Host {
        override fun nextId(): Long = nextStartRequestId()
        override fun live(): PlaybackRecovery.Live? = instance?.liveForRecovery()

        override suspend fun resolve(target: PlaybackRecovery.Target, retry: Boolean): PlaybackRecovery.Resolution {
            val epoch = RetrofitClient.sessionEpoch()
            val cached = !retry && isFullyCached(target.songId, target.level)
            if (epoch != RetrofitClient.sessionEpoch()) return PlaybackRecovery.Resolution.Obsolete
            if (cached) return PlaybackRecovery.Resolution.Play(PlaybackRecovery.Stream(
                AudioCacheManager.cachedSyntheticUri(target.songId, target.level), target.level, trial = false, localOnly = true))
            // A retry must request a fresh URL even if the caller still carries a preloaded result.
            val result = target.preload?.takeUnless { retry }
                ?: fetchSongUrl(target.songId, target.level, target.privilege)
            if (epoch != RetrofitClient.sessionEpoch()) return PlaybackRecovery.Resolution.Obsolete
            if (result.networkError) return PlaybackRecovery.Resolution.Retry
            val entitlement = classifyPlayback(result.requestedLevel, SessionMonitor.state.value is SessionState.Valid,
                result.item, result.privilege)
            val url = result.url
            if (entitlement is PlaybackEntitlement.Unavailable || url == null ||
                entitlement is PlaybackEntitlement.Trial &&
                !app.getSharedPreferences("ncrust_settings", 0).getBoolean("vip_trial_playback", true)) {
                val reason = entitlement.reasonForSkip()
                return if (reason == null || reason == EntitlementReason.UNKNOWN) PlaybackRecovery.Resolution.Retry
                    else PlaybackRecovery.Resolution.Reject(reason)
            }
            return PlaybackRecovery.Resolution.Play(PlaybackRecovery.Stream(url, result.actualLevel ?: target.level,
                entitlement is PlaybackEntitlement.Trial, localOnly = false, entitlement = entitlement))
        }

        private fun PlaybackEntitlement.reasonForSkip() = when (this) {
            is PlaybackEntitlement.Unavailable -> reason
            is PlaybackEntitlement.Trial -> reason
            is PlaybackEntitlement.Full -> null
        }

        override fun commit(target: PlaybackRecovery.Target, stream: PlaybackRecovery.Stream, retry: Boolean, requestId: Long) {
            val service = instance
            if (service != null) {
                service.commitRecovery(target, stream, retry, requestId)
            } else {
                app.startForegroundService(Intent(app, PlaybackService::class.java).apply {
                    putExtra("bypassCache", retry)
                    putExtra(EXTRA_REQUEST_ID, requestId)
                })
            }
        }

        override fun evict(songId: Long, actualLevel: String): Job = recoveryScope.launch(Dispatchers.IO) {
            AudioCacheManager.evictSong(app, songId, actualLevel)
        }

        override suspend fun next(failed: PlaybackRecovery.Target, tried: Set<Long>): PlaybackRecovery.Target? {
            val current = PlaybackStateManager.getSession(app)
            return nextFailedSelection(current, failed, tried) { preferredQuality(app) }
        }

        override fun onChange() { onRecoveryChanged?.invoke() }
        override fun notice(notice: PlaybackNotice) {
            if (notice is PlaybackNotice.LoadFailed || notice is PlaybackNotice.LoadFailedStopped) {
                Log.w(TAG, "load recovery: ${notice.javaClass.simpleName}")
            }
            publishRecoveryNotice(notice)
        }
        override fun unavailable(target: PlaybackRecovery.Target, reason: EntitlementReason) {
            notice(notices.skipNotice(target.songId, target.title, reason))
        }
        override fun abandon(item: Any) {
            val service = instance ?: return
            if (service.player.currentMediaItem !== item) return
            service.clearUpcomingPreload()
            // Stop the stuck source's own loading while keeping its item/position for an explicit retry.
            service.player.stop()
        }

        override fun pause() {
            instance?.clearUpcomingPreload()
            instance?.player?.pause()
        }
    }

    /**
     * 构造自包含的 MediaItem：标题/歌手/封面/音质档位都挂在 item 上，与音频同源。
     * 这样无论自动 gapless 交接还是手动切歌，UI/通知都能从当前 item 直接取到正确元数据。
     */
    private fun buildMediaItem(
        url: String,
        songId: Long,
        title: String,
        artist: String,
        artwork: String,
        actualLevel: String,
        cacheable: Boolean = true,
        requestId: Long = 0L,
        isTrial: Boolean = !cacheable,
        entitlement: PlaybackEntitlement? = null,
        requestedLevel: String = actualLevel,
    ): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_ARTWORK, artwork)
            putString(EXTRA_ACTUAL_LEVEL, actualLevel)
            putString(EXTRA_REQUESTED_LEVEL, requestedLevel)
            putBoolean(EXTRA_TRIAL, isTrial)
            putLong(EXTRA_REQUEST_ID, requestId)
        }
        return MediaItem.Builder()
            .setMediaId(songId.takeIf { it > 0 }?.toString().orEmpty())
            .setUri(url)
            .setTag(entitlement)
            .setCustomCacheKey(AudioCacheManager.cacheKey(songId, actualLevel, cacheable))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title.ifEmpty { "Ncrust" })
                    .setArtist(artist)
                    .setArtworkUri(artwork.takeIf { it.isNotEmpty() }?.let { Uri.parse(CoverUrls.large(it)) })
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    /** 当前已载入的歌曲 id；没有 MediaItem 时不使用通知栏或持久化元数据兜底。 */
    internal fun currentSongId(): Long? = player.currentMediaItem?.let(::songIdOf)?.takeIf { it > 0L }

    private fun currentSongIdFromPlayer(): Long = currentSongId() ?: -1L

    /**
     * 播放项的 songId。车机浏览树的 id 形如 "song:<id>"，播放项 id 形如 "<id>"，两种都解析。
     * 之前 onMediaItemTransition 只认裸数字 id，车机播进来的项会上报 songId=-1，
     * UI 便无法把"正在响的歌"对回应用队列。
     */
    private fun songIdOf(item: MediaItem): Long =
        item.mediaId.toLongOrNull()
            ?: item.mediaId.removePrefix("song:").toLongOrNull()
            ?: -1L

    /**
     * 当前播放曲目快照（来自 ExoPlayer 当前 item）。供 UI 层在 Activity 重建后与
     * 仍在播放的 Service 对齐歌词/封面/音质——避免用持久化的过期 song 字段。
     */
    fun currentNowPlaying(): NowPlaying? = player.currentMediaItem?.let(::nowPlayingOf)?.takeIf { it.songId > 0 }

    private fun nowPlayingOf(item: MediaItem): NowPlaying {
        val md = item.mediaMetadata
        val songId = songIdOf(item)
        val level = md.extras?.getString(EXTRA_ACTUAL_LEVEL).orEmpty()
        return NowPlaying(
            songId = songId,
            title = md.title?.toString() ?: "Ncrust",
            artist = md.artist?.toString().orEmpty(),
            artwork = md.extras?.getString(EXTRA_ARTWORK).orEmpty(),
            actualLevel = level,
            isTrial = md.extras?.getBoolean(EXTRA_TRIAL) == true,
            requestId = md.extras?.getLong(EXTRA_REQUEST_ID) ?: 0L,
            localOnly = item.localConfiguration?.uri?.host == "cache.ncrust.local",
            requestedLevel = md.extras?.getString(EXTRA_REQUESTED_LEVEL) ?: level,
        )
    }

    internal fun canStagePreload(): Boolean = player.mediaItemCount == 1 ||
        (player.mediaItemCount == 2 && player.currentMediaItemIndex == 0 &&
            preloadedItem?.let { player.getMediaItemAt(1) === it } == true)

    internal fun clearUpcomingPreload() {
        val item = preloadedItem ?: return
        queuePreload = null
        val next = player.currentMediaItemIndex + 1
        if (next < player.mediaItemCount && player.getMediaItemAt(next) === item) player.removeMediaItem(next)
    }

    internal fun enqueuePreload(source: MediaItem, url: String, songId: Long, title: String,
        artist: String, artwork: String, level: String, isTrial: Boolean, entitlement: PlaybackEntitlement?,
        base: PlaybackSession, next: PlaybackSession, requestedLevel: String): Boolean {
        if (!gaplessEnabled() || !player.isPlaying || player.currentMediaItem !== source || !canStagePreload() ||
            PlaybackStateManager.latestSession !== base) return false
        if (queuePreload?.base === base && queuePreload?.next == next) return true
        clearUpcomingPreload()
        // 不改写车机等其它控制器的多项播放列表。
        if (player.mediaItemCount != 1) return false
        val item = buildMediaItem(url, songId, title, artist, artwork, level, cacheable = !isTrial, entitlement = entitlement,
            requestedLevel = requestedLevel)
        queuePreload = QueuePreload(item, base, next)
        player.addMediaItem(item)
        return true
    }

    private fun publishPlaybackStarted() {
        if (!player.isPlaying) return
        val item = player.currentMediaItem ?: return
        if (item === lastStartedItem) return
        lastStartedItem = item
        val songId = songIdOf(item)
        if (songId <= 0L) return
        notices.notePlayableStarted()
        when (val entitlement = item.localConfiguration?.tag as? PlaybackEntitlement) {
            is PlaybackEntitlement.Trial -> {
                notices.recordTrial(songId, entitlement.seconds, entitlement.reason)
                notices.trialNoticeOnStart(songId)?.let(::publishRecoveryNotice)
            }
            is PlaybackEntitlement.Full -> {
                val level = entitlement.cappedTo
                val reason = entitlement.cappedReason
                if (entitlement.capped && level != null && reason != null) {
                    notices.cappedNotice(songId, level, reason)?.let(::publishRecoveryNotice)
                }
            }
            else -> Unit
        }
    }

    /** 以当前 MediaItem 为准刷新通知栏/锁屏的标题、歌手、封面与音质。 */
    private fun applyNowPlaying(item: MediaItem) {
        val songId = songIdOf(item)
        val md = item.mediaMetadata
        mediaTitle = md.title?.toString() ?: "Ncrust"
        mediaArtist = md.artist?.toString() ?: ""
        mediaSongId = songId.takeIf { it > 0 }
        val artwork = md.artworkUri
        if (artwork?.toString() != currentArtworkUrl) {
            val previous = currentArtworkUrl
            currentArtworkUrl = artwork?.toString()
            loadArtwork(artwork, previous)
        }
        updateNotify()
    }

    private fun clearArtwork() {
        ++artworkGeneration
        artworkJob?.cancel()
        artworkJob = null
        artworkLoader.clear()
        currentArtworkUrl = null
        currentArtworkBitmap = null
        currentDominantColor = 0xFF1DB954.toInt()
    }

    private fun loadArtwork(uri: Uri?, previous: String?) {
        // 旧位图**保留**到新封面加载完成再整体换掉(用户决策: 等它加载完再
        // 更换过去)——切歌瞬间不清图, 任务栏不会出现空图/系统保留旧图的
        // 不确定窗口; 加载完成后由 metadata 去重的位图引用比较触发重发。
        val gen = ++artworkGeneration
        artworkJob?.cancel()
        previous?.let(artworkLoader::cancel)
        if (uri == null) {
            currentArtworkBitmap = null
            currentDominantColor = 0xFF1DB954.toInt()
            return
        }
        artworkJob = scope.launch {
            val bitmap = try {
                artworkLoader.get(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Load artwork failed: ${e.javaClass.simpleName}")
                null
            }
            val color = try {
                bitmap?.let {
                    withContext(Dispatchers.Default) { Palette.from(it).generate().getDominantColor(0xFF1DB954.toInt()) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Extract artwork color failed: ${e.javaClass.simpleName}")
                null
            }
            if (gen != artworkGeneration) return@launch
            currentArtworkBitmap = bitmap
            currentDominantColor = color ?: 0xFF1DB954.toInt()
            updatePlaybackState()
            updateNotify()
        }
    }

    /** Media3 and our notification use the same Coil request, including before Coil can cache it. */
    private inner class SessionArtworkLoader : BitmapLoader {
        // All shared state is confined to Main, like the Service's player and metadata.
        private val inFlight = mutableMapOf<String, ArtworkRequest>()
        private var lastLoaded: Pair<String, Bitmap>? = null
        private val direct = Executor { it.run() }

        override fun supportsMimeType(mimeType: String) = Util.isBitmapFactorySupportedMimeType(mimeType)
        override fun loadBitmap(uri: Uri) = asFuture { get(uri) }
        override fun decodeBitmap(data: ByteArray) = asFuture { decode(data) }

        suspend fun get(uri: Uri): Bitmap {
            val key = uri.toString()
            lastLoaded?.takeIf { it.first == key }?.let { return it.second }
            val request = inFlight.getOrPut(key) {
                ArtworkRequest(scope.async(start = CoroutineStart.LAZY) {
                    decode(uri).also { bitmap ->
                        ensureActive()
                        lastLoaded = key to bitmap
                    }
                })
            }
            ++request.waiters
            try {
                return request.bitmap.await()
            } finally {
                if (--request.waiters == 0 && inFlight[key] === request) {
                    inFlight.remove(key)
                    request.bitmap.cancel()
                }
            }
        }

        fun cancel(key: String) {
            inFlight.remove(key)?.bitmap?.cancel()
        }

        fun clear() {
            val pending = inFlight.values.toList()
            inFlight.clear()
            pending.forEach { it.bitmap.cancel() }
            lastLoaded = null
        }

        private suspend fun decode(data: Any): Bitmap {
            val request = ImageRequest.Builder(this@PlaybackService)
                .data(data)
                .size(ARTWORK_SIZE, ARTWORK_SIZE)
                .scale(Scale.FIT)
                .precision(Precision.INEXACT) // Small source artwork doesn't need to be enlarged.
                .allowHardware(false)
                .build()
            val bitmap = when (val result = Coil.imageLoader(this@PlaybackService).execute(request)) {
                is SuccessResult -> (result.drawable as? BitmapDrawable)?.bitmap
                    ?: throw IOException("Artwork did not decode to a bitmap")
                is ErrorResult -> throw result.throwable
            }
            // Coil can reuse a larger in-memory decode; keep the bitmap handed to both sessions bounded.
            val largest = maxOf(bitmap.width, bitmap.height)
            if (largest <= ARTWORK_SIZE) return bitmap
            return withContext(Dispatchers.Default) {
                val scale = ARTWORK_SIZE.toDouble() / largest
                Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (bitmap.height * scale).roundToInt().coerceAtLeast(1), true)
            }
        }

        private fun asFuture(load: suspend () -> Bitmap): ListenableFuture<Bitmap> {
            val future = SettableFuture.create<Bitmap>()
            val job = scope.launch(Dispatchers.Main.immediate) {
                try {
                    future.set(load())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    future.setException(e)
                }
            }
            job.invokeOnCompletion { cause -> if (cause != null) future.cancel(false) }
            future.addListener({ if (future.isCancelled) job.cancel() }, direct)
            return future
        }
    }

    private class ArtworkRequest(val bitmap: Deferred<Bitmap>, var waiters: Int = 0)

    // 上一次 setMetadata 时的 title/artist/duration 快照，用于跳过等值重发
    private var lastMetadataTitle: String? = null
    private var lastMetadataArtist: String? = null
    private var lastMetadataDuration: Long = -1L
    private var lastMetadataArtwork: String? = null
    // 上一次 setMetadata 的 ART 位图引用。光比 URL 不够: 位图是异步换的,
    // URL 换新但位图还是旧的、或位图换新但 URL 已同步 —— 用引用比较,
    // 只要位图实例变了就重发, 保证任务栏封面最终切到新歌
    private var lastMetadataBitmap: Bitmap? = null

    // setPlaybackState 去重：state 未变且距上次刷新 < STATE_MIN_INTERVAL_MS 时跳过
    // 位置精度对锁屏/通知条完全足够，跨进程 Binder 每次 1~3 ms，低端机 4Hz IPC 就吃满
    private var lastPlaybackStateInt: Int = -1
    private var lastPlaybackStateSentAt: Long = 0L
    private val STATE_MIN_INTERVAL_MS = 900L

    private fun updatePlaybackState(forcePosition: Boolean = false) {
        val state = if (player.isPlaying) {
            PlaybackStateCompat.STATE_PLAYING
        } else {
            PlaybackStateCompat.STATE_PAUSED
        }

        val position = player.currentPosition
        val dur = if (player.duration > 0) player.duration else 0L

        val now = SystemClock.elapsedRealtime()
        val stateChanged = state != lastPlaybackStateInt
        if (forcePosition || stateChanged || now - lastPlaybackStateSentAt >= STATE_MIN_INTERVAL_MS) {
            mediaSessionCompat?.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setState(state, position, if (player.isPlaying) player.playbackParameters.speed else 0f)
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY or
                                PlaybackStateCompat.ACTION_PAUSE or
                                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                                PlaybackStateCompat.ACTION_SEEK_TO or
                                PlaybackStateCompat.ACTION_PLAY_PAUSE
                    )
                    .setBufferedPosition(dur)
                    .build()
            )
            lastPlaybackStateInt = state
            lastPlaybackStateSentAt = now
        }

        // Metadata 只在 title/artist/duration/封面变化时重发——旧实现每 250ms 都要走一遍
        // MediaMetadataCompat.Builder + 跨进程 IPC 到系统 MediaSession，纯浪费。
        // 位图用**引用**比较: 实例变了(新封面加载完成)就重发, 同图不重发。
        if (mediaTitle != lastMetadataTitle || mediaArtist != lastMetadataArtist ||
            dur != lastMetadataDuration || currentArtworkUrl != lastMetadataArtwork ||
            currentArtworkBitmap !== lastMetadataBitmap
        ) {
            val builder = android.support.v4.media.MediaMetadataCompat.Builder()
                .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_TITLE, mediaTitle)
                .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ARTIST, mediaArtist)
                .putLong(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DURATION, dur)
            // 系统任务栏/锁屏的媒体卡优先读 MediaSession 的 ART 位图——不放进来的话
            // 系统退化用低清来源, 封面在任务栏上就是模糊的
            currentArtworkBitmap?.let {
                builder.putBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ART, it)
            }
            mediaSessionCompat?.setMetadata(builder.build())
            lastMetadataTitle = mediaTitle
            lastMetadataArtist = mediaArtist
            lastMetadataDuration = dur
            lastMetadataArtwork = currentArtworkUrl
            lastMetadataBitmap = currentArtworkBitmap
        }
    }

    internal fun refreshProgressSampling(publishNow: Boolean = false) {
        progressJob?.cancel()
        progressJob = null
        val publish = onProgressUpdate ?: return
        if (!::player.isInitialized) return
        val position = player.currentPosition
        val duration = player.duration
        if (publishNow) publish(position, duration)
        if (!player.isPlaying) return
        val delayMs = nextSampleDelay(position, duration) ?: return
        progressJob = scope.launch {
            var waitMs = delayMs
            while (isActive) {
                delay(waitMs)
                if (!player.isPlaying) break
                val callback = onProgressUpdate ?: break
                val pos = player.currentPosition
                val dur = player.duration
                callback(pos, dur)
                waitMs = nextSampleDelay(pos, dur) ?: break
            }
        }
    }

    private fun nextSampleDelay(position: Long, duration: Long): Long? {
        if ((application as? NcrustApplication)?.hasStartedActivity == true) return PROGRESS_SAMPLE_MS
        val mediaDelay = nextBackgroundSampleDelay?.invoke(position, duration) ?: return null
        return (mediaDelay / player.playbackParameters.speed).toLong().coerceAtLeast(PROGRESS_SAMPLE_MS)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "ncrust_playback",
            "Ncrust 音乐播放",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "正在播放的音乐"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    // 上一次真正发出去的通知内容签名，见 NotificationSignature。
    // 置 null 表示下一次必须重建（服务重建 / 通知被系统清掉时都走这条路）。
    private var lastNotificationKey: String? = null

    private fun updateNotify() {
        val key = NotificationSignature.of(
            title = mediaTitle,
            artist = mediaArtist,
            isPlaying = player.isPlaying,
            artworkHash = System.identityHashCode(currentArtworkBitmap),
            color = currentDominantColor
        )
        // 切歌和播放状态可能在同一批事件里变化；内容没变不重建通知。
        if (isServiceStarted && key == lastNotificationKey) return
        try {
            val n = buildNotification()
            if (!isServiceStarted) {
                startForeground(1, n)
                isServiceStarted = true
            } else {
                getSystemService(NotificationManager::class.java)?.notify(1, n)
            }
            lastNotificationKey = key
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update notification", e)
        }
    }

    private fun buildNotification(): Notification {
        val isPlaying = player.isPlaying

        val builder = NotificationCompat.Builder(this, "ncrust_playback")
            .setContentTitle(mediaTitle)
            .setContentText(mediaArtist)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(
                PendingIntent.getActivity(this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            .addAction(android.R.drawable.ic_media_previous, "上一首", buildPI("previous"))
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "暂停" else "播放",
                buildPI(if (isPlaying) "pause" else "resume")
            )
            .addAction(android.R.drawable.ic_media_next, "下一首", buildPI("next"))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSessionCompat?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )            .setColor(currentDominantColor)
            .setColorized(true)

        if (currentArtworkBitmap != null) {
            builder.setLargeIcon(currentArtworkBitmap)
        }

        return builder.build()
    }

    private fun buildPI(action: String): PendingIntent {
        val i = Intent(this, PlaybackService::class.java).apply { putExtra("action", action) }
        return PendingIntent.getService(this, action.hashCode(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return super.onBind(intent)
    }

    override fun onDestroy() {
        Log.d("PlaybackService", "onDestroy")
        recovery.cancel(resetFailures = true)
        instance = null
        isServiceStarted = false
        progressJob?.cancel()
        // Do NOT null the companion callbacks here — the ViewModel registers them once and
        // they must survive a service stop/restart cycle (e.g. stopSelf then play again).
        // ViewModel.onCleared() is responsible for clearing them when the ViewModel dies.
        clearArtwork()
        scope.cancel()
        mediaSession?.release()
        mediaSessionCompat?.isActive = false
        mediaSessionCompat?.release()
        player.release()
        mediaTitle = "Ncrust"
        mediaArtist = ""
        mediaSongId = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.d("PlaybackService", "onTaskRemoved")
        // 任务移除维持原停止策略，不清掉用于恢复的会话。
        cancelBackgroundNavigation()
        recovery.cancel(resetFailures = true)
        onServicePaused?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }
}
