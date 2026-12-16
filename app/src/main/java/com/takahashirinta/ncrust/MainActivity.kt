package com.takahashirinta.ncrust

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.takahashirinta.ncrust.account.EntitlementReason
import com.takahashirinta.ncrust.account.PlaybackNotice
import com.takahashirinta.ncrust.account.QualityLadder
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CookieJarStore
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumItem
import com.takahashirinta.ncrust.network.model.ArtistItem
import com.takahashirinta.ncrust.player.PlaybackQueueLogic
import com.takahashirinta.ncrust.player.PlaybackService
import com.takahashirinta.ncrust.player.PlaybackStateManager
import com.takahashirinta.ncrust.player.PlaybackStateManager.PlaybackSession
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.playlist.PlaylistPanelMode
import com.takahashirinta.ncrust.playlist.PlaylistPanelRequest
import com.takahashirinta.ncrust.power.BackgroundActivity
import com.takahashirinta.ncrust.share.NeteaseLink
import com.takahashirinta.ncrust.share.NeteaseLinkParser
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.LocalHeightClass
import com.takahashirinta.ncrust.ui.PlayerLayoutMetrics
import com.takahashirinta.ncrust.ui.components.BackgroundActivityDialog
import com.takahashirinta.ncrust.ui.components.LocalOverlayBackdrop
import com.takahashirinta.ncrust.ui.components.LocalOverlayBackdropConsumers
import com.takahashirinta.ncrust.ui.components.LocalPageBackdrop
import com.takahashirinta.ncrust.ui.components.LocalWideNavRailState
import com.takahashirinta.ncrust.ui.components.PlayAllDialog
import com.takahashirinta.ncrust.ui.components.PlaylistManagementOverlay
import com.takahashirinta.ncrust.ui.components.PlaylistMenuSheet
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.PlaylistNoticeHost
import com.takahashirinta.ncrust.ui.components.QrLoginDialog
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.SongMenuSheet
import com.takahashirinta.ncrust.ui.components.TopScrimIconButton
import com.takahashirinta.ncrust.ui.components.UpdateNavDot
import com.takahashirinta.ncrust.ui.components.captureOverlayBackdrop
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.heightClassFor
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.Strings
import com.takahashirinta.ncrust.ui.i18n.getSavedLanguageCode
import com.takahashirinta.ncrust.ui.i18n.saveLanguageCode
import com.takahashirinta.ncrust.ui.i18n.stringsForCode
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.LocalSetMotionProfile
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.motion.rememberMotionPreferences
import com.takahashirinta.ncrust.ui.navigation.MainNavGraph
import com.takahashirinta.ncrust.ui.navigation.NavRoutes
import com.takahashirinta.ncrust.ui.player.LocalPlayerCoverTransition
import com.takahashirinta.ncrust.ui.player.PlayerCardOverlay
import com.takahashirinta.ncrust.ui.player.PlayerCoverTransitionController
import com.takahashirinta.ncrust.ui.player.SongArtworkVisibility
import com.takahashirinta.ncrust.ui.screen.*
import com.takahashirinta.ncrust.ui.theme.NcrustTheme
import com.takahashirinta.ncrust.ui.theme.ThemeMode
import com.takahashirinta.ncrust.ui.theme.loadThemeColorIndex
import com.takahashirinta.ncrust.ui.theme.loadThemeMode
import com.takahashirinta.ncrust.ui.theme.resolveDarkTheme
import com.takahashirinta.ncrust.ui.theme.saveThemeColorIndex
import com.takahashirinta.ncrust.ui.theme.saveThemeMode
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustZIndex
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import com.takahashirinta.ncrust.update.UpdateService
import com.takahashirinta.ncrust.warmup.AppWarmup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    // 外部传入的分享/深链文本（ACTION_SEND / ACTION_VIEW），交由 MainScreen 统一解析。
    // 冷启动与已在前台（onNewIntent）两条路径都会写入。
    private val incomingLink = androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleExternalIntent(intent)
        // 手机锁竖屏、大屏(平板/折叠展开/车机)放开方向。见 applyOrientationPolicy。
        applyOrientationPolicy()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        RetrofitClient.init(this)
        // 会话判定：启动时一次。必须在 RetrofitClient.init 之后（要读已加载的 cookie），
        // 且在 AppWarmup 之前（预热里的收藏/推荐请求会带上 cookie）。
        SessionMonitor.init(this)
        // 冷启动即刻并发启动预热：Home 三条网络 + 封面 Coil 预取。
        // splash 期间跑完，进入主页时 ContentCache 已就位，无 loader 闪烁。
        AppWarmup.start(this)
        // 更新检查：先把上次发现的结果读回来（24 小时窗口内不再联网，但横幅要立刻能显示）。
        UpdateService.init(this)
        PlaylistManager.init(this)
        enableEdgeToEdge()
        setContent {
            var themeIndex by remember {
                mutableIntStateOf(loadThemeColorIndex(this@MainActivity))
            }
            var themeMode by remember {
                mutableStateOf(loadThemeMode(this@MainActivity))
            }
            var languageCode by remember {
                mutableStateOf(getSavedLanguageCode(this@MainActivity))
            }
            val motionPreferences = rememberMotionPreferences()
            val setMotionProfile = remember(motionPreferences) { motionPreferences::select }
            val isDark = resolveDarkTheme(themeMode)

            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            CompositionLocalProvider(
                LocalStrings provides stringsForCode(languageCode),
                LocalMotion provides motionPreferences.profile,
                LocalSetMotionProfile provides setMotionProfile,
            ) {
                NcrustTheme(themeIndex = themeIndex, isDark = isDark) {
                    val overlayBackdrop = rememberSurfaceLayerBackdrop()
                    val overlayConsumers = remember { mutableStateMapOf<Any, Unit>() }

                    // Overlay Backdrop 必须在根 Scaffold 之上注入，使内置 MiuixPopupHost 中的
                    // GlassDialog / GlassBottomSheet / 下拉菜单都能按需采集根视图模糊。
                    CompositionLocalProvider(
                        LocalOverlayBackdropConsumers provides overlayConsumers,
                        LocalOverlayBackdrop provides overlayBackdrop,
                    ) {
                        Scaffold(
                            containerColor = MiuixTheme.colorScheme.surface,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        ) { _ ->
                            var showSplash by remember { mutableStateOf(true) }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .captureOverlayBackdrop(overlayBackdrop),
                            ) {
                                MainScreen(
                                    themeIndex = themeIndex,
                                    onThemeChange = { newIndex ->
                                        themeIndex = newIndex
                                        saveThemeColorIndex(this@MainActivity, newIndex)
                                    },
                                    themeMode = themeMode,
                                    onThemeModeChange = { newMode ->
                                        themeMode = newMode
                                        saveThemeMode(this@MainActivity, newMode)
                                    },
                                    onLanguageChange = { newCode ->
                                        saveLanguageCode(this@MainActivity, newCode)
                                        languageCode = newCode
                                        showSplash = true
                                    },
                                    externalLink = incomingLink.value,
                                    onExternalLinkConsumed = { incomingLink.value = null }
                                )
                                if (showSplash) {
                                    SplashScreen(onFinished = { showSplash = false })
                                }
                            }

                            // 首次启动（splash 结束后）申请后台活动白名单：ColorOS/MIUI 等
                            // 会在熄屏后清理后台，导致播放服务被杀、重进又走一遍 splash。
                            var showBatteryPrompt by remember { mutableStateOf(false) }
                            val batteryPrefs = remember {
                                getSharedPreferences("ncrust_settings", 0)
                            }
                            LaunchedEffect(showSplash) {
                                if (!showSplash &&
                                    !batteryPrefs.getBoolean("battery_prompt_done", false) &&
                                    !BackgroundActivity.isUnrestricted(this@MainActivity)
                                ) {
                                    showBatteryPrompt = true
                                }
                            }

                            // 更新检查：等 splash 收起（首页已渲染）再等约 10 秒才联网，
                            // 避开冷启动的预热请求与首帧。24 小时窗口、开关与「失败静默」
                            // 都在 UpdateService.autoCheck 里。
                            LaunchedEffect(showSplash) {
                                if (showSplash) return@LaunchedEffect
                                delay(10_000L)
                                UpdateService.autoCheck(this@MainActivity)
                            }
                            if (showBatteryPrompt) {
                                BackgroundActivityDialog(
                                    onAllow = {
                                        batteryPrefs.edit().putBoolean("battery_prompt_done", true).apply()
                                        showBatteryPrompt = false
                                        runCatching {
                                            startActivity(BackgroundActivity.requestIntent(this@MainActivity))
                                        }.onFailure {
                                            runCatching {
                                                startActivity(BackgroundActivity.appDetailsIntent(this@MainActivity))
                                            }
                                        }
                                    },
                                    onLater = {
                                        batteryPrefs.edit().putBoolean("battery_prompt_done", true).apply()
                                        showBatteryPrompt = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTop：应用已在前台时复用实例，新 Intent 由此送达。
        setIntent(intent)
        handleExternalIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 回前台且距上次判定 ≥ 30 分钟才复核（登录失效最常见的时间窗就是"隔天再打开"）。
        SessionMonitor.onResume(this)
    }

    /**
     * 从外部 Intent 提取分享文本 / 深链 URL。只做提取，不做解析导航——
     * 统一交给 MainScreen 的解析器（与剪贴板同一路径）。
     */
    private fun handleExternalIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!text.isNullOrBlank()) incomingLink.value = text
            }
            Intent.ACTION_VIEW -> {
                val url = intent.dataString
                if (!url.isNullOrBlank()) incomingLink.value = url
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 折叠展开/合拢会改变 smallestScreenWidthDp，需重新判定手机/大屏。
        applyOrientationPolicy()
    }

    /**
     * 方向策略：以与方向无关的 smallestScreenWidthDp 判定形态。
     *  - 手机（< 600dp）：锁竖屏，行为与旧版一致；
     *  - 大屏（平板 / 折叠展开 / 车机，>= 600dp）：不限制方向，避免大屏信箱模式黑边。
     *
     * 用 smallestScreenWidthDp 而非当前宽度：手机横屏时当前宽度可能 >= 600dp，
     * 会误判成大屏。该值随折叠形态变化，故在 onConfigurationChanged 里重跑。
     */
    private fun applyOrientationPolicy() {
        val smallestWidthDp = resources.configuration.smallestScreenWidthDp
        requestedOrientation = if (smallestWidthDp < 600) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

/**
 * 播放权益判定原因 → 文案。
 *
 * trial 的登录原因与跳过不同：试听时是「登录后**可能**可完整播放」（登录后仍可能只给到试听），
 * 跳歌时是确定的「登录后可播放」。
 */
internal fun reasonText(
    strings: Strings,
    reason: EntitlementReason,
    trial: Boolean = false
): String = when (reason) {
    EntitlementReason.VIP -> strings.playbackReasonVip
    EntitlementReason.ALBUM -> strings.playbackReasonAlbum
    EntitlementReason.COPYRIGHT -> strings.playbackReasonCopyright
    EntitlementReason.LOGIN ->
        if (trial) strings.playbackReasonLoginTrial else strings.playbackReasonLogin
    EntitlementReason.UNKNOWN -> strings.playbackReasonUnknown
}

/** 播放模式：0=顺序循环, 1=单曲循环, 2=乱序, 3=顺序线性(播完停), 4=相似无限(FM 电台)。 */
object QueueModes {
    const val CYCLE = 0
    const val SINGLE = 1
    const val SHUFFLE = 2
    const val LINE = 3
    const val INFINITY = 4
}

@Composable
fun MainScreen(
    themeIndex: Int = 0,
    onThemeChange: (Int) -> Unit = {},
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onLanguageChange: (String) -> Unit = {},
    // 外部 Intent（ACTION_SEND / ACTION_VIEW）传入的文本；处理后经 onExternalLinkConsumed 清空。
    externalLink: String? = null,
    onExternalLinkConsumed: () -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(1) }
    // 根布局实测高度(px)：车机会把窗口内容区 inset 到系统栏之间，但 WindowInsets
    // 全为 0、screenHeightDp 又是整屏高度，只有实测高度才准。
    var rootHeightPx by remember { mutableStateOf(0f) }
    val playerViewModel: PlayerViewModel = viewModel()
    val isPlaying by playerViewModel.isPlaying.collectAsState()
    val confirmedSongId by playerViewModel.currentSongId.collectAsState()
    var currentSong by remember { mutableStateOf<SongItem?>(null) }
    val context = LocalContext.current
    val playlistStrings by rememberUpdatedState(LocalStrings.current)
    val motion by rememberUpdatedState(LocalMotion.current)

    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    // ---------- 系统栏高度 ----------
    // 正常设备从 WindowInsets 取；车机（Android Automotive）的 CarSystemUI 顶/底栏是
    // 独立窗口、不下发 WindowInsets（实测全为 0），但系统会把应用窗口内容区 inset
    // 到系统栏之间——所以车机上内容区高度靠根布局实测，而不是 screenHeightDp。
    val sysStatusPx = WindowInsets.statusBars.getTop(density).toFloat()
    val sysBottomPx = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.captionBar)
        .getBottom(density)
        .toFloat()

    // 宽屏（平板/折叠展开/车机）：左侧悬浮 GlassNavigationRail 取代底部导航，内容随 railState.progress 平移。
    val configuration = LocalConfiguration.current
    val windowWidthDp = configuration.screenWidthDp
    val isWideLayout = windowWidthDp >= 600
    val railReservedWidthPx = with(density) {
        (NcrustSize.NavRailExpandedWidth + NcrustSize.NavRailMargin).toPx()
    }

    // 是否运行在 Android Automotive(车机)。车机的内容区要根布局实测（CarSystemUI 把
    // 内容区 inset 到系统栏之间，但 WindowInsets 全为 0、screenHeightDp 又对不上）。
    val isAutomotive =
        (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_CAR

    // 卡片相关尺寸：GlassNavigationBar 高 54dp + max(24dp, sysBottom)，MiniPlayer 高 60dp + 8dp 悬浮间距。
    val navBarHeightPx = if (isWideLayout) 0f else with(density) { NcrustSize.NavBarHeight.toPx() }
    val miniBarHeightPx = with(density) { NcrustSize.MiniPlayerHeight.toPx() }
    val miniBarBottomGapPx = with(density) { NcrustSize.MiniPlayerBottomGap.toPx() }
    val minBottomMarginPx = with(density) {
        (if (isWideLayout) NcrustSize.WideMinBottomMargin else NcrustSize.NavBarMinBottomMargin).toPx()
    }
    val effectiveBottomPx = PlayerLayoutMetrics.effectiveBottomMarginPx(sysBottomPx, minBottomMarginPx)
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val contentHeightPx = if (isAutomotive && rootHeightPx > 0f) rootHeightPx else screenHeightPx
    val heightClass = heightClassFor(with(density) { contentHeightPx.toDp().value })

    val displayHeightPx = PlayerLayoutMetrics.displayHeightPx(
        screenHeightPx = contentHeightPx,
        statusBarPx = sysStatusPx,
        navBarPx = sysBottomPx,
        measuredRootPx = rootHeightPx,
    )

    val collapsedOffsetY = PlayerLayoutMetrics.collapsedOffsetY(
        displayHeightPx = displayHeightPx,
        statusBarPx = sysStatusPx,
        effectiveBottomInsetPx = effectiveBottomPx,
        bottomNavHeightPx = navBarHeightPx,
        miniBarHeightPx = miniBarHeightPx,
        miniBarBottomGapPx = miniBarBottomGapPx,
    )

    val totalDragDistancePx = contentHeightPx * 0.85f

    val navBarHideOffset = if (isWideLayout) {
        0f
    } else {
        effectiveBottomPx + navBarHeightPx + with(density) { 32.dp.toPx() }
    }
    // ------------------------------------

    // 自 ViewModel 恢复 currentSong 之状态。
    LaunchedEffect(Unit) {
        val name = playerViewModel.currentSongName.value
        val artist = playerViewModel.currentSongArtist.value
        val artwork = playerViewModel.currentSongArtwork.value
        val songId = playerViewModel.currentSongId.value
        if (name != null && songId != null && songId > 0 && currentSong == null) {
            currentSong = SongItem(
                id = songId,
                name = name,
                artists = if (artist != null) listOf(ArtistItem(name = artist)) else null,
                album = AlbumItem(id = null, name = "", picUrl = artwork),
                duration = null
            )
        }
    }

    val progress = remember { Animatable(0f) }
    val coverTransition = remember { PlayerCoverTransitionController() }
    val pageCovered by remember { derivedStateOf { progress.value >= 1f } }

    var menuSong by remember { mutableStateOf<SongItem?>(null) }
    var menuSongActions by remember { mutableStateOf<List<SongMenuAction>>(emptyList()) }
    // 播放列表长按操作表：各页只给本页特有的动作（编辑、删除、多选），播放 / 队列 / 收藏在这里统一追加。
    var menuPlaylist by remember { mutableStateOf<PlaylistMenuTarget?>(null) }
    var menuPlaylistActions by remember { mutableStateOf<List<SongMenuAction>>(emptyList()) }

    var playbackQueue by remember { mutableStateOf<List<SongItem>>(emptyList(), referentialEqualityPolicy()) }
    var currentQueueIndex by remember { mutableIntStateOf(-1) }
    // 续播取链期间若自然结束，复用在途请求并记下起播意图。
    val infinityNeedsPlay = remember { mutableStateOf(false) }
    var pendingPlayAllSongs by remember { mutableStateOf<Pair<Pair<Long, Int>, List<SongItem>>?>(null) }
    var playMode by remember { mutableIntStateOf(QueueModes.CYCLE) }
    var shuffledIndices by remember { mutableStateOf<List<Int>>(emptyList()) }
    var shuffledPosition by remember { mutableIntStateOf(0) }
    var preparedRound by remember { mutableStateOf<Pair<PlaybackSession, List<Int>>?>(null, referentialEqualityPolicy()) }
    // FM 模式也可能播放日推兜底或手动加入的曲目，不能仅凭模式发送 FM 反馈。
    var fmMode by remember { mutableStateOf(false) }
    var fmFeedbackEpoch by remember { mutableIntStateOf(-1) }
    var fmFeedbackIds by remember { mutableStateOf(emptySet<Long>()) }
    var pendingFmDislike by remember { mutableStateOf<Long?>(null) }
    val queueLoad = remember { mutableStateOf<Pair<Pair<Long, Int>, Job>?>(null) }
    val infinityJob = remember { mutableStateOf<Pair<Pair<Long, Int>, Job>?>(null) }

    fun cancelQueueLoads() {
        PlaybackService.invalidateQueueLoads()
        queueLoad.value?.second?.cancel()
        queueLoad.value = null
        infinityJob.value?.second?.cancel()
        infinityJob.value = null
        infinityNeedsPlay.value = false
        pendingPlayAllSongs = null
    }

    fun queueLoadStamp() = PlaybackService.queueLoadStamp()
    fun hasQueueLoad() = queueLoad.value?.let { (stamp, job) -> stamp == queueLoadStamp() && job.isActive } == true

    fun <T> loadForQueue(
        load: suspend (isCurrent: () -> Boolean) -> T,
        onError: () -> Unit = {},
        commit: (T) -> Unit,
    ) {
        cancelQueueLoads()
        val stamp = queueLoadStamp()
        val isCurrent = { stamp == queueLoadStamp() }
        // 阻塞请求可能晚于取消返回；只在主线程接受仍属于当前命令和账号的结果。
        queueLoad.value = stamp to coroutineScope.launch(Dispatchers.Main) {
            val result = try {
                load(isCurrent)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isCurrent()) onError()
                return@launch
            } finally {
                if (queueLoad.value?.first == stamp) queueLoad.value = null
            }
            if (isCurrent()) commit(result)
        }
    }

    fun songParams(s: SongItem) = Triple(
        s.name,
        s.artists?.joinToString("/") { it.name } ?: "",
        s.album?.picUrl ?: ""
    )

    fun generateShuffledIndices() {
        if (playbackQueue.isEmpty()) return
        val current = currentQueueIndex.coerceIn(0, playbackQueue.size - 1)
        shuffledIndices = listOf(current) + playbackQueue.indices.filter { it != current }.shuffled()
        shuffledPosition = 0
    }

    fun applySession(session: PlaybackSession) {
        playbackQueue = session.queue
        currentQueueIndex = session.queueIndex
        playMode = session.playMode
        fmMode = session.fmMode
        shuffledIndices = session.shuffledIndices
        shuffledPosition = session.shuffledPosition
    }

    fun nextShuffleRound(session: PlaybackSession): List<Int> {
        preparedRound?.takeIf { it.first === session }?.let { return it.second }
        return PlaybackQueueLogic.newShuffleRound(session.queue.size, session.queueIndex)
            .also { preparedRound = session to it }
    }

    fun persistSession(): PlaybackSession {
        val session = PlaybackSession(playbackQueue, currentQueueIndex, playMode, fmMode, shuffledIndices, shuffledPosition)
        val previous = PlaybackStateManager.latestSession
        if (previous?.queue === playbackQueue && previous == session) return previous
        PlaybackStateManager.saveSession(context, session)
        preparedRound = null
        playerViewModel.resetPreloadFlag()
        return session
    }

    // 冷启动只恢复一次。进程内则复用 Service 或用户最后发布的整个快照。
    LaunchedEffect(Unit) {
        val session = PlaybackStateManager.getSession(context) ?: return@LaunchedEffect
        if (session.queue.isEmpty()) return@LaunchedEffect
        val pendingId = PlaybackService.recovery.pending?.songId
        applySession(session)
        if (currentQueueIndex !in playbackQueue.indices) currentQueueIndex = 0
        fmMode = fmMode && playMode == QueueModes.INFINITY
        if (playMode == QueueModes.SHUFFLE) {
            if (shuffledIndices.size != playbackQueue.size ||
                shuffledIndices.toSet() != playbackQueue.indices.toSet()) generateShuffledIndices()
            shuffledPosition = PlaybackQueueLogic.realignShuffledPosition(shuffledIndices, currentQueueIndex, shuffledPosition)
        }
        persistSession()
        val id = pendingId ?: playerViewModel.currentSongId.value
        val song = if (id == null) playbackQueue.getOrNull(currentQueueIndex) else playbackQueue.firstOrNull { it.id == id }
        if (song != null) {
            currentSong = song
            if (id == null) {
                val (title, artist, artwork) = songParams(song)
                playerViewModel.syncCurrentSongFromSession(song.id, title, artist, artwork)
            }
        }
    }

    fun removeFromQueue(index: Int) {
        // 删当前歌之前的项时必须按歌曲身份重新定位当前索引：只 clamp 索引的话它会
        // 一格一格指向"当前歌的后一首"，不变量当场破坏（spec/fixtures/queue 的 remove 规格）。
        val next = PlaybackQueueLogic.removeAt(playbackQueue, currentQueueIndex, index)
        if (next.queue === playbackQueue) return
        cancelQueueLoads()
        fmFeedbackIds = fmFeedbackIds - playbackQueue[index].id
        playbackQueue = next.queue
        currentQueueIndex = next.currentIndex
        Log.d("MainScreen", "removeFromQueue $index -> index=${next.currentIndex} size=${next.queue.size}")
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun moveInQueue(expectedQueue: List<SongItem>, expectedIndex: Int, from: Int, to: Int) {
        // 落位动画期间队列可能换曲或被替换；只修改原快照中仍待播放的区间。
        if (playbackQueue !== expectedQueue || currentQueueIndex != expectedIndex || playMode == QueueModes.INFINITY) return
        if (from !in playbackQueue.indices || to !in playbackQueue.indices ||
            from <= currentQueueIndex || to <= currentQueueIndex || from == to
        ) return
        cancelQueueLoads()
        val item = playbackQueue[from]
        playbackQueue = playbackQueue.toMutableList().apply { removeAt(from); add(to, item) }
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun playFromQueue(index: Int, restart: Boolean = false) {
        val song = playbackQueue.getOrNull(index) ?: return
        coverTransition.discardOtherSong(song.id)
        currentQueueIndex = index
        if (playMode == QueueModes.SHUFFLE) {
            shuffledPosition = PlaybackQueueLogic.realignShuffledPosition(shuffledIndices, index, shuffledPosition)
        }
        val (title, artist, artwork) = songParams(song)
        infinityNeedsPlay.value = false
        persistSession()
        playerViewModel.playSong(song.id, title, artist, artwork, privilege = song.privilege, restart = restart)
        if (currentSong == null) currentSong = song
    }

    // ---------- Infinity 无限播放（FM 电台, 作为播放模式之一 INFINITY） ----------
    /**
     * 队尾续播。数据源取决于入口:
     *  - FM 电台(fmMode): 继续调私人 FM 流 getPersonalFm, 保持"电台"体验;
     *  - 相似无限(Infinity 播放模式): 以当前歌为种子拉相似歌曲。
     * 已入队的歌会被过滤, 防止环绕重复; 数据源为空时兜底每日推荐, 避免断播。
     * in-flight 防重入:预载心跳与播完路径可能几乎同时触发。
     *
     * [startPlaying] = false 表示"只是在预载窗口里提前续播"：续播曲只**追加并按身份预载**，
     * 让当前歌自然无缝交接。旧实现在预载窗口就直接 playFromQueue，把还在响的那首歌提前
     * 一分钟掐掉——听感上就是"播着播着跳到别的歌"。
     */
    fun launchInfinity(startPlaying: Boolean = true) {
        if (hasQueueLoad()) return
        val stamp = queueLoadStamp()
        val active = infinityJob.value
        if (active?.first == stamp && active.second.isActive) {
            // 歌已经播完、续播却还在网络里：这次的起播意图不能丢，否则停在队尾不动，
            // 再点播放键也不会恢复（ExoPlayer 的 play() 对已结束的播放器无效）。
            if (startPlaying) infinityNeedsPlay.value = true
            Log.d("MainScreen", "infinity in flight, pendingPlay=$startPlaying")
            return
        }
        active?.second?.cancel()
        val seed = playbackQueue.getOrNull(currentQueueIndex) ?: return
        val baseQueue = playbackQueue
        val existingIds = baseQueue.map { it.id }.toSet()
        val fromFm = fmMode
        infinityNeedsPlay.value = startPlaying
        infinityJob.value = stamp to coroutineScope.launch(Dispatchers.Main) {
            val primary = if (fromFm) {
                // 私人 FM 流: 一次只返回一小批, 队尾再拉一次即无限续播电台。
                runCatching { PlaylistApi.getPersonalFm() }.getOrDefault(emptyList())
            } else {
                // 相似歌曲（以当前歌为种子），听着听着往相似方向延伸。
                runCatching { PlaylistApi.getSimilarSongs(seed.id) }.getOrDefault(emptyList())
            }.filter { it.id > 0 && it.id !in existingIds }
            if (stamp != queueLoadStamp()) return@launch
            val continuation = if (primary.isNotEmpty()) primary else
                runCatching {
                    PlaylistApi.getDailyRecommendSongs().filter { it.id !in existingIds }
                }.getOrDefault(emptyList())
            if (continuation.isEmpty()) {
                // 数据源没给出新歌（FM 流全是已入队的重复项 / 风控返回空）：队尾确实没有
                // 下一首可用。留日志痕，便于真机上区分"没续播"与"续播了但没起播"。
                Log.d("MainScreen", "infinity continuation empty: seedId=${seed.id} fm=$fromFm")
                return@launch
            }
            if (stamp != queueLoadStamp() || playbackQueue !== baseQueue || playMode != QueueModes.INFINITY ||
                fmMode != fromFm || playbackQueue.getOrNull(currentQueueIndex)?.id != seed.id) return@launch
            val shouldPlay = infinityNeedsPlay.value
            infinityNeedsPlay.value = false
            infinityJob.value = null
            val startIdx = playbackQueue.size
            if (fromFm && primary.isNotEmpty()) {
                if (fmFeedbackEpoch != stamp.second) fmFeedbackIds = emptySet()
                fmFeedbackEpoch = stamp.second
                fmFeedbackIds = fmFeedbackIds + primary.map(SongItem::id)
            }
            playbackQueue = playbackQueue + continuation.distinctBy { it.id }
            if (shouldPlay) playFromQueue(startIdx) else persistSession()
        }
    }

    fun playbackStep(session: PlaybackSession, forward: Boolean, natural: Boolean = false) = with(session) {
        if (forward) PlaybackQueueLogic.stepNext(queue, queueIndex, playMode, shuffledIndices, shuffledPosition, natural)
        else PlaybackQueueLogic.stepPrevious(queue, queueIndex, playMode, shuffledIndices, shuffledPosition)
    }

    fun targetSession(session: PlaybackSession, step: PlaybackQueueLogic.Step): PlaybackSession? = when (step) {
        is PlaybackQueueLogic.Step.Play -> session.copy(queueIndex = step.index,
            shuffledPosition = step.shuffledPosition.takeIf { it >= 0 } ?: session.shuffledPosition)
        PlaybackQueueLogic.Step.NewShuffleRound -> {
            val round = nextShuffleRound(session)
            session.copy(queueIndex = round.first(), shuffledIndices = round, shuffledPosition = 0)
        }
        PlaybackQueueLogic.Step.Repeat -> session
        else -> null
    }

    fun navigateQueue(forward: Boolean, natural: Boolean = false, skipCurrent: Boolean = false) {
        val session = PlaybackStateManager.latestSession?.let(PlaybackService::sessionForNavigation)
        val step = session?.let { playbackStep(it, forward, natural) }
        // 手动下一首可以接管在途续播，其余显式指令取消尚未提交的队列请求。
        if (!natural && (skipCurrent || step != PlaybackQueueLogic.Step.Continue || hasQueueLoad())) cancelQueueLoads()
        val target = if (session != null && step != null) targetSession(session, step) else null
        if (skipCurrent && (target == null || target.queue.getOrNull(target.queueIndex)?.id == currentSong?.id)) {
            // 无下一首就暂停，不把「跳过」变成重播；FM / 相似无限还会在队尾尝试续播。
            playerViewModel.pausePlayback()
            if (step != PlaybackQueueLogic.Step.Continue) return
        }
        if (session == null || step == null) return
        when {
            target != null -> {
                applySession(target)
                playFromQueue(target.queueIndex, restart = true)
            }
            step == PlaybackQueueLogic.Step.Stop -> {
                applySession(session)
                persistSession()
                playerViewModel.pausePlayback(userIntent = !natural)
            }
            step == PlaybackQueueLogic.Step.Continue -> {
                applySession(session)
                launchInfinity()
            }
            step == PlaybackQueueLogic.Step.Restart -> session.queue.getOrNull(session.queueIndex)?.let {
                // 取链期间，单曲循环的上一首不能 seek 仍在发声的旧曲。
                if (PlaybackService.instance?.currentSongId() == it.id) playerViewModel.seekTo(0)
            }
        }
    }

    fun canSendFmDislike(songId: Long): Boolean {
        val recovery = PlaybackService.recovery
        val pendingSongId = recovery.pending?.songId
        return fmMode && playMode == QueueModes.INFINITY && fmFeedbackEpoch == RetrofitClient.sessionEpoch() &&
            CookieJarStore.hasLoginCredential(RetrofitClient.getCookie()) && songId in fmFeedbackIds &&
            playbackQueue.getOrNull(currentQueueIndex)?.id == songId && !hasQueueLoad() &&
            !recovery.isAdvancing && (pendingSongId == null || pendingSongId == songId) &&
            PlaybackService.instance?.currentSongId() == songId
    }

    fun dislikeFmSong(songId: Long) {
        if (currentSong?.id != songId || !canSendFmDislike(songId) || pendingFmDislike != null) return
        val stamp = queueLoadStamp()
        val credential = RetrofitClient.getCookie().orEmpty()
        if (!CookieJarStore.hasLoginCredential(credential)) {
            Toast.makeText(context, playlistStrings.playerActions.fmDislikeFailed, Toast.LENGTH_SHORT).show()
            return
        }
        pendingFmDislike = songId
        coroutineScope.launch {
            val accepted = try {
                PlaylistApi.fmTrash(songId, credential, stamp.second)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                pendingFmDislike = null
            }
            // 旧响应不能替用户跳过后来点播的曲目，也不能影响新账号。
            if (stamp != queueLoadStamp() || currentSong?.id != songId || !canSendFmDislike(songId)) return@launch
            if (accepted) {
                fmFeedbackIds = fmFeedbackIds - songId
                Toast.makeText(context, playlistStrings.playerActions.fmDislikeSent, Toast.LENGTH_SHORT).show()
                navigateQueue(forward = true, skipCurrent = true)
            } else {
                Toast.makeText(context, playlistStrings.playerActions.fmDislikeFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 媒体键与确认切歌同步投递；没有组合时 Service 使用同一会话推进。
    DisposableEffect(playerViewModel) {
        playerViewModel.setOnSongPreviousCallback { navigateQueue(forward = false) }
        playerViewModel.setOnSongNextCallback { navigateQueue(forward = true) }
        playerViewModel.setOnSongEndedCallback { navigateQueue(forward = true, natural = true) }
        playerViewModel.setOnSongTransitionedCallback { now ->
            coverTransition.discardOtherSong(now.songId)
            PlaybackStateManager.latestSession?.let(::applySession)
            currentSong = playbackQueue.getOrNull(currentQueueIndex)?.takeIf { it.id == now.songId }
                ?: playbackQueue.firstOrNull { it.id == now.songId }
                ?: SongItem(now.songId, now.title, listOf(ArtistItem(name = now.artist)),
                    AlbumItem(id = null, name = "", picUrl = now.artwork), duration = null)
        }
        onDispose { playerViewModel.detachQueueCallbacks() }
    }

    LaunchedEffect(playerViewModel) {
        playerViewModel.preloadRequest.collect { request ->
            if (request == null) return@collect
            val base = PlaybackStateManager.latestSession ?: return@collect
            val step = playbackStep(base, forward = true, natural = true)
            if (step == PlaybackQueueLogic.Step.Continue) {
                applySession(base)
                launchInfinity(startPlaying = false)
            } else {
                val next = targetSession(base, step) ?: return@collect
                if (next.queueIndex != base.queueIndex || step == PlaybackQueueLogic.Step.Repeat) {
                    playerViewModel.stageNextSong(base, next)
                }
            }
        }
    }

    fun expandCard(song: SongItem) {
        // 展开直接使用点播元数据，不等网络取链完成才更换封面。
        currentSong = song
        val start = progress.value
        val continuing = progress.isRunning && progress.targetValue == 1f
        if (start >= 1f) return
        if (continuing && !coverTransition.canRetarget(song.id)) {
            if (coverTransition.flight?.source?.songId != song.id) coverTransition.clear()
            return
        }
        val generation = coverTransition.begin(song.id, start) { progress.value }
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                // 继续推进外层进度，但让第二次点击的封面从自己的坐标重新飞入。
                val transition = if (continuing) MotionTransition.PlayerRetarget else MotionTransition.PlayerExpand
                progress.animateTo(1f, motion.tween(transition))
            } finally {
                coverTransition.clear(generation, keepReturn = progress.value == 1f)
            }
        }
    }

    fun collapseCard(returnToSource: Boolean = true) {
        val generation = coverTransition.beginReturn(currentSong?.id.takeIf { returnToSource })
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                progress.animateTo(0f, motion.tween(MotionTransition.PlayerCollapse, FastOutSlowInEasing))
            } finally {
                coverTransition.clear(generation)
            }
        }
    }

    fun playSongItem(song: SongItem) {
        cancelQueueLoads()
        fmFeedbackIds = fmFeedbackIds - song.id
        // 单曲直接播放 → 插到当前播放的下一首并立即播放（不再是"排到队尾"）。
        // 队列未在播放（空/无当前曲）时, 该曲作为唯一一首。
        val isQueued = playbackQueue.isNotEmpty() && currentQueueIndex in playbackQueue.indices
        if (!isQueued) {
            playbackQueue = listOf(song)
            currentQueueIndex = 0
            if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
            playFromQueue(0)
            expandCard(song)
            return
        }
        // 内联 insertNext 语义：去重后把该曲插到当前歌的下一首，并让 currentQueueIndex 指向它
        val currentId = playbackQueue.getOrNull(currentQueueIndex)?.id
        if (song.id != currentId) {
            val filtered = playbackQueue.filter { it.id != song.id }.toMutableList()
            val newCurrentIndex = if (currentId != null)
                filtered.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            else -1
            val insertPos = (newCurrentIndex + 1).coerceIn(0, filtered.size)
            filtered.add(insertPos, song)
            playbackQueue = filtered
            currentQueueIndex = if (newCurrentIndex < 0) 0 else newCurrentIndex
            if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        }
        val idx = if (song.id == currentId) currentQueueIndex else playbackQueue.indexOfFirst { it.id == song.id }
        if (idx >= 0) playFromQueue(idx)
        expandCard(song)
    }

    fun insertNext(song: SongItem) {
        // 关键不变量：playbackQueue[currentQueueIndex] 必须始终等于当前正在播的歌。
        // 直接 .filter 会把当前歌之前的重复项也删掉，让 currentQueueIndex 指错下一项——
        // 于是"下一首"变成当前歌的后一首之后的项。所以先记录当前歌 id，过滤后重新定位。
        val currentId = playbackQueue.getOrNull(currentQueueIndex)?.id
        if (song.id == currentId) return  // 已在播的曲无需"下一首"到自己
        cancelQueueLoads()
        fmFeedbackIds = fmFeedbackIds - song.id
        val filtered = playbackQueue.filter { it.id != song.id }.toMutableList()
        val newCurrentIndex = if (currentId != null)
            filtered.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        else -1
        val insertPos = (newCurrentIndex + 1).coerceIn(0, filtered.size)
        filtered.add(insertPos, song)
        playbackQueue = filtered
        currentQueueIndex = if (newCurrentIndex < 0) 0 else newCurrentIndex
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun appendToQueue(song: SongItem) {
        val currentId = playbackQueue.getOrNull(currentQueueIndex)?.id
        if (song.id == currentId) return
        cancelQueueLoads()
        fmFeedbackIds = fmFeedbackIds - song.id
        val filtered = playbackQueue.filter { it.id != song.id }
        playbackQueue = filtered + song
        currentQueueIndex = if (currentId != null)
            playbackQueue.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        else 0
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun replaceQueueAndPlay(
        songs: List<SongItem>, startIndex: Int = 0, fromFm: Boolean = false, mode: Int = playMode,
        fmSourceIds: Set<Long> = emptySet(),
    ) {
        val first = songs.getOrNull(startIndex) ?: return
        cancelQueueLoads()
        fmMode = fromFm
        fmFeedbackEpoch = RetrofitClient.sessionEpoch()
        fmFeedbackIds = fmSourceIds
        playMode = if (fromFm) QueueModes.INFINITY else mode
        playbackQueue = songs
        currentQueueIndex = startIndex
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        else {
            shuffledIndices = emptyList()
            shuffledPosition = 0
        }
        playFromQueue(startIndex)
        expandCard(first)
    }

    fun playPlaylistFrom(songs: List<SongItem>, startId: Long) {
        val state = PlaybackQueueLogic.playlistStart(songs, startId)
        replaceQueueAndPlay(state.queue, state.currentIndex, mode = if (playMode == QueueModes.INFINITY) QueueModes.CYCLE else playMode)
    }

    fun startFm() = loadForQueue(
        load = { isCurrent ->
            val fm = try {
                PlaylistApi.getPersonalFm().filter { it.id > 0 }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            val songs = if (fm.isNotEmpty() || !isCurrent()) fm else PlaylistApi.getDailyRecommendSongs()
            songs to fm.map(SongItem::id).toSet()
        },
    ) { (songs, fmSourceIds) ->
        // 兜底仍进入 FM 播放模式以便队尾重试，但日推曲目不具备 FM 反馈语义。
        replaceQueueAndPlay(songs.filter { it.id > 0 }.distinctBy { it.id }, fromFm = true, fmSourceIds = fmSourceIds)
    }

    fun insertAllNext(songs: List<SongItem>) {
        if (songs.isEmpty()) return
        if (currentQueueIndex < 0) {
            replaceQueueAndPlay(songs)
            return
        }
        val currentId = playbackQueue.getOrNull(currentQueueIndex)?.id
        // 不允许把当前歌本身"塞到下一首"——那会让当前歌在队列里被 filter 掉、
        // currentQueueIndex 指向的东西完全变了。
        val toInsert = if (currentId != null) songs.filter { it.id != currentId } else songs
        if (toInsert.isEmpty()) return
        cancelQueueLoads()
        val ids = toInsert.map { it.id }.toSet()
        fmFeedbackIds = fmFeedbackIds - ids
        val filtered = playbackQueue.filter { it.id !in ids }.toMutableList()
        val newCurrentIndex = if (currentId != null)
            filtered.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        else 0
        val insertPos = (newCurrentIndex + 1).coerceIn(0, filtered.size)
        filtered.addAll(insertPos, toInsert)
        playbackQueue = filtered
        currentQueueIndex = newCurrentIndex
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun appendAllToQueue(songs: List<SongItem>) {
        if (songs.isEmpty()) return
        if (currentQueueIndex < 0) {
            replaceQueueAndPlay(songs)
            return
        }
        val existingIds = playbackQueue.map { it.id }.toSet()
        val newSongs = songs.filter { it.id !in existingIds }
        if (newSongs.isEmpty()) return
        cancelQueueLoads()
        // 尾追加不动 currentQueueIndex 前面的项，无需修正索引。
        playbackQueue = playbackQueue + newSongs
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun applyBatch(songs: List<SongItem>, action: BatchQueueAction, fromPlaylist: Boolean = false) {
        val first = songs.firstOrNull() ?: return
        when (action) {
            BatchQueueAction.PLAY_NOW -> if (fromPlaylist) playPlaylistFrom(songs, first.id) else replaceQueueAndPlay(songs)
            BatchQueueAction.INSERT_NEXT -> insertAllNext(songs)
            BatchQueueAction.APPEND -> appendAllToQueue(songs)
        }
    }

    suspend fun loadAlbumSongs(albumId: Long) = RetrofitClient.api.getAlbumDetail(albumId).songs.orEmpty().map {
        SongItem(id = it.id, name = it.name, artists = it.artists, album = it.album, duration = it.getDurationMs())
    }

    fun loadPlaylistAndPlay(playlistId: Long, action: BatchQueueAction = BatchQueueAction.PLAY_NOW) {
        val epoch = RetrofitClient.sessionEpoch()
        val credential = RetrofitClient.getCookie().orEmpty()
        loadForQueue(
            load = { isCurrent ->
                if (epoch != RetrofitClient.sessionEpoch()) null else {
                    val metadata = com.takahashirinta.ncrust.playlist.PlaylistReadApi(credential).snapshot(playlistId)
                    if (!isCurrent() || !metadata.idsComplete) null else {
                        PlaylistApi.getPlaylistDetail(playlistId, credential, epoch)
                            .takeIf { it.isNotEmpty() && it.map(SongItem::id) == metadata.trackIds }
                    }
                }
            },
            onError = { Toast.makeText(context, playlistStrings.playlists.network, Toast.LENGTH_SHORT).show() },
        ) { songs ->
            if (songs != null) applyBatch(songs, action, fromPlaylist = true)
            else Toast.makeText(context, playlistStrings.playlists.incomplete, Toast.LENGTH_SHORT).show()
        }
    }

    // 切换播放模式：顺序循环 → 单曲 → 乱序 → 顺序线性 → 相似无限(FM)，循环。
    val onTogglePlayMode: () -> Unit = {
        cancelQueueLoads()
        fmMode = false
        fmFeedbackIds = emptySet()
        playMode = (playMode + 1) % 5
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        else {
            shuffledIndices = emptyList()
            shuffledPosition = 0
        }
        persistSession()
    }

    // ============ 导航控制器 ============
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val isInMain = navBackStackEntry?.destination?.route == NavRoutes.HOME

    /**
     * 从歌曲跳到歌手/专辑页(需求: 类 Apple Music 的来源回溯)。
     * 列表接口的解析点大多不带 artist/album id——缺失时先用 song/detail
     * 现拉全量再跳; 拉取失败静默放弃, 不给出死链接。
     */
    fun resolveAndNavigate(song: SongItem, toArtist: Boolean) {
        coroutineScope.launch(Dispatchers.IO) {
            var target = song
            val idMissing = if (toArtist)
                target.artists?.firstOrNull()?.id == null
            else
                target.album?.id == null
            if (idMissing) {
                target = runCatching { PlaylistApi.getSongsByIds(listOf(song.id)) }
                    .getOrDefault(emptyList()).firstOrNull() ?: song
            }
            val artistId = target.artists?.firstOrNull()?.id
            val albumId = target.album?.id
            withContext(Dispatchers.Main) {
                when {
                    toArtist && artistId != null -> {
                        if (progress.value > 0.01f) collapseCard(returnToSource = false)
                        navController.navigate(NavRoutes.artist(artistId))
                    }
                    !toArtist && albumId != null -> {
                        if (progress.value > 0.01f) collapseCard(returnToSource = false)
                        navController.navigate(NavRoutes.album(albumId))
                    }
                }
            }
        }
    }

    // ---------- 分享/深链/剪贴板链接识别 ----------
    // 三个收件入口（剪贴板、ACTION_SEND 文本、ACTION_VIEW URL）共用同一解析器；
    // 单曲则载入播放器但不播放, 由用户按播放键才开始。
    fun handleNeteaseText(raw: String?) {
        val url = NeteaseLinkParser.extractUrl(raw) ?: return
        val parsed = NeteaseLinkParser.parseUrl(url)
        fun navigateLink(link: NeteaseLink) {
            when (link) {
                is NeteaseLink.Album -> navController.navigate(NavRoutes.album(link.id))
                is NeteaseLink.Playlist -> navController.navigate(NavRoutes.playlist(link.id))
                is NeteaseLink.Artist -> navController.navigate(NavRoutes.artist(link.id))
                else -> Unit
            }
        }
        if (parsed !is NeteaseLink.Song && parsed !is NeteaseLink.ShortLink) {
            navigateLink(parsed)
            return
        }
        loadForQueue(load = { isCurrent ->
            val link = if (parsed is NeteaseLink.ShortLink) {
                val location = withContext(Dispatchers.IO) {
                    // 只对已校验的短链域名发 HEAD，不自动跟随目标地址。
                    okhttp3.OkHttpClient.Builder().followRedirects(false).build()
                        .newCall(okhttp3.Request.Builder().url(url).head().build())
                        .execute().use { it.header("Location") }
                }
                location?.let(NeteaseLinkParser::parseUrl) ?: NeteaseLink.None
            } else parsed
            val song = if (link is NeteaseLink.Song && isCurrent()) {
                PlaylistApi.getSongsByIds(listOf(link.id)).firstOrNull { it.id == link.id }
            } else null
            link to song
        }) { (link, song) ->
            if (song != null) {
                coverTransition.discardOtherSong(song.id)
                currentSong = song
                playbackQueue = listOf(song)
                currentQueueIndex = 0
                fmMode = false
                fmFeedbackIds = emptySet()
                if (playMode == QueueModes.INFINITY) playMode = QueueModes.CYCLE
                shuffledIndices = if (playMode == QueueModes.SHUFFLE) listOf(0) else emptyList()
                shuffledPosition = 0
                persistSession()
                val (title, artist, artwork) = songParams(song)
                playerViewModel.prepareSongWithoutPlay(song.id, title, artist, artwork)
            } else navigateLink(link)
        }
    }

    // 分享出口：Android Sharesheet（标准网易云 URL + 标题/艺人文本）。
    fun shareSong(song: SongItem, chooserTitle: String) {
        val (_, artist, _) = songParams(song)
        val url = NeteaseLinkParser.songUrl(song.id)
        val text = buildString {
            append(song.name)
            if (artist.isNotEmpty()) append(" - ").append(artist)
            append('\n').append(url)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, song.name)
        }
        runCatching {
            context.startActivity(Intent.createChooser(send, chooserTitle))
        }
    }

    // 外部分享/深链（冷启动与 onNewIntent）→ 统一处理并消费，避免重复处理。
    LaunchedEffect(externalLink) {
        val link = externalLink ?: return@LaunchedEffect
        handleNeteaseText(link)
        onExternalLinkConsumed()
    }

    val lastHandledClip = remember { mutableStateOf("") }
    val lifecycleOwner = LocalLifecycleOwner.current

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event != androidx.lifecycle.Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val clip = try {
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.primaryClip?.getItemAt(0)?.text?.toString()
            } catch (_: Exception) { null } ?: return@LifecycleEventObserver
            if (clip == lastHandledClip.value || !clip.contains("163")) return@LifecycleEventObserver
            lastHandledClip.value = clip
            handleNeteaseText(clip)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pageBackdrop = rememberSurfaceLayerBackdrop()
    val wideNavRailState = rememberGlassNavigationRailState(initialExpanded = true)

    // 页面、导航、播放器及覆盖页共用高度档与 Page Backdrop。
    CompositionLocalProvider(
        LocalHeightClass provides heightClass,
        LocalPageBackdrop provides pageBackdrop,
        LocalPlayerCoverTransition provides coverTransition,
        LocalWideNavRailState provides (if (isWideLayout) wideNavRailState else null),
    ) {
    var showAbout by remember { mutableStateOf(false) }
    var showUpdate by remember { mutableStateOf(false) }
    var showWebLogin by remember { mutableStateOf(false) }
    // 宽屏（平板/折叠展开/车机）走扫码登录：会话失效横幅点了之后弹出的登录流程与用户页一致。
    var showQrRelogin by remember { mutableStateOf(false) }
    var cookieRefreshTrigger by remember { mutableIntStateOf(0) }

    // 登录成功后后台拉取一次云端收藏，供收藏页使用。
    LaunchedEffect(cookieRefreshTrigger) {
        if (cookieRefreshTrigger > 0) {
            LibraryManager.refreshFromCloud(context)
        }
    }

    // 播放权益提示（试听 / 音质封顶 / 跳过不可播的歌）：Toast 一级，不弹模态框、不打断播放。
    // rememberUpdatedState：语言切换后 LaunchedEffect(Unit) 不会重启，直接闭包捕获旧 Strings
    // 会让提示停留在上一种语言，直到进程重启。
    val noticeStrings by rememberUpdatedState(LocalStrings.current)
    LaunchedEffect(Unit) {
        playerViewModel.notice.collect { notice ->
            if (notice == null) return@collect
            val text = when (notice) {
                is PlaybackNotice.Trial -> noticeStrings.trialToast(
                    notice.seconds,
                    reasonText(noticeStrings, notice.reason, trial = true)
                )
                is PlaybackNotice.Capped -> if (notice.reason == EntitlementReason.LOGIN) {
                    noticeStrings.qualityCappedLogin
                } else {
                    noticeStrings.qualityCapped(
                        noticeStrings.qualityOptions.getOrElse(QualityLadder.indexOf(notice.level)) {
                            notice.level
                        }
                    )
                }
                is PlaybackNotice.Skipped ->
                    noticeStrings.skippedSong(notice.songName, reasonText(noticeStrings, notice.reason))
                is PlaybackNotice.SkippedMany -> noticeStrings.skippedSongs(notice.count)
                is PlaybackNotice.LoadFailed -> noticeStrings.loadFailedSkipped(notice.songName)
                is PlaybackNotice.LoadFailedStopped -> noticeStrings.loadFailedStopped
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            playerViewModel.clearNotice()
        }
    }

    // 会话失效横幅点击 → 现有登录流程（窄屏网页登录 / 宽屏扫码）。
    val onRelogin: () -> Unit = {
        if (isWideLayout) showQrRelogin = true else showWebLogin = true
    }
    if (showQrRelogin) QrLoginDialog(
        onLoginSuccess = { cookie ->
            com.takahashirinta.ncrust.auth.CookieManager.saveCookie(context, cookie)
            RetrofitClient.updateCookie(cookie)
            // 重新登录成功 → 会话回到 Valid，全局失效横幅消失。
            SessionMonitor.onLoginSucceeded(context)
            showQrRelogin = false
            cookieRefreshTrigger++
        },
        onGenericLogin = {
            showQrRelogin = false
            showWebLogin = true
        },
        onDismiss = { showQrRelogin = false }
    )

    val navStrings = LocalStrings.current
    val navItems = remember(navStrings) {
        listOf(
            GlassNavigationItem(icon = Icons.Rounded.Home, label = navStrings.tabHome),
            GlassNavigationItem(icon = Icons.Rounded.LibraryMusic, label = navStrings.tabLibrary),
            GlassNavigationItem(icon = Icons.Rounded.Search, label = navStrings.tabSearch),
            GlassNavigationItem(
                icon = Icons.Rounded.Person,
                label = navStrings.tabUser,
                badge = { UpdateNavDot() },
            ),
        )
    }
    val isDarkTheme = LocalNcrustIsDark.current
    val navPrimaryColor = MiuixTheme.colorScheme.primary
    val navUnselectedColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    val navIndicatorColor = navPrimaryColor.copy(alpha = if (isDarkTheme) 0.18f else 0.12f)
    val navIndicatorPressedColor = navPrimaryColor.copy(alpha = if (isDarkTheme) 0.30f else 0.20f)

    // 选项卡横向翻页：档位只影响点击后翻页，手指拖动和松手惯性由 Pager 负责。
    val tabPagerState = rememberPagerState(initialPage = selectedTab) { navItems.size }
    val onNavSelected: (Int) -> Unit = { tab ->
        selectedTab = tab
        coroutineScope.launch { tabPagerState.animateScrollToPage(tab, animationSpec = motion.tween(MotionTransition.PanelEnter)) }
        if (!isInMain) navController.popBackStack(NavRoutes.HOME, false)
    }
    LaunchedEffect(tabPagerState) {
        snapshotFlow { tabPagerState.currentPage }.collect { page ->
            if (page != selectedTab) selectedTab = page
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .onSizeChanged { rootHeightPx = it.height.toFloat() }
    ) {
        // PlayerCardOverlay 作为首子节点保持事件派发顺序；通过 zIndex(PlayerOverlay) 叠在内容和宽屏侧栏之上。
        Box(modifier = Modifier.fillMaxSize().zIndex(NcrustZIndex.PlayerOverlay)) {
        PlayerCardOverlay(
            song = currentSong,
            isPlaying = isPlaying,
            progress = progress,
            collapsedOffsetY = collapsedOffsetY,
            screenHeightPx = contentHeightPx,
            totalDragDistancePx = totalDragDistancePx,
            playbackQueue = playbackQueue,
            currentQueueIndex = currentQueueIndex,
            playMode = playMode,
            onPlayPause = { cancelQueueLoads(); playerViewModel.togglePlayPause() },
            onDismiss = { collapseCard() },
            onPlayPrevious = { navigateQueue(forward = false) },
            onPlayNext = { navigateQueue(forward = true) },
            onSkipCurrent = currentSong?.id?.let { songId ->
                {
                    val session = PlaybackStateManager.latestSession?.let(PlaybackService::sessionForNavigation)
                    if (currentSong?.id == songId && session?.queue?.getOrNull(session.queueIndex)?.id == songId) {
                        navigateQueue(forward = true, skipCurrent = true)
                    }
                }
            },
            onFmDislike = currentSong?.id?.takeIf { it == confirmedSongId && canSendFmDislike(it) }
                ?.let { songId -> { dislikeFmSong(songId) } },
            fmDislikePending = pendingFmDislike != null,
            onRemoveFromQueue = { removeFromQueue(it) },
            onPlayFromQueue = { cancelQueueLoads(); playFromQueue(it) },
            onMoveInQueue = ::moveInQueue,
            onTogglePlayMode = onTogglePlayMode,
            onPlayNothing = {
                loadForQueue(load = {
                    ContentCache.homeDailySongs?.takeIf { it.isNotEmpty() } ?: PlaylistApi.getDailyRecommendSongs()
                }) { replaceQueueAndPlay(it) }
            },
            onClearQueue = {
                // 显式清空: 停播 + 回到暂无播放态。进程重建保留队列是特性(接着听),
                // 想清空时用户有明确入口, 不做隐式自动清空(打断连续收听习惯)。
                cancelQueueLoads()
                playbackQueue = emptyList()
                currentQueueIndex = -1
                currentSong = null
                fmMode = false
                fmFeedbackIds = emptySet()
                shuffledIndices = emptyList()
                shuffledPosition = 0
                preparedRound = null
                playerViewModel.stopService()
                collapseCard()
            },
            onSongInfoClick = {
                // 全屏播放器点歌名: 上拉"转到歌手/转到专辑"菜单(复用长按菜单 sheet)
                currentSong?.let { menuSong = it; menuSongActions = emptyList() }
            },
            onSavePlaylist = {
                if (PlaylistManager.enabled.value && playbackQueue.isNotEmpty())
                    PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.CREATE, playbackQueue.map { it.id }))
                else Toast.makeText(context, playlistStrings.playlists.experimentalDescription, Toast.LENGTH_LONG).show()
            },
        )
        } // end PlayerCardOverlay wrapper

        // 宽屏悬浮玻璃侧栏：置于 pageBackdrop 之外、PlayerCardOverlay 之下。
        if (isWideLayout && !pageCovered) {
            GlassNavigationRail(
                items = navItems,
                selectedIndex = selectedTab,
                onSelect = onNavSelected,
                backdrop = pageBackdrop,
                state = wideNavRailState,
                expandedWidth = NcrustSize.NavRailExpandedWidth,
                selectedColor = navPrimaryColor,
                unselectedColor = navUnselectedColor,
                indicatorColor = navIndicatorColor,
                indicatorPressedColor = navIndicatorPressedColor,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(NcrustZIndex.Navigation),
            )
        }

        // 全屏播放器完全遮住页面时，不再绘制下面的页面或采集其玻璃背景。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (progress.value >= 1f) 0f else 1f }
                .then(if (pageBackdrop != null && !pageCovered) Modifier.layerBackdrop(pageBackdrop) else Modifier)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 宽屏下在 layout 阶段随 GlassNavigationRailState.progress 平移内容区，零重组。
                    .layout { measurable, constraints ->
                        val startShift = if (isWideLayout) {
                            (railReservedWidthPx * wideNavRailState.progress).roundToInt()
                        } else {
                            0
                        }
                        val targetWidth = (constraints.maxWidth - startShift).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = targetWidth, maxWidth = targetWidth),
                        )
                        layout(constraints.maxWidth, placeable.height) {
                            placeable.place(startShift, 0)
                        }
                    }
            ) {
                // 主 tab 屏一直挂载（下层）：以前用 if(isInMain) 条件挂载，导航返回时
                // tab 屏瞬间 mount + LaunchedEffect 立即触发，撞在 nav slide 动画的第一帧
                // → 主线程 gg，返回感觉卡。现在 tab 屏永远存在，nav 详情页通过 opaque bg
                // 从上层覆盖它，返回时 nav 只需 slide 详情页出去，tab 屏本来就在下面可见。
                // 副作用：NavGraph 空 HOME destination 内容为空且不占布局，pointer 天然穿透。
                Box(modifier = Modifier.fillMaxSize()) {
                    // 横向翻页承载四个 tab（issue #35）：内容按页号挂载（不再按 selectedTab 换
                    // 分支），页的存活语义与原 when 等价——离屏页在 settle 后卸载，rememberSaveable
                    // 照常恢复各屏自己的滚动位置。
                    HorizontalPager(state = tabPagerState, modifier = Modifier.fillMaxSize()) { page ->
                        SongArtworkVisibility(isVisible = {
                            navController.currentBackStackEntry?.destination?.route == NavRoutes.HOME &&
                                tabPagerState.currentPage == page && tabPagerState.settledPage == page
                        }) {
                        when (page) {
                        0 -> HomeScreen(
                            onSongClick = { playSongItem(it) },
                            onRelogin = onRelogin,
                            onPlaylistClick = { playlistId ->
                                navController.navigate(NavRoutes.playlist(playlistId))
                            },
                            onPlayPlaylist = { loadPlaylistAndPlay(it) },
                            onPlayDailyAll = { songs ->
                                // 直接替换队列并从头播放。
                                // 旧实现循环 addToQueue → 每次都把 currentQueueIndex 推到队尾，
                                // 而 playSong 播的是 songs[0]，两者错位，导致下一首回绕 0 → 永远回放首曲。
                                replaceQueueAndPlay(songs)
                            },
                            onSongInsertNext = { insertNext(it) },
                            onSongAppendToQueue = { appendToQueue(it) },
                            onShowSongMenu = { song, actions -> menuSong = song; menuSongActions = actions },
                            onShowPlaylistMenu = { target -> menuPlaylist = target; menuPlaylistActions = emptyList() },
                            onPlayFm = { startFm() },
                            refreshTrigger = cookieRefreshTrigger,
                        )

                        1 -> LibraryScreen(
                            onSongClick = { playSongItem(it) },
                            onRelogin = onRelogin,
                            onAlbumClick = { albumId -> navController.navigate(NavRoutes.album(albumId)) },
                            onPlayAlbum = { albumId ->
                                val albumSongs = LibraryManager.getSongsByAlbumId(context, albumId)
                                loadForQueue(load = { albumSongs.ifEmpty { loadAlbumSongs(albumId) } }) { songs ->
                                    pendingPlayAllSongs = songs.takeIf { it.isNotEmpty() }?.let { queueLoadStamp() to it }
                                }
                            },
                            onPlaylistClick = { pl ->
                                navController.navigate(NavRoutes.playlist(pl.id, pl.name, pl.coverImgUrl))
                            },
                            onPlayPlaylist = { loadPlaylistAndPlay(it) },
                            onSongInsertNext = { insertNext(it) },
                            onSongAppendToQueue = { appendToQueue(it) },
                            // 「单曲」整列播放：用现成的批量队列函数，playbackQueue[currentQueueIndex]
                            // 不变量由它们自己维护，这里不重造队列逻辑。
                            onPlayAllSongs = { replaceQueueAndPlay(it) },
                            onInsertAllSongsNext = { insertAllNext(it) },
                            onAppendAllSongs = { appendAllToQueue(it) },
                            onShowSongMenu = { song, actions -> menuSong = song; menuSongActions = actions },
                            onShowPlaylistMenu = { target, actions -> menuPlaylist = target; menuPlaylistActions = actions },
                            refreshTrigger = cookieRefreshTrigger
                        )

                        2 -> SearchScreen(
                            onSongClick = { playSongItem(it) },
                            onAlbumClick = { albumId -> navController.navigate(NavRoutes.album(albumId)) },
                            onArtistClick = { artistId -> navController.navigate(NavRoutes.artist(artistId)) },
                            onPlaylistClick = { target -> navController.navigate(NavRoutes.playlist(target.id, target.name, target.coverUrl.orEmpty())) },
                            onShowPlaylistMenu = { target -> menuPlaylist = target; menuPlaylistActions = emptyList() },
                            onInsertNext = { insertNext(it) },
                            onAppendToQueue = { appendToQueue(it) },
                            onShowSongMenu = { song, actions -> menuSong = song; menuSongActions = actions },
                            onAlbumBatch = { albumId, action ->
                                loadForQueue(load = { loadAlbumSongs(albumId) }) { applyBatch(it, action) }
                            },
                            onArtistBatch = { artistName, action ->
                                loadForQueue(load = {
                                    RetrofitClient.api.search(keyword = artistName, type = 1, limit = 30).result?.songs.orEmpty()
                                        .filter { it.artists?.any { a -> a.name == artistName } == true }
                                }) { applyBatch(it, action) }
                            },
                            themeIndex = themeIndex
                        )

                        3 -> UserScreen(
                            onOpenAbout = { showAbout = true },
                            onOpenUpdate = { showUpdate = true },
                            themeIndex = themeIndex,
                            onThemeChange = onThemeChange,
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            onShowWebLogin = { showWebLogin = true },
                            refreshTrigger = cookieRefreshTrigger,
                            onLanguageChange = onLanguageChange
                        )
                        }
                        }
                    }
                }

                // NavGraph 在 tab 屏之上（上层）：空 HOME destination 不遮挡 tab 屏，
                // 打开详情页时详情页 opaque bg 从上层盖住 tab 屏；返回时 slide 出去露出 tab 屏。
                MainNavGraph(
                    navController = navController,
                    onSongClick = { playSongItem(it) },
                    onReplaceAndPlay = { replaceQueueAndPlay(it) },
                    onPlayPlaylist = { songs, id -> playPlaylistFrom(songs, id) },
                    onInsertNext = { insertAllNext(it) },
                    onSongInsertNext = { insertNext(it) },
                    onSongAppendToQueue = { appendToQueue(it) },
                    onShowSongMenu = { song, actions -> menuSong = song; menuSongActions = actions },
                    startDestination = NavRoutes.HOME
                )
            }
        }

        pendingPlayAllSongs?.takeIf { it.first == queueLoadStamp() }?.let { (stamp, songs) ->
            PlayAllDialog(
                songCount = songs.size,
                onDismiss = { pendingPlayAllSongs = null },
                onReplaceAndPlay = {
                    pendingPlayAllSongs = null
                    if (stamp == queueLoadStamp()) replaceQueueAndPlay(songs)
                },
                onInsertNext = {
                    pendingPlayAllSongs = null
                    if (stamp == queueLoadStamp()) insertAllNext(songs)
                },
            )
        }

        // 窄屏悬浮玻璃底部导航栏：位于 PlayerCardOverlay 之上，随播放器展开平滑滑出屏外。
        if (!isWideLayout && !pageCovered) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(NcrustZIndex.PlayerOverlay + 1f)
                    .graphicsLayer {
                        translationY = navBarHideOffset * progress.value
                    }
                    .padding(horizontal = NcrustSize.NavBarHorizontalMargin)
            ) {
                GlassNavigationBar(
                    items = navItems,
                    selectedIndex = selectedTab,
                    onSelect = onNavSelected,
                    backdrop = pageBackdrop,
                    selectedColor = navPrimaryColor,
                    unselectedColor = navUnselectedColor,
                    indicatorColor = navIndicatorColor,
                    indicatorPressedColor = navIndicatorPressedColor,
                )
            }
        }

        menuSong?.let { song ->
            val menuStrings = LocalStrings.current
            val playlistManagement by PlaylistManager.enabled.collectAsState()
            Box(Modifier.fillMaxSize().zIndex(2f)) {
                SongMenuSheet(
                    song = song,
                    // 统一在这里追加"分享/转到歌手/转到专辑": 所有长按菜单(首页/歌单/
                    // 专辑/歌手/收藏/搜索)与全屏播放器点歌名自动获得入口, 各 Screen 无需感知。
                    actions = menuSongActions + (if (playlistManagement) listOf(
                        SongMenuAction(Icons.AutoMirrored.Filled.PlaylistAdd, menuStrings.playlists.add) {
                            PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.ADD, listOf(song.id)))
                        }
                    ) else emptyList()) + listOf(
                        SongMenuAction(Icons.Default.Share, menuStrings.actionShare) {
                            shareSong(song, menuStrings.shareChooserTitle)
                        },
                        SongMenuAction(Icons.Default.Person, menuStrings.actionGoToArtist) {
                            resolveAndNavigate(song, toArtist = true)
                        },
                        SongMenuAction(Icons.Default.LibraryMusic, menuStrings.actionGoToAlbum) {
                            resolveAndNavigate(song, toArtist = false)
                        },
                    ),
                    onDismiss = { menuSong = null }
                )
            }
        }

        menuPlaylist?.let { target ->
            val menuStrings = LocalStrings.current
            val playlistManagement by PlaylistManager.enabled.collectAsState()
            val playlistLibrary by PlaylistManager.library.collectAsState()
            // 收藏状态来自「我的歌单」列表；库页没读过时补读一次，读到前不给「取消收藏」。
            LaunchedEffect(target.id, playlistManagement) {
                if (playlistManagement && playlistLibrary == null) PlaylistManager.refreshLibrary()
            }
            val owned = playlistLibrary?.let { library ->
                library.collection.items.firstOrNull { it.id == target.id }?.isOwnedBy(library.ownerId)
            } == true
            val subscribed = PlaylistManager.subscriptionOf(playlistLibrary, target.id) == true
            Box(Modifier.fillMaxSize().zIndex(2f)) {
                PlaylistMenuSheet(
                    target = target,
                    actions = listOf(
                        SongMenuAction(Icons.Default.PlayArrow, menuStrings.playAllButton) {
                            loadPlaylistAndPlay(target.id)
                        },
                        SongMenuAction(Icons.AutoMirrored.Filled.PlaylistPlay, menuStrings.actionInsertNext) {
                            loadPlaylistAndPlay(target.id, BatchQueueAction.INSERT_NEXT)
                        },
                        SongMenuAction(Icons.AutoMirrored.Filled.QueueMusic, menuStrings.actionAppendToQueue) {
                            loadPlaylistAndPlay(target.id, BatchQueueAction.APPEND)
                        },
                    ) + (if (playlistManagement && !owned) listOf(
                        if (subscribed) SongMenuAction(Icons.Default.LibraryAddCheck, menuStrings.playlists.unsubscribe) {
                            PlaylistManager.perform(PlaylistPanelRequest(PlaylistPanelMode.UNSUBSCRIBE, playlistId = target.id))
                        } else SongMenuAction(Icons.Default.LibraryAdd, menuStrings.playlists.subscribe) {
                            PlaylistManager.perform(PlaylistPanelRequest(PlaylistPanelMode.SUBSCRIBE, playlistId = target.id))
                        }
                    ) else emptyList()) + menuPlaylistActions,
                    onDismiss = { menuPlaylist = null }
                )
            }
        }

        // 全屏播放器展开时拦截系统返回：先收起播放器而不是直接退出应用。
        // 播放器是独立 overlay 层不在 NavHost 里，必须自己处理 back（此前侧滑会穿透到
        // Activity 根部直接把 app finish 掉）。放在 NavHost 之后组合，OnBackPressedDispatcher
        // 按注册逆序回调，保证它比 Navigation 的 BackHandler 更优先命中。
        //
        PlayerBackHandler(progress) { collapseCard() }
        Box(Modifier.fillMaxSize().zIndex(NcrustZIndex.Notice)) {
            PlaylistManagementOverlay(onDeleted = { id ->
                val entry = navController.currentBackStackEntry
                if (entry?.destination?.route == NavRoutes.PLAYLIST && entry.arguments?.getLong("playlistId") == id)
                    navController.popBackStack()
            }) { id ->
                PlaylistManager.close()
                navController.navigate(NavRoutes.playlist(id))
            }
            PlaylistNoticeHost(
                onOpen = { id -> navController.navigate(NavRoutes.playlist(id)) },
                onDeleted = { id ->
                    val entry = navController.currentBackStackEntry
                    if (entry?.destination?.route == NavRoutes.PLAYLIST && entry.arguments?.getLong("playlistId") == id)
                        navController.popBackStack()
                },
                // 叠在迷你播放条与底栏之上；BottomOverlayInsetDp 已包含系统底栏。
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = BottomOverlayInsetDp - NcrustSpacing.Xs)
            )
        }

        // 关于 / 更新 / WebView 登录作为覆盖层挂在主树之上，避免早退卸载 NavHost、Pager 与播放器状态。
        if (showAbout) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(NcrustZIndex.GlobalOverlay)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                AboutScreen(
                    onBack = { showAbout = false },
                    onOpenUpdate = { showUpdate = true }
                )
            }
        }
        if (showUpdate) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(NcrustZIndex.GlobalOverlay + 1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                UpdatePageOverlay(onClose = { showUpdate = false })
            }
        }
        if (showWebLogin) {
            BackHandler { showWebLogin = false }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(NcrustZIndex.GlobalOverlay + 2f)
                    .background(Color.White)
            ) {
                AndroidView(
                    factory = { ctx ->
                        android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            android.webkit.CookieManager.getInstance()
                                .setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : android.webkit.WebViewClient() {
                                override fun onPageFinished(
                                    view: android.webkit.WebView, url: String
                                ) {
                                    val cookie = android.webkit.CookieManager.getInstance()
                                        .getCookie(url)
                                    // 只认非空的 MUSIC_U：会话失效时网页会把它置空（`MUSIC_U=`），
                                    // 子串匹配会把空值当成登录成功，登录层一打开就关掉。
                                    val musicU = cookie?.split(';')
                                        ?.map { it.trim() }
                                        ?.lastOrNull { it.startsWith("MUSIC_U=") }
                                        ?.removePrefix("MUSIC_U=")
                                    if (cookie != null && !musicU.isNullOrEmpty()) {
                                        com.takahashirinta.ncrust.auth.CookieManager
                                            .saveCookie(ctx, cookie)
                                        RetrofitClient.updateCookie(cookie)
                                        // 重新登录成功 → 会话回到 Valid，全局失效横幅消失。
                                        SessionMonitor.onLoginSucceeded(ctx)
                                        showWebLogin = false
                                        cookieRefreshTrigger++
                                    }
                                }
                            }
                            // removeAllCookies 是异步的：等它清完再加载，否则首个 onPageFinished
                            // 可能读到上一次（已失效）的 MUSIC_U，直接「登录成功」。
                            android.webkit.CookieManager.getInstance().removeAllCookies {
                                loadUrl("https://music.163.com/#/login")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                TopScrimIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = LocalStrings.current.close,
                    onClick = { showWebLogin = false },
                    alignment = Alignment.TopEnd
                )
            }
        }
    }
    }
}

/**
 * 全屏播放器展开时拦截返回键。
 *
 * enabled 必须走 derivedStateOf：直接写 `progress.value > 0.01f` 就是在组合阶段读 progress，
 * 展开/收起动画每一帧都会重组整个 MainScreen（实测展开时 Compose:recompose 119 次/65ms）。
 * 而且这个读取必须待在**本函数**里：放在 MainScreen 作用域，布尔值每翻转一次（展开、收起各一次）
 * 仍会让整个 MainScreen 连同 NavHost、当前页面与列表项一起重组——Xperia 10 VII 上实测是展开/收起
 * 起始那一帧 21~33ms 的卡顿（Perfetto + runtime-tracing，2026-10-15）。挪进这里后翻转只重组本节点。
 * 组合位置不变，OnBackPressedDispatcher 的注册顺序也不变。
 */
@Composable
private fun PlayerBackHandler(progress: Animatable<Float, AnimationVector1D>, onCollapse: () -> Unit) {
    val backEnabled by remember { derivedStateOf { progress.value > 0.01f } }
    BackHandler(enabled = backEnabled, onBack = onCollapse)
}
