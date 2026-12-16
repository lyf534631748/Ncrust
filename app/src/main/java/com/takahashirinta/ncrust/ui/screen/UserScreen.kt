package com.takahashirinta.ncrust.ui.screen

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.imageLoader
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.player.AudioCacheManager
import com.takahashirinta.ncrust.player.SleepTimer
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.power.BackgroundActivity
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.components.LocalOverlayBackdrop
import com.takahashirinta.ncrust.ui.components.QrAuthorizeScreen
import com.takahashirinta.ncrust.ui.components.QrLoginDialog
import com.takahashirinta.ncrust.ui.components.ThemeColorSelector
import com.takahashirinta.ncrust.ui.components.UpdateAvailableBanner
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberManualUpdateCheck
import com.takahashirinta.ncrust.ui.components.rememberOverlayDismissFinished
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.components.vipStatusText
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.getSavedLanguageCode
import com.takahashirinta.ncrust.ui.i18n.languagePresets
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.LocalSetMotionProfile
import com.takahashirinta.ncrust.ui.motion.MotionProfile
import com.takahashirinta.ncrust.ui.theme.ThemeMode
import com.takahashirinta.ncrust.ui.theme.themeColorPresets
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.viewmodel.PlayerViewModel
import com.takahashirinta.ncrust.update.UpdateService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val PROFILE_SETTINGS_LIST_TAG = "profile-settings"

@Composable
fun UserScreen(
    onOpenAbout: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    themeIndex: Int = 0,
    onThemeChange: (Int) -> Unit = {},
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onShowWebLogin: () -> Unit = {},
    refreshTrigger: Int = 0,
    onLanguageChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()
    var showAccountDialog by remember { mutableStateOf(false) }
    var showQrLogin by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var cacheSize by remember { mutableStateOf(0L) }
    val cacheSizeRefresh = remember(context) { CacheSizeRefresh() }
    LaunchedEffect(cacheSizeRefresh) {
        cacheSizeRefresh.collect({ currentCacheSize(context) }) { cacheSize = it }
    }
    var hasCookie by remember { mutableStateOf(CookieManager.hasCookie(context)) }
    val isWideLayout = LocalConfiguration.current.screenWidthDp >= 600

    var userProfile by remember { mutableStateOf<PlaylistApi.UserProfile?>(null) }
    var isLoadingProfile by remember { mutableStateOf(false) }

    val prefs = remember { context.getSharedPreferences("ncrust_settings", 0) }
    val playerViewModel: PlayerViewModel = viewModel()
    var wifiQuality by remember { mutableIntStateOf(prefs.getInt("wifi_quality", 3)) }
    var mobileQuality by remember { mutableIntStateOf(prefs.getInt("mobile_quality", 1)) }
    var gaplessEnabled by remember { mutableStateOf(prefs.getBoolean("gapless_playback", false)) }
    var lyricsTranslation by remember { mutableStateOf(prefs.getBoolean("lyrics_translation", true)) }
    var trialPlayback by remember { mutableStateOf(prefs.getBoolean("vip_trial_playback", true)) }
    var audioCacheLimitIndex by remember { mutableIntStateOf(AudioCacheManager.getMaxCacheIndex(context)) }

    val updateState by UpdateService.state.collectAsState()
    var autoCheckUpdate by remember { mutableStateOf(updateState.autoCheckEnabled) }
    val manualUpdateCheck = rememberManualUpdateCheck(onFound = onOpenUpdate)

    val sessionState by SessionMonitor.state.collectAsState()
    val vipText = vipStatusText(strings, sessionState)

    var selectedLanguageCode by remember { mutableStateOf(getSavedLanguageCode(context)) }
    val playlistManagement by PlaylistManager.enabled.collectAsState()

    val sleepRemaining by SleepTimer.remainingMs.collectAsState()
    val sleepMinutes by SleepTimer.selectedMinutes.collectAsState()
    val sleepActive = sleepRemaining > 0L

    fun loadProfile() {
        if (!CookieManager.hasCookie(context)) {
            userProfile = null
            hasCookie = false
            return
        }
        coroutineScope.launch {
            isLoadingProfile = true
            try {
                val profile = PlaylistApi.getUserProfile()
                if (profile.userId == 0L) {
                    SessionMonitor.markExpired(context)
                    hasCookie = false
                    userProfile = null
                } else {
                    userProfile = profile
                    hasCookie = true
                }
            } catch (_: Exception) {
                userProfile = null
            } finally {
                isLoadingProfile = false
            }
        }
    }

    LaunchedEffect(Unit) { loadProfile() }
    LaunchedEffect(sessionState) {
        when (sessionState) {
            is SessionState.Valid -> if (userProfile == null && !isLoadingProfile) loadProfile()
            is SessionState.Expired, SessionState.LoggedOut -> hasCookie = false
            else -> Unit
        }
    }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            hasCookie = CookieManager.hasCookie(context)
            loadProfile()
        }
    }

    AccountDialog(
        show = showAccountDialog,
        userProfile = userProfile,
        onDismiss = { showAccountDialog = false },
        onScanAuthorize = {
            showAccountDialog = false
            showScanner = true
        },
        onLogout = {
            CookieManager.clearCookie(context)
            RetrofitClient.updateCookie(null)
            SessionMonitor.onLoggedOut(context)
            hasCookie = false
            userProfile = null
            showAccountDialog = false
        }
    )

    if (showScanner) {
        QrAuthorizeScreen(
            onAuthorized = { showScanner = false },
            onClose = { showScanner = false }
        )
    }

    if (showQrLogin) {
        QrLoginDialog(
            onLoginSuccess = { cookie ->
                CookieManager.saveCookie(context, cookie)
                RetrofitClient.updateCookie(cookie)
                SessionMonitor.onLoginSucceeded(context)
                hasCookie = true
                showQrLogin = false
                loadProfile()
            },
            onGenericLogin = {
                showQrLogin = false
                onShowWebLogin()
            },
            onDismiss = { showQrLogin = false }
        )
    }

    ClearCacheConfirmDialog(
        show = showClearCacheConfirm,
        onConfirm = {
            showClearCacheConfirm = false
            val clear = coroutineScope.launch {
                withContext(Dispatchers.IO) {
                    ContentCache.clearAll()
                    AudioCacheManager.clear(context)
                    runCatching { context.imageLoader.memoryCache?.clear() }
                    runCatching { context.imageLoader.diskCache?.clear() }
                    runCatching {
                        context.cacheDir?.let { dir ->
                            dir.listFiles()
                                ?.filter { it.name == "WebView" || it.name == "http" }
                                ?.forEach { it.deleteRecursively() }
                        }
                    }
                }
                Toast.makeText(context, strings.cacheCleared, Toast.LENGTH_SHORT).show()
            }
            cacheSizeRefresh.after(clear)
        },
        onDismiss = { showClearCacheConfirm = false }
    )

    val contentBackdrop = rememberSurfaceLayerBackdrop()
    val scrollBehavior = MiuixScrollBehavior()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = strings.tabUser,
                scrollBehavior = scrollBehavior,
                backdrop = contentBackdrop,
                progressiveBlur = true,
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .testTag(PROFILE_SETTINGS_LIST_TAG)
                    .widthIn(max = 720.dp)
                    .fillMaxHeight()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + NcrustSpacing.Sm,
                    bottom = BottomOverlayInsetDp,
                ),
            ) {
                if (updateState.shouldNotify) {
                    item {
                        UpdateAvailableBanner(
                            version = updateState.available?.version?.toString().orEmpty(),
                            onOpen = onOpenUpdate
                        )
                        Spacer(Modifier.height(NcrustSpacing.Md))
                    }
                }

                item {
                    ProfileBlock(
                        isLoading = isLoadingProfile,
                        profile = userProfile,
                        notLoggedInText = strings.notLoggedIn,
                        loginHintText = strings.loginHint,
                        uidLabel = strings.uidLabel(userProfile?.userId?.toString() ?: ""),
                        vipText = vipText,
                        onClick = {
                            when {
                                hasCookie -> showAccountDialog = true
                                isWideLayout -> showQrLogin = true
                                else -> onShowWebLogin()
                            }
                        }
                    )
                }

                item {
                    SmallTitle(text = strings.qualitySectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NcrustSpacing.PageHorizontal),
                        cornerRadius = NcrustRadius.Card,
                    ) {
                        OverlayDropdownPreference(
                            items = strings.qualityOptions,
                            selectedIndex = wifiQuality.coerceIn(0, strings.qualityOptions.lastIndex),
                            title = strings.wifiQualityLabel,
                            onSelectedIndexChange = {
                                wifiQuality = it
                                prefs.edit().putInt("wifi_quality", it).apply()
                            },
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        OverlayDropdownPreference(
                            items = strings.qualityOptions,
                            selectedIndex = mobileQuality.coerceIn(0, strings.qualityOptions.lastIndex),
                            title = strings.mobileQualityLabel,
                            onSelectedIndexChange = {
                                mobileQuality = it
                                prefs.edit().putInt("mobile_quality", it).apply()
                            },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.playbackSectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NcrustSpacing.PageHorizontal),
                        cornerRadius = NcrustRadius.Card,
                    ) {
                        SwitchPreference(
                            checked = lyricsTranslation,
                            onCheckedChange = {
                                lyricsTranslation = it
                                prefs.edit().putBoolean("lyrics_translation", it).apply()
                                playerViewModel.setLyricsTranslation(it)
                            },
                            title = strings.lyricsTranslationLabel,
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        OverlayDropdownPreference(
                            items = listOf(strings.trialSettingPlay, strings.trialSettingSkip),
                            selectedIndex = if (trialPlayback) 0 else 1,
                            title = strings.trialSettingTitle,
                            onSelectedIndexChange = { index ->
                                trialPlayback = index == 0
                                prefs.edit().putBoolean("vip_trial_playback", trialPlayback).apply()
                            },
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        val sleepOptions = listOf(strings.sleepTimerOff) +
                            SleepTimer.minuteOptions.map { strings.sleepTimerMinutes(it) }
                        val sleepSelectedIndex = if (sleepActive) {
                            (1 + SleepTimer.minuteOptions.indexOf(sleepMinutes)).coerceAtLeast(0)
                        } else {
                            0
                        }
                        OverlayDropdownPreference(
                            items = sleepOptions,
                            selectedIndex = sleepSelectedIndex,
                            title = strings.sleepTimer,
                            summary = if (sleepActive) {
                                strings.sleepTimerActive(SleepTimer.formatRemaining(sleepRemaining))
                            } else {
                                null
                            },
                            onSelectedIndexChange = { index ->
                                if (index == 0) {
                                    SleepTimer.cancel()
                                } else {
                                    val minutes = SleepTimer.minuteOptions[index - 1]
                                    SleepTimer.start(minutes) { playerViewModel.pausePlayback() }
                                    Toast.makeText(
                                        context,
                                        strings.sleepTimerSet(minutes),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        SwitchPreference(
                            checked = playlistManagement,
                            onCheckedChange = { PlaylistManager.setEnabled(context, it) },
                            title = strings.playlists.experimental,
                            summary = strings.playlists.experimentalDescription,
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        SwitchPreference(
                            checked = gaplessEnabled,
                            onCheckedChange = {
                                gaplessEnabled = it
                                prefs.edit().putBoolean("gapless_playback", it).apply()
                                playerViewModel.refreshGaplessSetting()
                            },
                            title = strings.gaplessSectionTitle,
                            summary = "${strings.gaplessDescription}\n${strings.gaplessBetaNote}",
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.appearanceSectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NcrustSpacing.PageHorizontal),
                        cornerRadius = NcrustRadius.Card,
                    ) {
                        val modeOptions = listOf(
                            ThemeMode.SYSTEM to strings.themeModeSystem,
                            ThemeMode.DARK to strings.themeModeDark,
                            ThemeMode.LIGHT to strings.themeModeLight,
                        )
                        modeOptions.forEachIndexed { idx, (mode, label) ->
                            if (idx > 0) HorizontalDivider(color = colors.dividerLine)
                            RadioButtonPreference(
                                title = label,
                                selected = mode == themeMode,
                                onClick = { onThemeModeChange(mode) },
                            )
                        }
                        HorizontalDivider(color = colors.dividerLine)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Md),
                        ) {
                            Text(
                                text = strings.themeSectionTitle,
                                color = colors.onSurface,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(NcrustSpacing.Sm))
                            ThemeColorSelector(
                                selectedIndex = themeIndex,
                                presets = themeColorPresets,
                                onSelect = onThemeChange,
                            )
                        }
                        HorizontalDivider(color = colors.dividerLine)
                        MotionProfilePreference()
                        HorizontalDivider(color = colors.dividerLine)
                        val languageIndex = languagePresets
                            .indexOfFirst { it.code == selectedLanguageCode }
                            .coerceAtLeast(0)
                        OverlayDropdownPreference(
                            items = languagePresets.map { it.displayName },
                            selectedIndex = languageIndex,
                            title = strings.languageSectionTitle,
                            onSelectedIndexChange = { index ->
                                val code = languagePresets[index].code
                                if (code != selectedLanguageCode) {
                                    selectedLanguageCode = code
                                    onLanguageChange(code)
                                }
                            },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.storageSectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NcrustSpacing.PageHorizontal),
                        cornerRadius = NcrustRadius.Card,
                    ) {
                        ArrowPreference(
                            title = strings.batteryTitle,
                            onClick = {
                                runCatching {
                                    context.startActivity(BackgroundActivity.requestIntent(context))
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(BackgroundActivity.appDetailsIntent(context))
                                    }
                                }
                            },
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        val audioCacheLabels = remember(strings) {
                            AudioCacheManager.MAX_CACHE_PRESETS_MB.map { mb ->
                                when {
                                    mb == 0 -> strings.audioCacheOff
                                    mb >= 1024 -> "${mb / 1024} GB"
                                    else -> "$mb MB"
                                }
                            }
                        }
                        OverlayDropdownPreference(
                            items = audioCacheLabels,
                            selectedIndex = audioCacheLimitIndex,
                            title = strings.audioCacheLimitTitle,
                            onSelectedIndexChange = { idx ->
                                AudioCacheManager.MAX_CACHE_PRESETS_MB.getOrNull(idx)?.let { mb ->
                                    audioCacheLimitIndex = idx
                                    cacheSizeRefresh.after(AudioCacheManager.requestMaxCacheMb(context, mb))
                                }
                            },
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        ArrowPreference(
                            title = strings.clearCache,
                            summary = strings.cacheSizeLabel(cacheSize),
                            onClick = { showClearCacheConfirm = true },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.updateSectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NcrustSpacing.PageHorizontal),
                        cornerRadius = NcrustRadius.Card,
                    ) {
                        SwitchPreference(
                            checked = autoCheckUpdate,
                            onCheckedChange = {
                                autoCheckUpdate = it
                                UpdateService.setAutoCheckEnabled(context, it)
                            },
                            title = strings.updateAutoCheckTitle,
                            summary = strings.updateAutoCheckDescription,
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        ArrowPreference(
                            title = strings.updateCheckNow,
                            summary = if (updateState.checking) strings.updateChecking else null,
                            enabled = !updateState.checking,
                            onClick = manualUpdateCheck,
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        ArrowPreference(
                            title = strings.aboutButton,
                            onClick = onOpenAbout,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MotionProfilePreference() {
    val strings = LocalStrings.current
    val selected = LocalMotion.current
    val onSelect = LocalSetMotionProfile.current
    val profiles = MotionProfile.entries
    OverlayDropdownPreference(
        items = profiles.map { profile ->
            when (profile) {
                MotionProfile.ELEGANT -> strings.motionElegant
                MotionProfile.STANDARD -> strings.motionStandard
                MotionProfile.FAST -> strings.motionFast
            }
        },
        selectedIndex = profiles.indexOf(selected),
        title = strings.motionSectionTitle,
        onSelectedIndexChange = { onSelect(profiles[it]) },
    )
}

@Composable
private fun ProfileBlock(
    isLoading: Boolean,
    profile: PlaylistApi.UserProfile?,
    notLoggedInText: String,
    loginHintText: String,
    uidLabel: String,
    vipText: String?,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.PageHorizontal),
        cornerRadius = NcrustRadius.Card,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(NcrustSpacing.Lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (profile?.avatarUrl?.isNotEmpty() == true) {
                    AsyncImage(
                        model = profile.avatarUrl,
                        contentDescription = strings.userAvatarDesc,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = strings.userIconDesc,
                        tint = colors.onSurfaceVariantSummary,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
            Spacer(Modifier.width(NcrustSpacing.Lg))
            Column(modifier = Modifier.weight(1f)) {
                when {
                    isLoading -> Text(
                        text = strings.loading,
                        color = colors.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.title3,
                    )
                    profile != null -> {
                        Text(
                            text = profile.nickname,
                            color = colors.onSurface,
                            style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = uidLabel,
                            color = colors.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (vipText != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = vipText,
                                color = colors.primary,
                                style = MiuixTheme.textStyles.footnote1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = notLoggedInText,
                            color = colors.onSurface,
                            style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = loginHintText,
                            color = colors.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(NcrustSpacing.Sm))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ClearCacheConfirmDialog(
    show: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val backdrop = LocalOverlayBackdrop.current
    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = strings.clearCache,
        summary = strings.clearCacheConfirm,
        onDismissRequest = onDismiss,
        onDismissFinished = rememberOverlayDismissFinished(show),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
        ) {
            TextButton(
                text = strings.cancel,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = strings.clearCache,
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AccountDialog(
    show: Boolean,
    userProfile: PlaylistApi.UserProfile?,
    onDismiss: () -> Unit,
    onScanAuthorize: () -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = strings.accountDialogTitle,
        summary = userProfile?.let { "${strings.nicknameLabel(it.nickname)}\n${strings.uidLabel(it.userId.toString())}" },
        onDismissRequest = onDismiss,
        onDismissFinished = rememberOverlayDismissFinished(show),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
        ) {
            TextButton(
                text = strings.scanEntryTitle,
                onClick = onScanAuthorize,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = strings.logoutButton,
                onClick = onLogout,
                colors = ButtonDefaults.textButtonColors(
                    textColor = colors.error,
                    color = colors.errorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = strings.close,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 首次统计、清理和容量变更共用一个出口；仅发布最新一轮变更完成后的扫描。 */
internal class CacheSizeRefresh {
    private class Scan(val mutations: List<Job> = emptyList())
    private val pending = MutableStateFlow(Scan())

    fun after(mutation: Job) {
        pending.update { current -> Scan(current.mutations.filterNot { it.isCompleted } + mutation) }
    }

    suspend fun collect(readBytes: () -> Long, publish: (Long) -> Unit) {
        pending.collectLatest { scan ->
            for (mutation in scan.mutations) mutation.join()
            val bytes = withContext(Dispatchers.IO) { readBytes() }
            if (pending.value === scan) publish(bytes)
        }
    }
}

// Coil 封面与音频缓存均在 cacheDir 下，遍历一次即可得到总占用。
private fun currentCacheSize(context: Context): Long =
    runCatching { context.cacheDir?.let(::folderSize) ?: 0L }.getOrDefault(0L)

private fun folderSize(dir: java.io.File): Long {
    var size = 0L
    dir.listFiles()?.forEach { f ->
        size += if (f.isDirectory) folderSize(f) else f.length()
    }
    return size
}
