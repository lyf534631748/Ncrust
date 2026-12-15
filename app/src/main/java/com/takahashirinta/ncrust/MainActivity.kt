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
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumItem
import com.takahashirinta.ncrust.network.model.ArtistItem
import com.takahashirinta.ncrust.player.PlaybackQueueLogic
import com.takahashirinta.ncrust.player.PlaybackRetryPolicy
import com.takahashirinta.ncrust.player.PlaybackStateManager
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
import com.takahashirinta.ncrust.ui.navigation.MainNavGraph
import com.takahashirinta.ncrust.ui.navigation.NavRoutes
import com.takahashirinta.ncrust.ui.player.PlayerCardOverlay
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
    var currentSong by remember { mutableStateOf<SongItem?>(null) }
    val vmCurrentSongId by playerViewModel.currentSongId.collectAsState()
    val context = LocalContext.current
    val playlistStrings by rememberUpdatedState(LocalStrings.current)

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

    var menuSong by remember { mutableStateOf<SongItem?>(null) }
    var menuSongActions by remember { mutableStateOf<List<SongMenuAction>>(emptyList()) }
    // 播放列表长按操作表：各页只给本页特有的动作（编辑、删除、多选），播放 / 队列 / 收藏在这里统一追加。
    var menuPlaylist by remember { mutableStateOf<PlaylistMenuTarget?>(null) }
    var menuPlaylistActions by remember { mutableStateOf<List<SongMenuAction>>(emptyList()) }

    var playbackQueue by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var currentQueueIndex by remember { mutableIntStateOf(-1) }
    var songTransitioned by remember { mutableStateOf(false) }
    // 本次过渡是不是 ExoPlayer 自然衔接（AUTO）。手动 setMediaItem / 系统媒体控件与车机
    // 经 media3 会话 seek 过来的过渡不是 AUTO，那时应用队列本身没有推进，索引只能按
    // 身份回查，不能拿"模式推断的下一首"兜底。
    var transitionIsAuto by remember { mutableStateOf(false) }
    // 续播(launchInfinity)在途时当前歌刚好播完：起播意图先记下来，由在途任务完成后起播。
    // 声明必须早于 playFromQueue——它在 playFromQueue 里被清掉（用户点歌优先于续播）。
    val infinityNeedsPlay = remember { mutableStateOf(false) }
    var pendingPlayAllSongs by remember { mutableStateOf<List<SongItem>?>(null) }
    var playMode by remember { mutableIntStateOf(0) }
    var shuffledIndices by remember { mutableStateOf<List<Int>>(emptyList()) }
    var shuffledPosition by remember { mutableIntStateOf(0) }
    var pendingShuffledIndices by remember { mutableStateOf<List<Int>>(emptyList()) }
    var consecutiveUnplayable by remember { mutableIntStateOf(0) }
    LaunchedEffect(isPlaying) { if (isPlaying) consecutiveUnplayable = 0 }
    // FM 电台入口(true) 与 相似无限播放模式(false) 共用 INFINITY 播放模式,
    // 但续播数据源不同: FM 继续拉私人 FM 流, 相似无限拉相似歌曲。
    var fmMode by remember { mutableStateOf(false) }

    fun songParams(s: SongItem) = Triple(
        s.name,
        s.artists?.joinToString("/") { it.name } ?: "",
        s.album?.picUrl ?: ""
    )

    fun generateShuffledIndices() {
        pendingShuffledIndices = emptyList()
        if (playbackQueue.isEmpty()) return
        val current = currentQueueIndex.coerceIn(0, playbackQueue.size - 1)
        val allIndices = playbackQueue.indices.filter { it != current }.shuffled()
        shuffledIndices = listOf(current) + allIndices
        shuffledPosition = 0
    }

    fun nextQueueIndex(index: Int = currentQueueIndex): Int {
        if (playMode == QueueModes.SHUFFLE && shuffledIndices.isNotEmpty() && shuffledPosition >= shuffledIndices.lastIndex) {
            if (pendingShuffledIndices.isEmpty()) pendingShuffledIndices = PlaybackQueueLogic.newShuffleRound(playbackQueue.size, index)
            return pendingShuffledIndices.firstOrNull() ?: -1
        }
        return PlaybackQueueLogic.nextIndex(playbackQueue, index, playMode, shuffledIndices, shuffledPosition)
    }
    fun consumeShuffleRound(): Int {
        val round = pendingShuffledIndices.ifEmpty { PlaybackQueueLogic.newShuffleRound(playbackQueue.size, currentQueueIndex) }
        shuffledIndices = round
        shuffledPosition = 0
        pendingShuffledIndices = emptyList()
        return round.firstOrNull() ?: -1
    }

    // 把整个播放会话作为一个块原子落盘：队列、索引、播放模式、FM 标记、乱序序列
    // 同写同读。任何一处变更都调用它，进程被杀重启后整体恢复，不再各字段发散。
    fun persistSession() {
        PlaybackStateManager.saveSession(
            context,
            PlaybackStateManager.PlaybackSession(
                queue = playbackQueue,
                queueIndex = currentQueueIndex,
                playMode = playMode,
                fmMode = fmMode,
                shuffledIndices = shuffledIndices,
                shuffledPosition = shuffledPosition
            )
        )
    }

    // 恢复整个播放会话。
    LaunchedEffect(Unit) {
        val session = PlaybackStateManager.getSession(context) ?: return@LaunchedEffect
        if (session.queue.isEmpty()) return@LaunchedEffect
        playbackQueue = session.queue.toMutableList()
        currentQueueIndex = session.queueIndex.coerceIn(0, playbackQueue.size - 1)
        playMode = session.playMode
        // FM 标记只在 INFINITY 模式下有意义，避免恢复出不一致的组合。
        fmMode = session.fmMode && session.playMode == QueueModes.INFINITY
        // 乱序序列只在仍适配当前队列时沿用，否则按当前索引重建。
        shuffledIndices = session.shuffledIndices.filter { it in playbackQueue.indices }
        shuffledPosition = session.shuffledPosition
            .coerceIn(0, (shuffledIndices.size - 1).coerceAtLeast(0))
        if (playMode == QueueModes.SHUFFLE && shuffledIndices.size != playbackQueue.size) {
            generateShuffledIndices()
        }
        // 与 ViewModel 已解析出的当前曲目对齐，消除「单曲字段」与「会话队列」分别写盘
        // 造成的错位：VM 曲目在队列里就对齐索引；VM 完全没有曲目才以会话队列回填。
        // VM 曲目不在队列（剪贴板载入等边界）时不覆盖，保留 VM 正在展示的曲目。
        val vmId = playerViewModel.currentSongId.value
        val idx = if (vmId != null) playbackQueue.indexOfFirst { it.id == vmId } else -1
        when {
            idx >= 0 -> {
                currentQueueIndex = idx
                currentSong = playbackQueue.getOrNull(idx)
            }
            vmId == null -> {
                val s = playbackQueue.getOrNull(currentQueueIndex)
                if (s != null) {
                    playerViewModel.syncCurrentSongFromSession(
                        s.id,
                        s.name,
                        s.artists?.joinToString("/") { it.name } ?: "",
                        s.album?.picUrl ?: ""
                    )
                    currentSong = s
                }
            }
        }
        persistSession()
    }

    // ViewModel 确认切歌后（URL fetch 完成、gapless 快速路径、系统/车机侧切歌），
    // 从队列中找到对应 SongItem 并更新 currentSong，保证 UI 与音频同步。
    //
    // 同时把 currentQueueIndex 拉回"正在响的那一首"——**队列索引只能以音频事实为准**：
    //  - playFromQueue 是乐观推进（先把索引指到用户点的那首，URL 还在异步取），若这窗口里
    //    ExoPlayer 自己完成了无缝衔接，乐观索引就会停在错位的一格上；
    //  - 系统媒体控件 / 车机走 media3 会话直接 seekToNextMediaItem，绕过了我们的队列推进，
    //    索引会一直停在上一首。
    // 索引错位后，"下一首/预载谁"全都从错位的位置开始算，听感就是"点的歌和实际播的不是
    // 同一首""播了不该播的歌"（issue #32）。对不上队列（车机塞进来的队列外歌曲）时保持原状。
    LaunchedEffect(vmCurrentSongId) {
        val id = vmCurrentSongId ?: return@LaunchedEffect
        val mapped = playbackQueue.indexOfFirst { it.id == id }
        if (mapped >= 0 && mapped != currentQueueIndex) {
            Log.d("MainScreen", "queue index realigned to playing song: $currentQueueIndex -> $mapped id=$id")
            currentQueueIndex = mapped
            if (playMode == QueueModes.SHUFFLE) {
                shuffledPosition = PlaybackQueueLogic.realignShuffledPosition(
                    shuffledIndices, mapped, shuffledPosition
                )
            }
            persistSession()
        }
        if (currentSong?.id == id) return@LaunchedEffect
        val found = playbackQueue.firstOrNull { it.id == id }
        if (found != null) currentSong = found
    }

    fun removeFromQueue(index: Int) {
        // 删当前歌之前的项时必须按歌曲身份重新定位当前索引：只 clamp 索引的话它会
        // 一格一格指向"当前歌的后一首"，不变量当场破坏（spec/fixtures/queue 的 remove 规格）。
        val next = PlaybackQueueLogic.removeAt(playbackQueue, currentQueueIndex, index)
        playbackQueue = next.queue
        currentQueueIndex = next.currentIndex
        Log.d("MainScreen", "removeFromQueue $index -> index=${next.currentIndex} size=${next.queue.size}")
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    // 队列拖拽排序：移动后修正 currentQueueIndex（当前播放项跟随其歌曲移动）。
    fun moveInQueue(from: Int, to: Int) {
        if (from !in playbackQueue.indices || to !in playbackQueue.indices || from == to) return
        val item = playbackQueue[from]
        val newQueue = playbackQueue.toMutableList().apply { removeAt(from); add(to, item) }
        // 当前播放项的索引修正：歌曲本身移动了，索引跟随歌曲。
        currentQueueIndex = when {
            from == currentQueueIndex -> to
            from < currentQueueIndex && to >= currentQueueIndex -> currentQueueIndex - 1
            from > currentQueueIndex && to <= currentQueueIndex -> currentQueueIndex + 1
            else -> currentQueueIndex
        }
        playbackQueue = newQueue
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun playFromQueue(index: Int) {
        if (index in playbackQueue.indices) {
            currentQueueIndex = index
            val song = playbackQueue[index]
            val (title, artist, artwork) = songParams(song)
            Log.d("MainScreen", "playFromQueue index=$index songId=${song.id} mode=$playMode")
            // 明确指定要播的歌优先于"续播起播"意图：别让在途的 FM 续播把它顶掉。
            infinityNeedsPlay.value = false
            playerViewModel.playSong(
                song.id,
                title = title,
                artist = artist,
                artworkUrl = artwork,
                privilege = song.privilege
            )
            persistSession()

            // Immediately preload the next song so ExoPlayer has maximum time to buffer it.
            val nextIdx = nextQueueIndex(index)
            val nextSong = playbackQueue.getOrNull(nextIdx)
            if (nextSong != null) {
                val (nTitle, nArtist, nArtwork) = songParams(nextSong)
                playerViewModel.preloadNextSong(
                    nextSong.id, nTitle, nArtist, nArtwork,
                    allowCurrent = playMode == QueueModes.SINGLE,
                    privilege = nextSong.privilege
                )
            }
        }
    }

    // ---------- Infinity 无限播放（FM 电台, 作为播放模式之一 INFINITY） ----------
    val infinityJob = remember { mutableStateOf<Job?>(null) }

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
        if (infinityJob.value?.isActive == true) {
            // 歌已经播完、续播却还在网络里：这次的起播意图不能丢，否则停在队尾不动，
            // 再点播放键也不会恢复（ExoPlayer 的 play() 对已结束的播放器无效）。
            if (startPlaying) infinityNeedsPlay.value = true
            Log.d("MainScreen", "infinity in flight, pendingPlay=$startPlaying")
            return
        }
        val seed = playbackQueue.getOrNull(currentQueueIndex) ?: return
        val existingIds = playbackQueue.map { it.id }.toSet()
        val fromFm = fmMode
        infinityJob.value = coroutineScope.launch(Dispatchers.IO) {
            val primary = if (fromFm) {
                // 私人 FM 流: 一次只返回一小批, 队尾再拉一次即无限续播电台。
                runCatching { PlaylistApi.getPersonalFm() }.getOrDefault(emptyList())
            } else {
                // 相似歌曲（以当前歌为种子），听着听着往相似方向延伸。
                runCatching { PlaylistApi.getSimilarSongs(seed.id) }.getOrDefault(emptyList())
            }.filter { it.id !in existingIds }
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
            withContext(Dispatchers.Main) {
                playbackQueue = playbackQueue + continuation
                val startIdx = playbackQueue.size - continuation.size
                if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
                // 在途期间当前歌播完了（playNext 走到队尾）→ 这次必须真正起播。
                val shouldPlay = startPlaying || infinityNeedsPlay.value
                infinityNeedsPlay.value = false
                Log.d(
                    "MainScreen",
                    "infinity appended ${continuation.size} songs at $startIdx, startPlaying=$shouldPlay"
                )
                if (shouldPlay) {
                    // playFromQueue 内部已按模式预载下一首
                    playFromQueue(startIdx)
                } else {
                    // 预载窗口内追加：预载续播首曲本身，接上当前歌的无缝交接
                    playbackQueue.getOrNull(startIdx)?.let { next ->
                        val (t, a, w) = songParams(next)
                        playerViewModel.preloadNextSong(next.id, t, a, w, privilege = next.privilege)
                    }
                    persistSession()
                }
            }
        }
    }

    /**
     * 手动 / 自然结束的「下一首」。模式判定已抽到 [PlaybackQueueLogic.stepNext]——后台兜底
     * （PlaybackService 在没有界面时自己推进）用的是同一个函数，两条路径不会各算一套。
     */
    fun playNext(natural: Boolean = false) {
        if (playbackQueue.isEmpty()) return
        val step = PlaybackQueueLogic.stepNext(
            playbackQueue, currentQueueIndex, playMode, shuffledIndices, shuffledPosition, natural
        )
        Log.d("MainScreen", "playNext natural=$natural mode=$playMode index=$currentQueueIndex step=$step")
        when (step) {
            is PlaybackQueueLogic.Step.Play -> {
                if (step.shuffledPosition >= 0) shuffledPosition = step.shuffledPosition
                playFromQueue(step.index)
            }
            // 乱序一轮播完后按"下一首": 生成**全新**乱序并播新序列首曲。
            // 旧实现把当前曲固定为下一项(shuffledIndices[0]=current),
            // 队列尾按下一首=重播当前曲, 观感就是"单曲循环/进度跳回开头"。
            PlaybackQueueLogic.Step.NewShuffleRound -> playFromQueue(consumeShuffleRound())
            PlaybackQueueLogic.Step.Repeat -> playFromQueue(currentQueueIndex)
            // LINE 到队尾：保留真实末曲与索引，暂停后可显式重播。
            PlaybackQueueLogic.Step.Stop -> {
                persistSession()
                playerViewModel.pausePlayback()
            }
            // INFINITY 到队尾：FM 电台式相似歌曲续播。
            PlaybackQueueLogic.Step.Continue -> launchInfinity()
            PlaybackQueueLogic.Step.Restart,
            PlaybackQueueLogic.Step.None -> Unit
        }
    }

    fun playPrevious() {
        if (playbackQueue.isEmpty()) return
        val step = PlaybackQueueLogic.stepPrevious(
            playbackQueue, currentQueueIndex, playMode, shuffledIndices, shuffledPosition
        )
        Log.d("MainScreen", "playPrevious mode=$playMode index=$currentQueueIndex step=$step")
        when (step) {
            is PlaybackQueueLogic.Step.Play -> {
                if (step.shuffledPosition >= 0) shuffledPosition = step.shuffledPosition
                playFromQueue(step.index)
            }
            // SINGLE 的上一首 = 回到本曲开头，不重新取链（旧实现即 seekTo(0)）。
            PlaybackQueueLogic.Step.Restart -> playerViewModel.seekTo(0)
            else -> Unit
        }
    }

    // 设置播放器回调。
    LaunchedEffect(Unit) {
        playerViewModel.setOnSongPreviousCallback { playPrevious() }
        // 与上一首一样直接推进，后台通知栏操作不等待 Compose 重组后运行 Effect。
        playerViewModel.setOnSongNextCallback { playNext() }
        // 自然结束同样不能经 LaunchedEffect：窗口 stopped（后台/锁屏）时 Compose 不再出帧，
        // Effect 不会被消费，歌播完就停在那里（issue #36 真机日志实证：STATE_ENDED 打出来了，
        // 但 songEnded -> playNext 要等窗口重新可见后 50ms 才补打）。这里与手动切歌一致直接推进。
        playerViewModel.setOnSongEndedCallback {
            // #29 的关键观测点：ExoPlayer 走到末尾的 STATE_ENDED 是否真到了 UI 层。
            // 队列推进逻辑长在 MainScreen 里，Activity 被回收（组合已销毁）时这条日志不会出现，
            // 而音频还在后台播——真机上"播完没下一首"要先用这条日志区分这两种情形。
            Log.d(
                "MainScreen",
                "songEnded -> playNext queue=${playbackQueue.size} index=$currentQueueIndex mode=$playMode"
            )
            if (playbackQueue.isNotEmpty()) playNext(natural = true)
        }
        playerViewModel.setOnSongTransitionedCallback { auto ->
            transitionIsAuto = auto
            songTransitioned = true
        }
        playerViewModel.setOnUnplayableCallback {
            consecutiveUnplayable++
            val maxAutoSkips = minOf(
                playbackQueue.size.coerceAtLeast(1),
                PlaybackRetryPolicy.MAX_CONSECUTIVE_AUTO_SKIPS
            )
            if (consecutiveUnplayable >= maxAutoSkips) {
                playerViewModel.notifyLoadStopped()
                playerViewModel.pausePlayback()
            } else {
                playNext()
            }
        }
    }

    // 无缝播放：当进入当前歌曲的最后 60 秒时，预取下一首的 URL 并加入 ExoPlayer 队列。
    // NOTE: resetPreloadFlag() is intentionally NOT called here. Calling it resets the StateFlow
    // to false, which lets the 250ms progress ticker re-set it to true immediately, causing
    // preloadNextSong to be called every 250ms (each call cancelling the previous). The flag is
    // cleared naturally by playSong() and onSongTransitioned.
    LaunchedEffect(Unit) {
        playerViewModel.needsPreload.collect { needs ->
            if (!needs) return@collect
            // 下一首由 PlaybackQueueLogic.nextIndex 统一决定（与"点队列切歌/自然衔接后"同一决策），
            // 免得三处各抄一份 when(playMode) 悄悄分叉。契约：-1 = 按当前模式没有下一首，
            // 尤其 CYCLE 的单曲队列不能预载自身（[A,A] 自动衔接 = 假单曲循环）。
            val nextIdx = nextQueueIndex()
            val nextSong = playbackQueue.getOrNull(nextIdx)
            if (nextSong != null) {
                val (title, artist, artwork) = songParams(nextSong)
                // 单曲循环模式: 预载自身是实现无缝单曲循环的手段, 显式放行
                playerViewModel.preloadNextSong(
                    nextSong.id, title, artist, artwork,
                    allowCurrent = playMode == QueueModes.SINGLE,
                    privilege = nextSong.privilege
                )
            } else if (playMode == QueueModes.INFINITY &&
                currentQueueIndex >= playbackQueue.size - 1 && playbackQueue.isNotEmpty()
            ) {
                // 队列尾 + Infinity: 提前拉相似歌追加, 追加完成时才来得及无缝预载——
                // 等到自然播完才发起, 相似接口的网络往返会让衔接出现空档。
                // startPlaying=false: 只追加+预载，当前歌照常播完（旧实现在这里就把歌掐了）。
                launchInfinity(startPlaying = false)
            }
        }
    }

    // 无缝播放：ExoPlayer 自动切换曲目后，同步队列索引和歌词。
    LaunchedEffect(songTransitioned) {
        if (!songTransitioned) return@LaunchedEffect
        songTransitioned = false
        if (playbackQueue.isEmpty()) return@LaunchedEffect

        // 1) 播放模式决定"下一个该是谁"，作为兜底索引。
        var fallbackShufflePos = shuffledPosition
        val fallbackIndex = when (playMode) {
            QueueModes.SINGLE -> currentQueueIndex
            QueueModes.SHUFFLE -> {
                if (shuffledPosition < shuffledIndices.size - 1) {
                    fallbackShufflePos = shuffledPosition + 1
                    shuffledIndices.getOrElse(fallbackShufflePos) { 0 }
                } else {
                    if (transitionIsAuto) {
                        fallbackShufflePos = 0
                        consumeShuffleRound()
                    } else currentQueueIndex
                }
            }
            // 顺序线性: 队尾没有预载(见 needsPreload 分支), 正常不会走到这里;
            // 万一有竞态残留, 停在队尾而不是回绕队首。
            QueueModes.LINE ->
                if (currentQueueIndex < playbackQueue.size - 1) currentQueueIndex + 1
                else currentQueueIndex.coerceIn(0, playbackQueue.size - 1)
            QueueModes.INFINITY ->
                if (currentQueueIndex < playbackQueue.size - 1) currentQueueIndex + 1
                else if (playbackQueue.isNotEmpty()) 0 else currentQueueIndex
            else -> if (currentQueueIndex < playbackQueue.size - 1) currentQueueIndex + 1 else 0
        }

        // 2) 以播放器实际切到的 mediaId 为准回查队列（事实源），兜底才用模式推断。
        //    这样自然结束、错误降档重试、手动抢占都不会让 UI 与音频错位或双推进。
        val actualId = playerViewModel.currentSongId.value
        //    非自然衔接（手动 setMediaItem、系统媒体控件/车机经 media3 会话 seek 到别的项）
        //    时应用队列**没有**推进：能按身份对上就对齐，对不上（车机塞进来的队列外歌曲）
        //    绝不能拿"模式推断的下一首"顶上去——那等于凭空推进一格。
        if (!transitionIsAuto && (actualId == null || playbackQueue.none { it.id == actualId })) {
            Log.d(
                "MainScreen",
                "non-auto transition to id=$actualId not in queue, keep index=$currentQueueIndex"
            )
            return@LaunchedEffect
        }
        val nextIndex = PlaybackQueueLogic.resolveCurrentIndex(playbackQueue, actualId, fallbackIndex)
        shuffledPosition = if (playMode == QueueModes.SHUFFLE) {
            PlaybackQueueLogic.realignShuffledPosition(shuffledIndices, nextIndex, fallbackShufflePos)
        } else fallbackShufflePos
        Log.d(
            "MainScreen",
            "transition(auto=$transitionIsAuto) actualId=$actualId resolved=$nextIndex " +
                "fallback=$fallbackIndex mode=$playMode"
        )

        currentQueueIndex = nextIndex
        currentSong = playbackQueue.getOrNull(nextIndex)
        persistSession()
        currentSong?.id?.let { playerViewModel.fetchLyricsForSong(it) }

        // Immediately start preloading the song after this one.
        val nnIdx = nextQueueIndex(nextIndex)
        if (nnIdx < 0 && playMode == QueueModes.INFINITY && nextIndex >= playbackQueue.size - 1) {
            // 队尾 + Infinity：提前续播追加（同样只追加+预载，别把刚起播的这首掐掉）
            launchInfinity(startPlaying = false)
        }
        val songToPreload = playbackQueue.getOrNull(nnIdx)
        if (songToPreload != null) {
            val (pTitle, pArtist, pArtwork) = songParams(songToPreload)
            playerViewModel.preloadNextSong(
                songToPreload.id, pTitle, pArtist, pArtwork,
                allowCurrent = playMode == QueueModes.SINGLE,
                privilege = songToPreload.privilege
            )
        }
    }

    // 在 Splash 遮挡期间渲染一帧全展开状态，提前编译 PlayerCard 所有 graphicsLayer 的 GPU Shader。
    LaunchedEffect(Unit) {
        // Shader 预热：只跨过 expandedEnough 阈值(0.05f)让 graphicsLayer 编译 GPU shader，
        // 但不要 snapTo(1f)，那会让 LyricsView / QueueView / FullPlayerControls 全部 mount 再 unmount，
        // 在低端机上撞在 warmup 阶段是数十毫秒的 layout burst。0.06f 只让展开态视觉属性触发一次绘制。
        delay(50L)
        progress.snapTo(0.06f)
        delay(32L)
        progress.snapTo(0f)
    }

    // 歌曲结束后自动播放下一首的逻辑在 PlaybackService 回调里直接推进（见上方
    // setOnSongEndedCallback）：经 LaunchedEffect 会在窗口 stopped 时被挂起到回前台。

    fun expandCard() {
        coroutineScope.launch {
            progress.animateTo(1f, tween(400, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
        }
    }

    fun collapseCard() {
        coroutineScope.launch {
            progress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        }
    }

    fun playSongItem(song: SongItem) {
        consecutiveUnplayable = 0
        // 单曲直接播放 → 插到当前播放的下一首并立即播放（不再是"排到队尾"）。
        // 队列未在播放（空/无当前曲）时, 该曲作为唯一一首。
        val isQueued = playbackQueue.isNotEmpty() && currentQueueIndex in playbackQueue.indices
        if (!isQueued) {
            playbackQueue = listOf(song)
            currentQueueIndex = 0
            if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
            persistSession()
            playFromQueue(0)
            expandCard()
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
            persistSession()
        }
        val idx = playbackQueue.indexOfFirst { it.id == song.id }
        if (idx >= 0) playFromQueue(idx)
        expandCard()
    }

    fun insertNext(song: SongItem) {
        // 关键不变量：playbackQueue[currentQueueIndex] 必须始终等于当前正在播的歌。
        // 直接 .filter 会把当前歌之前的重复项也删掉，让 currentQueueIndex 指错下一项——
        // 于是"下一首"变成当前歌的后一首之后的项。所以先记录当前歌 id，过滤后重新定位。
        val currentId = playbackQueue.getOrNull(currentQueueIndex)?.id
        if (song.id == currentId) return  // 已在播的曲无需"下一首"到自己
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
        val filtered = playbackQueue.filter { it.id != song.id }
        playbackQueue = filtered + song
        currentQueueIndex = if (currentId != null)
            playbackQueue.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        else 0
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun replaceQueueAndPlay(songs: List<SongItem>) {
        if (songs.isEmpty()) return
        consecutiveUnplayable = 0
        fmMode = false
        playbackQueue = songs
        currentQueueIndex = 0
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        playFromQueue(0)
        expandCard()
    }

    fun playPlaylistFrom(songs: List<SongItem>, startId: Long) {
        val state = PlaybackQueueLogic.playlistStart(songs, startId)
        if (state.currentIndex < 0) return
        consecutiveUnplayable = 0
        fmMode = false
        infinityJob.value?.cancel()
        infinityNeedsPlay.value = false
        if (playMode == QueueModes.INFINITY) playMode = QueueModes.CYCLE
        playbackQueue = state.queue
        currentQueueIndex = state.currentIndex
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        playFromQueue(state.currentIndex)
        expandCard()
    }

    /**
     * 主页「我的电台」入口: 进入真正的私人 FM(INFINITY 播放模式)。
     * 主数据源是网易私人 FM 流(getPersonalFm), 失败时兜底每日推荐,
     * 保证入口点下去一定有歌。之后靠 INFINITY 的队尾续播机制继续拉 FM 流无限延伸。
     */
    fun startFm() {
        playMode = QueueModes.INFINITY
        coroutineScope.launch(Dispatchers.IO) {
            val fm = runCatching { PlaylistApi.getPersonalFm() }.getOrDefault(emptyList())
            val songs = if (fm.isNotEmpty()) fm
                else runCatching { PlaylistApi.getDailyRecommendSongs() }.getOrDefault(emptyList())
            if (songs.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    replaceQueueAndPlay(songs)
                    // replaceQueueAndPlay 会清 fmMode, 电台标记须在其后置位。
                    fmMode = true
                    persistSession()
                    expandCard()
                }
            }
        }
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
        val ids = toInsert.map { it.id }.toSet()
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
        // 尾追加不动 currentQueueIndex 前面的项，无需修正索引。
        playbackQueue = playbackQueue + newSongs
        if (playMode == QueueModes.SHUFFLE) generateShuffledIndices()
        persistSession()
    }

    fun loadPlaylistAndPlay(playlistId: Long, action: BatchQueueAction = BatchQueueAction.PLAY_NOW) {
        val credential = RetrofitClient.getCookie().orEmpty()
        val epoch = RetrofitClient.sessionEpoch()
        coroutineScope.launch {
            try {
                val metadata = com.takahashirinta.ncrust.playlist.PlaylistReadApi(credential).snapshot(playlistId)
                val songs = PlaylistApi.getPlaylistDetail(playlistId, credential)
                if (epoch != RetrofitClient.sessionEpoch()) return@launch
                if (metadata.idsComplete && songs.map { it.id } == metadata.trackIds && songs.isNotEmpty()) {
                    when (action) {
                        BatchQueueAction.PLAY_NOW -> playPlaylistFrom(songs, songs.first().id)
                        BatchQueueAction.INSERT_NEXT -> insertAllNext(songs)
                        BatchQueueAction.APPEND -> appendAllToQueue(songs)
                    }
                } else Toast.makeText(context, playlistStrings.playlists.incomplete, Toast.LENGTH_SHORT).show()
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (epoch == RetrofitClient.sessionEpoch())
                    Toast.makeText(context, playlistStrings.playlists.network, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 切换播放模式：顺序循环 → 单曲 → 乱序 → 顺序线性 → 相似无限(FM)，循环。
    val onTogglePlayMode: () -> Unit = {
        fmMode = false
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
                        if (progress.value > 0.01f) collapseCard()
                        navController.navigate(NavRoutes.artist(artistId))
                    }
                    !toArtist && albumId != null -> {
                        if (progress.value > 0.01f) collapseCard()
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
        coroutineScope.launch(Dispatchers.IO) {
            // 163cn.tv 短链：HEAD 拿 302 Location 再解析；只对短链域名发起网络，
            // 其余 URL 一律由纯解析器校验 host/scheme，绝不把任意外部地址交给网络层。
            val resolved = if (NeteaseLinkParser.parseUrl(url) is NeteaseLink.ShortLink) {
                runCatching {
                    val client = okhttp3.OkHttpClient.Builder().followRedirects(false).build()
                    val resp = client.newCall(
                        okhttp3.Request.Builder().url(url).head().build()
                    ).execute()
                    resp.header("Location")
                }.getOrNull() ?: return@launch
            } else url

            when (val link = NeteaseLinkParser.parseUrl(resolved)) {
                is NeteaseLink.Album -> withContext(Dispatchers.Main) {
                    navController.navigate(NavRoutes.album(link.id))
                }
                is NeteaseLink.Playlist -> withContext(Dispatchers.Main) {
                    navController.navigate(NavRoutes.playlist(link.id))
                }
                is NeteaseLink.Artist -> withContext(Dispatchers.Main) {
                    navController.navigate(NavRoutes.artist(link.id))
                }
                is NeteaseLink.Song -> {
                    // 单曲: 载入播放器但不自动播放, 等用户按下播放键
                    val detail = runCatching {
                        PlaylistApi.getSongsByIds(listOf(link.id))
                    }.getOrDefault(emptyList()).firstOrNull() ?: return@launch
                    withContext(Dispatchers.Main) {
                        currentSong = detail
                        playbackQueue = listOf(detail)
                        currentQueueIndex = 0
                        shuffledIndices = emptyList()
                        // 整会话原子落盘（队列+索引+模式+FM+乱序），而非只写队列两字段。
                        persistSession()
                        val (t, a, w) = songParams(detail)
                        playerViewModel.prepareSongWithoutPlay(detail.id, t, a, w)
                    }
                }
                else -> {}
            }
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

    // 选项卡横向翻页（issue #35）。selectedTab 仍是唯一真源，Pager 负责手势与滑动动画。
    val tabPagerState = rememberPagerState(initialPage = selectedTab) { navItems.size }
    val onNavSelected: (Int) -> Unit = { tab ->
        selectedTab = tab
        coroutineScope.launch { tabPagerState.animateScrollToPage(tab) }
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
            onPlayPause = { playerViewModel.togglePlayPause() },
            onDismiss = { collapseCard() },
            onPlayPrevious = { playPrevious() },
            onPlayNext = { playNext() },
            onRemoveFromQueue = { removeFromQueue(it) },
            onPlayFromQueue = { playFromQueue(it) },
            onMoveInQueue = ::moveInQueue,
            onTogglePlayMode = onTogglePlayMode,
            onPlayNothing = {
                // 暂无播放 → 一键开始: 优先缓存里的每日推荐, 否则现拉
                coroutineScope.launch(Dispatchers.IO) {
                    val songs = ContentCache.homeDailySongs?.takeIf { it.isNotEmpty() }
                        ?: runCatching { PlaylistApi.getDailyRecommendSongs() }.getOrDefault(emptyList())
                    if (songs.isNotEmpty()) {
                        withContext(Dispatchers.Main) { replaceQueueAndPlay(songs) }
                    }
                }
            },
            onClearQueue = {
                // 显式清空: 停播 + 回到暂无播放态。进程重建保留队列是特性(接着听),
                // 想清空时用户有明确入口, 不做隐式自动清空(打断连续收听习惯)。
                playbackQueue = emptyList()
                currentQueueIndex = -1
                currentSong = null
                shuffledIndices = emptyList()
                shuffledPosition = 0
                playerViewModel.stopService()
                PlaybackStateManager.clearSession(context)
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
            onNavigateToUser = {
                selectedTab = 3
                coroutineScope.launch { tabPagerState.animateScrollToPage(3) }
                if (!isInMain) navController.popBackStack(NavRoutes.HOME, false)
                coroutineScope.launch {
                    progress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
                }
            }
        )
        } // end PlayerCardOverlay wrapper

        // 宽屏悬浮玻璃侧栏：置于 pageBackdrop 之外、PlayerCardOverlay 之下。
        if (isWideLayout) {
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

        // 页面内容区（edge-to-edge 铺满窗口，挂接 pageBackdrop 供顶部/底部玻璃栏与悬浮 MiniPlayer 采样）。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (pageBackdrop != null) Modifier.layerBackdrop(pageBackdrop) else Modifier)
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
                            // 主页「我的电台」入口: 之前一直没传, HomeScreen 的 FM 卡因此永不渲染
                            onPlayFm = { startFm() }
                        )

                        1 -> LibraryScreen(
                            onSongClick = { playSongItem(it) },
                            onRelogin = onRelogin,
                            onAlbumClick = { albumId -> navController.navigate(NavRoutes.album(albumId)) },
                            onPlayAlbum = { albumId ->
                                val albumSongs = LibraryManager.getSongsByAlbumId(context, albumId)
                                if (albumSongs.isNotEmpty()) {
                                    pendingPlayAllSongs = albumSongs
                                } else {
                                    // 云端收藏的专辑可能不在收藏单曲缓存里，兜底拉专辑详情播放
                                    coroutineScope.launch {
                                        try {
                                            val detail = RetrofitClient.api.getAlbumDetail(albumId)
                                            val songs = detail.songs?.map {
                                                SongItem(id = it.id, name = it.name, artists = it.artists, album = it.album, duration = it.getDurationMs())
                                            }
                                            if (!songs.isNullOrEmpty()) pendingPlayAllSongs = songs
                                        } catch (_: Exception) {}
                                    }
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
                                coroutineScope.launch {
                                    try {
                                        val response = RetrofitClient.api.getAlbumDetail(albumId)
                                        val songs = (response.songs ?: emptyList()).map { s ->
                                            SongItem(
                                                id = s.id,
                                                name = s.name,
                                                artists = s.artists,
                                                album = s.album,
                                                duration = s.getDurationMs()
                                            )
                                        }
                                        if (songs.isNotEmpty()) {
                                            when (action) {
                                                BatchQueueAction.PLAY_NOW -> replaceQueueAndPlay(songs)
                                                BatchQueueAction.INSERT_NEXT -> insertAllNext(songs)
                                                BatchQueueAction.APPEND -> appendAllToQueue(songs)
                                            }
                                        }
                                    } catch (_: Exception) {}
                                }
                            },
                            onArtistBatch = { artistName, action ->
                                coroutineScope.launch {
                                    try {
                                        val searchResponse = RetrofitClient.api.search(keyword = artistName, type = 1, limit = 30)
                                        val songs = (searchResponse.result?.songs ?: emptyList())
                                            .filter { it.artists?.any { a -> a.name == artistName } == true }
                                        if (songs.isNotEmpty()) {
                                            when (action) {
                                                BatchQueueAction.PLAY_NOW -> replaceQueueAndPlay(songs)
                                                BatchQueueAction.INSERT_NEXT -> insertAllNext(songs)
                                                BatchQueueAction.APPEND -> appendAllToQueue(songs)
                                            }
                                        }
                                    } catch (_: Exception) {}
                                }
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

        pendingPlayAllSongs?.let { songs ->
            PlayAllDialog(
                songCount = songs.size,
                onDismiss = { pendingPlayAllSongs = null },
                onReplaceAndPlay = { replaceQueueAndPlay(songs); pendingPlayAllSongs = null },
                onInsertNext = { insertAllNext(songs); pendingPlayAllSongs = null }
            )
        }

        // 窄屏悬浮玻璃底部导航栏：位于 PlayerCardOverlay 之上，随播放器展开平滑滑出屏外。
        if (!isWideLayout) {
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
