package com.takahashirinta.ncrust.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.takahashirinta.ncrust.NcrustApplication
import com.takahashirinta.ncrust.account.PlaybackEntitlement
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.account.SongPrivilege
import com.takahashirinta.ncrust.account.classifyPlayback
import com.takahashirinta.ncrust.lyric.LrcLine
import com.takahashirinta.ncrust.lyric.LrcParser
import com.takahashirinta.ncrust.lyric.LyricsCache
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.player.AudioCacheManager
import com.takahashirinta.ncrust.player.NowPlaying
import com.takahashirinta.ncrust.player.PlaybackRecovery
import com.takahashirinta.ncrust.player.PlaybackService
import com.takahashirinta.ncrust.player.PlaybackStateManager
import com.takahashirinta.ncrust.player.PlaybackStateManager.PlaybackSession
import com.takahashirinta.ncrust.player.PlayReporter
import com.takahashirinta.ncrust.player.SongUrlFetcher
import com.takahashirinta.ncrust.player.SongUrlResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    val isPlaying = MutableStateFlow(false)
    val currentPosition = MutableStateFlow(0L)
    val duration = MutableStateFlow(0L)
    val progress = MutableStateFlow(0f)
    val lyrics = MutableStateFlow<List<LrcLine>>(emptyList())
    // 当前 lyrics 内容所属的歌曲 id：-1 = 尚无(切歌后旧歌词只是渐隐过渡, 不算就绪)。
    // 让 UI 的 "lyricsReady" 判断基于"歌词属于当前歌", 而非"有没有歌词数组"——
    // 否则切歌后旧歌词残留会被误判为就绪, 把无歌词的新歌切回歌词视图显示旧歌词。
    val lyricsSongId = MutableStateFlow(-1L)
    // 外文歌词的译文(tlyric),Spotify 式渲染在原句下方。
    val translatedLyrics = MutableStateFlow<List<LrcLine>>(emptyList())
    // 歌词是否仍在加载中(网络往返未返回)。UI 用它区分「真的没歌词」与「还没加载出来」:
    // 加载中或成功为空 → 全屏默认大封面、歌词按钮置灰;加载出非空 → 自动切回歌词视图。
    val lyricsLoading = MutableStateFlow(false)
    // 服务端明确答复"这首歌没有歌词"(code==200 且 lrc 为空)的歌曲 id。
    // 与「请求失败 / 尚未加载」严格区分：失败时保持 -1，歌词按钮仍可点（触发重试），
    // 避免一次网络抖动就把按钮永久置灰、必须切歌才能恢复。
    val lyricsNoContentSongId = MutableStateFlow(-1L)
    // 设置页开关:是否显示歌词翻译。默认开——外文歌直接看到双语,中文歌 tlyric 为空不受影响。
    val showLyricsTranslation = MutableStateFlow(true)

    val isBuffering = MutableStateFlow(false)
    // 不同请求用不同信号；队列修改后即使立即重发，也不能被 StateFlow 合并成旧信号。
    internal val preloadRequest = MutableStateFlow<Any?>(null)

    val currentSongId = MutableStateFlow<Long?>(null)
    val currentSongName = MutableStateFlow<String?>(null)
    val currentSongArtist = MutableStateFlow<String?>(null)
    val currentSongArtwork = MutableStateFlow<String?>(null)

    private var onSongTransitionedCallback: ((NowPlaying) -> Unit)? = null
    private var preloadJob: Job? = null
    private val pendingStart get() = PlaybackService.recovery.pending

    // 防止同一首歌重复上报播放行为。
    private var lastReportedSongId = -1L
    private var lastStartReportedSongId = -1L

    private val callbackOwner = Any()

    val currentQualityIndex = MutableStateFlow(3)
    private val qualityApiLevels = listOf("standard", "higher", "exhigh", "lossless", "hires", "jyeffect", "dolby")

    // ---------- 账号权益（试听 / 音质封顶 / 不可播） ----------
    // 当前歌是"45 秒试听片段"：迷你条与全屏播放器的音质徽标改显示「试听」，
    // 且**不上报完整播放**（否则试听也算收听，污染推荐）。
    val currentIsTrial = MutableStateFlow(false)
    private val _notice = MutableStateFlow<PlaybackNotice?>(null)
    /** 一次性提示（Toast），由界面渲染成对应语言并调用 [clearNotice]。 */
    val notice: StateFlow<PlaybackNotice?> = _notice.asStateFlow()
    // 提示的去重/合并规则（每首试听一次、每进程封顶一次、连续跳过合并）。
    private var lastPlayedLevel = ""
    private var lastSongPrivilege: SongPrivilege? = null

    private var gaplessEnabled = false
    // 进入当前歌最后 60 秒即触发下一首预载: 取链(网络往返)+ ExoPlayer 准备/buffer
    // 需要充足时间, 20s 碰到慢网络/冷缓存会来不及, 无缝退化成硬切。
    private val PRELOAD_THRESHOLD_MS = 60_000L

    private data class PreloadCacheEntry(
        val result: SongUrlResult,
        // 取链时用的请求档位:播放失败降档重试时,只有档位一致才允许命中缓存,
        // 避免把上一档(可能播不出声)的 URL 原样放回播放器。
        val requestedLevel: String,
        val sessionEpoch: Int,
        val timestamp: Long = SystemClock.elapsedRealtime(),
    )
    private var preloadCache: Pair<Long, PreloadCacheEntry>? = null
    private val CACHE_TTL_MS = 5 * 60 * 1_000L
    private var preloadTarget: Pair<Long, String>? = null
    private val activityVisibility = (application as? NcrustApplication)?.hasVisibleActivity
    private var lyricsJob: Job? = null
    private var lyricsRequestedSongId = -1L

    init {
        PlaybackService.initializeRecovery(application)
        refreshGaplessSetting()
        // 从设置读歌词翻译开关(默认开);设置页切换时经 setLyricsTranslation 实时生效。
        showLyricsTranslation.value = getApplication<Application>()
            .getSharedPreferences("ncrust_settings", 0)
            .getBoolean("lyrics_translation", true)

        PlaybackService.callbackOwner = callbackOwner
        PlaybackService.nextBackgroundSampleDelay = ::nextBackgroundSampleDelay
        PlaybackService.onServicePaused = ::cancelPreload
        PlaybackService.onRecoveryChanged = ::syncBuffering
        PlaybackService.onRecoveryNotice = { _notice.value = it }
        _notice.value = PlaybackService.lastRecoveryNotice
        PlaybackService.onProgressUpdate = { pos, dur ->
            val sid = PlaybackService.instance?.currentSongId()
            if (sid != null && sid == currentSongId.value) {
                updateProgress(pos, dur)
                if (shouldReportCompletion(sid) && PlayReporter.reachedCompletion(pos, dur)) {
                    lastReportedSongId = sid
                    PlayReporter.reportPlay(sid, pos, isWifi = isOnWifi())
                }
                if (canSignalPreload() && pos > 1_000L && dur - pos in 1L..PRELOAD_THRESHOLD_MS) {
                    preloadRequest.value = Any()
                }
            }
        }
        PlaybackService.onPlaybackEnded = null
        PlaybackService.onPlaybackNext = null
        PlaybackService.onPlaybackPrevious = null
        PlaybackService.onIsPlayingChanged = { playing ->
            isPlaying.value = playing
            if (playing) currentSongId.value?.let(::reportStartplay)
        }
        PlaybackService.onBufferingChanged = { syncBuffering() }

        // Service 已确认媒体项并发布完整队列游标，界面不再异步推断轮次。
        PlaybackService.onSongTransitioned = { now ->
            cancelPreload()
            publishNowPlaying(now)
            if (PlaybackService.instance?.player?.isPlaying == true) reportStartplay(now.songId)
            onSongTransitionedCallback?.invoke(now)
        }

        // 恢复当前曲目：优先以「仍在播放的 Service 的真实当前 item」为准——Activity 冷重建
        // 而 Service 已无缝切到下一首时，持久化的 song 字段是过期的，若用它会导致歌词/封面
        // 与正在响的歌错位。Service 不在（进程被杀）才回退到持久化的会话单曲字段。
        val svc = PlaybackService.instance
        val live = svc?.currentNowPlaying()
        val savedState = if (live == null) PlaybackStateManager.getState(getApplication()) else null
        if (live != null) {
            publishNowPlaying(live)
            isPlaying.value = svc.player.isPlaying
        } else if (savedState != null) {
            resetLyricsForNewSong()
            currentSongId.value = savedState.songId
            currentSongName.value = savedState.songName
            currentSongArtist.value = savedState.songArtist
            currentSongArtwork.value = savedState.songArtwork
            if (savedState.songId > 0) fetchLyricsForSong(savedState.songId)
        }

        // 歌词只供界面使用。后台仍同步当前曲，但不读取、解析或重新获取歌词。
        activityVisibility?.let { visibility ->
            viewModelScope.launch {
                visibility.collect { visible ->
                    if (visible) {
                        currentSongId.value?.let(::fetchLyricsForSong)
                    } else if (lyricsJob?.isActive == true) {
                        lyricsJob?.cancel()
                        lyricsRequestedSongId = -1L
                    }
                }
            }
        }
        syncBuffering()
        svc?.refreshProgressSampling(publishNow = true)
    }

    private fun syncBuffering() {
        val player = PlaybackService.instance?.player
        isBuffering.value = pendingStart?.autoPlay == true || PlaybackService.recovery.isAdvancing ||
            (player?.playWhenReady == true && player.playbackState == Player.STATE_BUFFERING)
    }

    private fun reportNaturalEnd() {
        val service = PlaybackService.instance
        val sid = currentSongId.value ?: -1L
        if (shouldReportCompletion(sid) && service?.currentSongId() == sid) {
            lastReportedSongId = sid
            PlayReporter.reportPlay(sid, service.player.duration.coerceAtLeast(0L), isWifi = isOnWifi())
        }
    }

    private fun updateProgress(position: Long, rawDuration: Long) {
        val dur = rawDuration.coerceAtLeast(0L)
        currentPosition.value = position.coerceAtLeast(0L)
        duration.value = dur
        progress.value = if (dur > 0) (position.toFloat() / dur).coerceIn(0f, 1f) else 0f
    }

    private fun shouldReportCompletion(songId: Long): Boolean =
        songId > 0L && songId != lastReportedSongId && !currentIsTrial.value &&
            RetrofitClient.getCookie()?.contains("MUSIC_U") == true

    private fun canSignalPreload(): Boolean = gaplessEnabled && pendingStart == null && preloadRequest.value == null &&
        PlaybackService.instance?.player?.isPlaying == true

    // 后台不为 UI 唤醒：仅在尚未完成的上报/预载业务阈值到达时重新采样。
    private fun nextBackgroundSampleDelay(position: Long, duration: Long): Long? {
        val songId = currentSongId.value ?: return null
        if (duration <= 0L || PlaybackService.instance?.currentSongId() != songId) return null
        val completion = if (shouldReportCompletion(songId)) (duration * 4 + 4) / 5 - position else null
        val preload = if (canSignalPreload() && duration > 1_001L && position < duration)
            maxOf(1_001L, duration - PRELOAD_THRESHOLD_MS) - position else null
        return listOfNotNull(completion, preload).minOrNull()?.coerceAtLeast(1L)
    }

    private fun publishNowPlaying(now: NowPlaying) {
        if (currentSongId.value != now.songId) resetLyricsForNewSong()
        currentSongId.value = now.songId
        currentSongName.value = now.title
        currentSongArtist.value = now.artist
        currentSongArtwork.value = now.artwork.ifEmpty { null }
        currentIsTrial.value = now.isTrial
        lastPlayedLevel = now.actualLevel
        lastSongPrivilege = PlaybackService.recovery.currentTarget?.takeIf { it.songId == now.songId }?.privilege
        val index = qualityApiLevels.indexOf(now.actualLevel)
        if (index >= 0) currentQualityIndex.value = index
        fetchLyricsForSong(now.songId)
    }

    fun setOnSongEndedCallback(callback: () -> Unit) {
        if (PlaybackService.callbackOwner === callbackOwner) PlaybackService.onPlaybackEnded = {
            reportNaturalEnd()
            // A 播完时用户已选 B：自然结束不能抢走在途的 B。
            if (pendingStart == null) callback()
        }
    }
    fun setOnSongNextCallback(callback: () -> Unit) {
        if (PlaybackService.callbackOwner === callbackOwner) PlaybackService.onPlaybackNext = callback
    }
    fun setOnSongPreviousCallback(callback: () -> Unit) {
        if (PlaybackService.callbackOwner === callbackOwner) PlaybackService.onPlaybackPrevious = callback
    }
    internal fun setOnSongTransitionedCallback(callback: (NowPlaying) -> Unit) { onSongTransitionedCallback = callback }

    internal fun detachQueueCallbacks() {
        onSongTransitionedCallback = null
        if (PlaybackService.callbackOwner !== callbackOwner) return
        PlaybackService.onPlaybackEnded = null
        PlaybackService.onPlaybackNext = null
        PlaybackService.onPlaybackPrevious = null
    }

    /**
     * 切歌时立即清空旧歌词并置加载态。
     *
     * 上一版为了 Crossfade 渐隐而保留旧歌词, 切歌后最多 3 秒还挂着上一首的歌词,
     * 用户观感是"还停在旧歌"或"无歌词状态前闪一下旧歌词"——prog 长专整张连播时
     * 非常明显。这里直接清空: 旧歌词不再显示, 新歌词由 fetchLyrics 就绪后
     * PlayerCard 自动切回歌词视图; 确无歌词则由大封面盖住。
     */
    private fun resetLyricsForNewSong() {
        lyricsJob?.cancel()
        lyricsRequestedSongId = -1L
        lyrics.value = emptyList()
        translatedLyrics.value = emptyList()
        lyricsLoading.value = true
        // 旧歌词是渐隐过渡素材, 不属于新歌; 在"当前歌歌词就绪"判定里立即失效
        lyricsSongId.value = -1L
        lyricsNoContentSongId.value = -1L
    }

    /** 队列顺序/模式改变时作废旧的下一首；仍在窗口内会重新发出一次预载信号。 */
    fun resetPreloadFlag() {
        cancelPreload()
        PlaybackService.instance?.let {
            it.clearUpcomingPreload()
            it.refreshProgressSampling()
        }
    }

    fun refreshGaplessSetting() {
        val prefs = getApplication<Application>().getSharedPreferences("ncrust_settings", 0)
        // 默认关闭（1.4.0 起）：预载续播仍会偶发元数据/音源错位，在真机上不能算可靠，
        // 所以改为用户显式开启的实验特性。默认值改动只影响**从未设过这个键**的设备；
        // 老用户之前点开的开关值仍被尊重，不静默改变他们的现状。
        val enabled = prefs.getBoolean("gapless_playback", false)
        if (enabled == gaplessEnabled) return
        gaplessEnabled = enabled
        val service = PlaybackService.instance
        if (!enabled) {
            cancelPreload()
            preloadCache = null
            service?.clearUpcomingPreload()
        }
        service?.refreshOffloadPreferences(enabled)
        service?.refreshProgressSampling(publishNow = true)
    }

    /** 设置页开关:歌词翻译开/关。写 SharedPreferences + 更新 StateFlow,播放器立即可见。 */
    fun setLyricsTranslation(enabled: Boolean) {
        showLyricsTranslation.value = enabled
        getApplication<Application>().getSharedPreferences("ncrust_settings", 0).edit {
            putBoolean("lyrics_translation", enabled)
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    /**
     * 开始播一首就发 startplay（听歌打卡的第一步，让这首歌进「最近播放」）。
     *
     * 只有真正开播或正在播放时的无缝衔接上报；预载和暂停档位切换不算开播。
     *
     * 与其他上报同一条抑制规则：试听片段不发 —— 45 秒片段不该进「最近播放」，
     * 用的就是 [currentIsTrial] 这个判定，不另立一套。
     */
    private fun reportStartplay(songId: Long) {
        if (songId <= 0 || songId == lastStartReportedSongId || currentIsTrial.value) return
        lastStartReportedSongId = songId
        // startplay 的字段里没有 wifi（参考实现如此），所以这里不传网络状态。
        PlayReporter.reportStart(songId)
    }

    /**
     * 设置项「非会员遇到 VIP 歌曲」：true = 播放试听片段（默认），false = 直接跳过。
     * 每次播放都现读：设置页改完立刻生效，不需要额外的状态同步。
     */
    private fun trialPlaybackEnabled(): Boolean =
        getApplication<Application>().getSharedPreferences("ncrust_settings", 0)
            .getBoolean("vip_trial_playback", true)

    /** 判定输入里的 `sessionValid`：`Unknown`（尚未判定/网络失败）不算 Valid。 */
    private fun sessionValid(): Boolean = SessionMonitor.state.value is SessionState.Valid

    private fun entitlementFor(result: SongUrlResult): PlaybackEntitlement = classifyPlayback(
        requestedLevel = result.requestedLevel,
        sessionValid = sessionValid(),
        item = result.item,
        privilege = result.privilege
    )

    /** 界面提示已展示：清掉当前提示，等待下一条。 */
    fun clearNotice() {
        PlaybackService.clearRecoveryNotice()
        _notice.value = null
    }

    fun playSong(
        songId: Long,
        title: String = "",
        artist: String = "",
        artworkUrl: String = "",
        quality: String = "",
        privilege: SongPrivilege? = null,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        restart: Boolean = false,
    ) {
        // 默认点播只表达「播放这首」，不表达换档、重试或重新从头开始。
        if (PlaybackService.callbackOwner !== callbackOwner) return
        if (autoPlay && startPositionMs == 0L && quality.isBlank()) {
            val service = PlaybackService.instance
            if (!restart && pendingStart?.songId == songId) {
                // 同曲换档仍可续播旧项；换档提交时继承它最新的播放意图，不再取第二次链。
                if (service?.hasReusableSelection(songId) == true) service.playCurrentSelection(restart = false)
                return
            }
            if (service?.hasReusableSelection(songId) == true) {
                if (pendingStart != null || PlaybackService.recovery.isAdvancing) cancelPendingPlayback()
                service.playCurrentSelection(restart)
                return
            }
        }
        playSongInternal(
            songId = songId,
            title = title,
            artist = artist,
            artworkUrl = artworkUrl,
            quality = quality,
            privilege = privilege,
            startPositionMs = startPositionMs,
            autoPlay = autoPlay,
        )
    }

    /**
     * 在全屏播放器内即时切换当前曲目音质：同步持久化当前网络类型对应的音质偏好，
     * 并保留当前播放进度与播放/暂停状态重新拉流或命中本地缓存，不关闭播放器也不回零。
     */
    fun switchCurrentSongQuality(qualityIndex: Int) {
        val safeIdx = qualityIndex.coerceIn(0, qualityApiLevels.lastIndex)
        val level = qualityApiLevels[safeIdx]
        val app = getApplication<Application>()
        val prefs = app.getSharedPreferences("ncrust_settings", 0)
        val prefKey = if (isOnWifi()) "wifi_quality" else "mobile_quality"
        prefs.edit { putInt(prefKey, safeIdx) }
        val songId = (pendingStart?.songId ?: currentSongId.value)?.takeIf { it > 0L } ?: run {
            currentQualityIndex.value = safeIdx
            return
        }
        if (pendingStart?.level == level) return
        val service = PlaybackService.instance
        val live = service?.takeIf { it.currentSongId() == songId }
        if (live?.hasReusableSelection(songId) == true && lastPlayedLevel == level) {
            if (pendingStart?.songId == songId) cancelPendingPlayback()
            return
        }
        val pending = pendingStart
        // 冷启动恢复只有元数据：换档只改偏好，不误开播放器。
        if (live == null && pending == null) {
            currentQualityIndex.value = safeIdx
            return
        }
        val resumePos = live?.player?.currentPosition ?: pending?.position ?: 0L
        val wasPlaying = live?.player?.playWhenReady ?: pending?.autoPlay ?: false
        playSongInternal(
            songId = songId,
            title = pending?.title ?: currentSongName.value.orEmpty(),
            artist = pending?.artist ?: currentSongArtist.value.orEmpty(),
            artworkUrl = pending?.artwork ?: currentSongArtwork.value.orEmpty(),
            quality = level,
            privilege = pending?.privilege ?: lastSongPrivilege.takeIf { currentSongId.value == songId },
            startPositionMs = resumePos,
            autoPlay = wasPlaying,
            keepLive = live?.hasReusableSelection(songId) == true,
        )
    }

    private fun playSongInternal(
        songId: Long,
        title: String,
        artist: String,
        artworkUrl: String,
        quality: String,
        privilege: SongPrivilege?,
        startPositionMs: Long,
        autoPlay: Boolean,
        keepLive: Boolean = false,
    ) {
        if (PlaybackService.callbackOwner !== callbackOwner) return
        cancelPreload()
        val level = quality.ifBlank { preferredQuality() }
        if (currentSongId.value == null) {
            resetLyricsForNewSong()
            currentSongId.value = songId
            currentSongName.value = title
            currentSongArtist.value = artist
            currentSongArtwork.value = artworkUrl
            lastSongPrivilege = privilege
        }
        PlaybackService.startSelection(PlaybackRecovery.Target(songId, title, artist, artworkUrl, level,
            privilege, startPositionMs, autoPlay, keepLive, cachedPreload(songId, level)?.result))
    }

    private fun preferredQuality(): String = PlaybackService.preferredQuality(getApplication<Application>())

    private fun cancelPendingPlayback() {
        PlaybackService.recovery.cancel()
        cancelPreload()
        syncBuffering()
    }

    private fun cachedPreload(songId: Long, level: String): PreloadCacheEntry? = preloadCache
        ?.takeIf { it.first == songId }?.second?.takeIf {
            it.requestedLevel == level && it.sessionEpoch == RetrofitClient.sessionEpoch() &&
                SystemClock.elapsedRealtime() - it.timestamp <= CACHE_TTL_MS
        }

    private fun cancelPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadTarget = null
        preloadRequest.value = null
    }

    internal fun stageNextSong(base: PlaybackSession, next: PlaybackSession) {
        val song = next.queue.getOrNull(next.queueIndex) ?: return
        val songId = song.id
        if (!gaplessEnabled || pendingStart != null || songId <= 0L) return
        val service = PlaybackService.instance ?: return
        val player = service.player
        val source = player.currentMediaItem ?: return
        if (!player.isPlaying || player.currentPosition <= 1_000L ||
            player.duration - player.currentPosition !in 1L..PRELOAD_THRESHOLD_MS) return
        if (base.queue.getOrNull(base.queueIndex)?.id != service.currentSongId()) return
        val level = preferredQuality()
        val target = songId to level
        if (preloadTarget == target || !service.canStagePreload()) return
        preloadJob?.cancel()
        preloadTarget = target
        if (preloadRequest.value == null) preloadRequest.value = Any()
        val epoch = RetrofitClient.sessionEpoch()
        preloadJob = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val local = withContext(Dispatchers.IO) { AudioCacheManager.isFullyCached(app, songId, level) }
                val result = if (local) null else cachedPreload(songId, level)?.result
                    ?: SongUrlFetcher.fetch(songId, level, song.privilege)
                if (!gaplessEnabled || preloadTarget != target || pendingStart != null ||
                    PlaybackService.callbackOwner !== callbackOwner || PlaybackService.instance !== service ||
                    PlaybackStateManager.latestSession !== base || player.currentMediaItem !== source ||
                    !player.isPlaying || RetrofitClient.sessionEpoch() != epoch) return@launch
                val entitlement = result?.let(::entitlementFor)
                if (entitlement is PlaybackEntitlement.Unavailable ||
                    (entitlement is PlaybackEntitlement.Trial && !trialPlaybackEnabled())) return@launch
                val url = if (local) AudioCacheManager.cachedSyntheticUri(songId, level) else result?.url ?: return@launch
                val actualLevel = result?.actualLevel ?: level
                if (result != null) preloadCache = songId to PreloadCacheEntry(result, level, epoch)
                // 权益与整轮播放计划随预载项提交，界面脱离后也成立。
                service.enqueuePreload(source, url, songId, song.name, song.artists?.joinToString("/") { it.name }.orEmpty(),
                    song.album?.picUrl.orEmpty(), actualLevel, entitlement is PlaybackEntitlement.Trial, entitlement, base, next,
                    requestedLevel = level)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PlayerViewModel", "Preload failed songId=$songId: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun fetchLyricsForSong(songId: Long) {
        if (activityVisibility?.value == false || songId <= 0L || currentSongId.value != songId ||
            lyricsRequestedSongId == songId) return
        lyricsJob?.cancel()
        lyricsRequestedSongId = songId
        lyricsLoading.value = true
        lyricsJob = viewModelScope.launch { fetchLyrics(songId) }
    }

    private suspend fun fetchLyrics(songId: Long) {
        try {
            // 先查本地缓存：命中则直接呈现，不再打网络（歌词几乎不变）。
            // 这是进程被杀重进时歌词能秒回、且不受冷启动风控/限流影响的关键。
            val cached = LyricsCache.get(getApplication(), songId)
            if (cached != null) {
                if (currentSongId.value == songId) {
                    // 解析是 CPU 活(逐行正则), 放 Default 上跑, 别让主线程在切歌瞬间
                    // 一边处理重组一边解 LRC。
                    if (cached.lrc.isNotEmpty()) {
                        lyrics.value = withContext(Dispatchers.Default) { LrcParser.parse(cached.lrc) }
                        lyricsSongId.value = songId
                    } else {
                        // 缓存里就是"确无歌词"，保持按钮置灰语义
                        lyricsNoContentSongId.value = songId
                    }
                    translatedLyrics.value =
                        if (cached.tlyric.isNotEmpty()) {
                            withContext(Dispatchers.Default) { LrcParser.parse(cached.tlyric) }
                        } else {
                            emptyList()
                        }
                }
                Log.d("PlayerViewModel", "fetchLyrics cache hit id=$songId lrc=${cached.lrc.length}")
                return
            }
            // 失败重试(最多 4 次, 递增退避): 冷启动时 AppWarmup 与恢复请求同时在
            // 打网络, 歌词请求的瞬时超时/限流不该让歌词永久消失。关键是**响应层面的
            // 失败也要重试** —— 服务端风控(-460/-462)或需登录(301)返回的 code!=200
            // 响应里 lrc 为空, 旧实现当成"这首歌没歌词"直接结束, 用户必须切歌才能
            // 重新触发加载; 这些失败码是瞬时的, 退避重试大概率能拿到真歌词。
            // code==200 是服务端的权威答复(有歌词或无歌词), 不再重试。
            repeat(4) { attempt ->
                try {
                    val lyricResponse = RetrofitClient.api.getLyric(id = songId)
                    val code = lyricResponse.code
                    val lrcText = lyricResponse.lrc?.lyric ?: ""
                    val tlyricText = lyricResponse.tlyric?.lyric ?: ""
                    if (code != 200 && attempt < 3) {
                        Log.w("PlayerViewModel", "fetchLyrics unsettled songId=$songId code=$code, retry ${attempt + 1}")
                        delay(700L + attempt * 400L)
                        return@repeat
                    }
                    // 只缓存 code==200 的权威结果(有歌词/确无歌词)。code!=200 是瞬时
                    // 失败(风控/需登录), 不写缓存也不置"确无歌词", 按钮保持可点可重试。
                    if (code == 200) {
                        LyricsCache.put(getApplication(), songId, lrcText, tlyricText)
                    }
                    // 只在本请求仍是"当前歌"时写入——恢复路径与 playSong 的并发请求
                    // 返回乱序时, 旧请求不得覆盖新歌的歌词/译文
                    if (currentSongId.value == songId && code == 200) {
                        // 同上: 解析放 Default, 避免网络返回后在主线程解 LRC。
                        if (lrcText.isNotEmpty()) {
                            lyrics.value = withContext(Dispatchers.Default) { LrcParser.parse(lrcText) }
                            // 有歌词：标记为"当前歌的歌词就绪"（供 UI 自动回切歌词视图）
                            lyricsSongId.value = songId
                            lyricsNoContentSongId.value = -1L
                        } else {
                            // lrc 为空（确无歌词）: 标记当前歌，UI 置灰歌词按钮。
                            lyricsNoContentSongId.value = songId
                        }
                        translatedLyrics.value =
                            if (tlyricText.isNotEmpty()) {
                                withContext(Dispatchers.Default) { LrcParser.parse(tlyricText) }
                            } else {
                                emptyList()
                            }
                    }
                    Log.d(
                        "PlayerViewModel",
                        "fetchLyrics id=$songId code=$code lrc=${lrcText.length} " +
                            "tlyric=${tlyricText.length} current=${currentSongId.value}"
                    )
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 失败不清空已有歌词(网络抖动不该把 UI 变空白), 重试后仍失败才退出
                    if (attempt == 3) {
                        Log.e("PlayerViewModel", "fetchLyrics failed for songId=$songId", e)
                        return
                    }
                    delay(700L + attempt * 400L)
                }
            }
        } finally {
            // 被切歌或显式重试取消的旧 Job 不允许清掉新请求的加载态。
            if (currentCoroutineContext().isActive && currentSongId.value == songId) {
                lyricsLoading.value = false
            }
        }
    }

    /**
     * 手动重试当前歌歌词。请求失败后用户点歌词按钮可再次触发加载；
     * 清掉去重与"确无歌词"标记，强制重新请求（失败结果本就不入缓存）。
     */
    fun retryLyrics() {
        val songId = currentSongId.value ?: return
        if (songId <= 0) return
        lyricsNoContentSongId.value = -1L
        lyricsRequestedSongId = -1L
        fetchLyricsForSong(songId)
    }

    /**
     * 进程重建、Service 未存活时，用持久化会话的当前曲目对齐 ViewModel。
     * 会话（queue[index]）是唯一真源，避免持久化单曲字段与队列因分别写盘而发散。
     */
    fun syncCurrentSongFromSession(songId: Long, title: String, artist: String, artwork: String) {
        if (songId <= 0 || currentSongId.value == songId) return
        resetLyricsForNewSong()
        currentSongId.value = songId
        currentSongName.value = title
        currentSongArtist.value = artist
        currentSongArtwork.value = artwork
        fetchLyricsForSong(songId)
    }

    /** 分享链接只载入元数据，不取链；暂停旧项，避免元数据与仍在播放的歌曲错位。 */
    fun prepareSongWithoutPlay(songId: Long, title: String, artist: String, artworkUrl: String) {
        pausePlayback()
        PlaybackService.instance?.clearUpcomingPreload()
        resetLyricsForNewSong()
        currentSongId.value = songId
        currentSongName.value = title
        currentSongArtist.value = artist
        currentSongArtwork.value = artworkUrl
        currentIsTrial.value = false
        isBuffering.value = false
        updateProgress(0L, 0L)
        fetchLyricsForSong(songId)
        PlaybackStateManager.saveState(getApplication(), songId, title, artist, artworkUrl, false)
    }

    fun togglePlayPause() {
        val pending = pendingStart
        if (pending?.autoPlay == true) {
            pausePlayback()
            return
        }
        val songId = currentSongId.value?.takeIf { it > 0L } ?: return
        val service = PlaybackService.instance
        if (service?.hasReusableSelection(songId) == true) {
            if (service.player.playWhenReady && service.player.playbackState != Player.STATE_ENDED) {
                pausePlayback()
            } else {
                service.playCurrentSelection(restart = false)
            }
        } else {
            playSong(songId, currentSongName.value.orEmpty(), currentSongArtist.value.orEmpty(),
                currentSongArtwork.value.orEmpty(), privilege = lastSongPrivilege)
        }
    }

    /** 仅暂停播放，保留当前歌曲与队列（LINE 模式队尾停用）。 */
    fun pausePlayback(userIntent: Boolean = true) {
        val service = PlaybackService.instance
        if (service != null) service.pausePlayback(userIntent) else {
            if (userIntent) PlaybackService.invalidateQueueLoads()
            cancelPendingPlayback()
        }
        isPlaying.value = false
        isBuffering.value = false
    }

    fun seekTo(position: Long) {
        val service = PlaybackService.instance ?: return
        val songId = service.currentSongId() ?: return
        if (songId == currentSongId.value) {
            service.player.seekTo(position.coerceAtLeast(0L))
        }
    }

    fun stopService() {
        cancelPendingPlayback()
        PlaybackService.recovery.resetFailures()
        preloadCache = null
        val app = getApplication<Application>()
        val service = PlaybackService.instance
        if (service != null) service.stopPlaybackService() else PlaybackStateManager.clearState(app)
        isPlaying.value = false
        isBuffering.value = false
        updateProgress(0L, 0L)
        resetLyricsForNewSong()
        lyricsLoading.value = false
        currentIsTrial.value = false
        currentSongId.value = null
        currentSongName.value = null
        currentSongArtist.value = null
        currentSongArtwork.value = null
    }

    override fun onCleared() {
        cancelPreload()
        if (PlaybackService.callbackOwner === callbackOwner) {
            PlaybackService.callbackOwner = null
            PlaybackService.onProgressUpdate = null
            PlaybackService.nextBackgroundSampleDelay = null
            PlaybackService.onServicePaused = null
            PlaybackService.onPlaybackEnded = null
            PlaybackService.onPlaybackNext = null
            PlaybackService.onPlaybackPrevious = null
            PlaybackService.onIsPlayingChanged = null
            PlaybackService.onSongTransitioned = null
            PlaybackService.onBufferingChanged = null
            PlaybackService.onRecoveryChanged = null
            PlaybackService.onRecoveryNotice = null
        }
    }
}
