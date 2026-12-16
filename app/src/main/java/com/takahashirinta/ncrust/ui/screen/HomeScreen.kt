package com.takahashirinta.ncrust.ui.screen

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.palette.graphics.Palette
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.components.ArtworkListItem
import com.takahashirinta.ncrust.ui.components.ArtworkViewport
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.PlayAllButton
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.SessionExpiredBanner
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.artworkItems
import com.takahashirinta.ncrust.ui.components.isAwayFromTop
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberArtworkViewport
import com.takahashirinta.ncrust.ui.components.rememberListPositionHeaderFraction
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.player.SongArtworkSource
import com.takahashirinta.ncrust.ui.player.rememberSongArtworkSource
import com.takahashirinta.ncrust.ui.theme.contrastColorFor
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val NEW_SONGS_LIMIT = 20
private const val NARROW_CAROUSEL_VISIBLE_TILES = 3

@Composable
fun HomeScreen(
    onSongClick: (SongItem) -> Unit,
    onPlaylistClick: (Long) -> Unit = {},
    onPlayPlaylist: (Long) -> Unit = {},
    onShowPlaylistMenu: (PlaylistMenuTarget) -> Unit = {},
    onPlayDailyAll: ((List<SongItem>) -> Unit)? = null,
    onSongInsertNext: (SongItem) -> Unit = {},
    onSongAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> },
    onPlayFm: (() -> Unit)? = null,
    onRelogin: () -> Unit = {},
    refreshTrigger: Int = 0,
) {
    val strings = LocalStrings.current
    val motion = LocalMotion.current
    val sessionState by SessionMonitor.state.collectAsState()
    val sessionExpired = sessionState is SessionState.Expired
    val sessionValid = sessionState is SessionState.Valid
    // 登录成功信号可在 SessionState.Valid 完全相等时触发重组；资料/VIP 和 Cookie 轮换不换 epoch。
    val epoch = RetrofitClient.sessionEpoch()
    var dailySongs by remember(epoch) { mutableStateOf(ContentCache.homeDailySongs.orEmpty()) }
    var dailyRefreshRequest by remember(epoch) { mutableIntStateOf(0) }
    val dailyRequest = dailyRefreshRequest
    var isRefreshingDaily by remember(epoch, refreshTrigger, dailyRequest) { mutableStateOf(false) }
    var dailyLoadFailed by remember(epoch, refreshTrigger, dailyRequest) { mutableStateOf(false) }
    var playlists by remember(epoch) { mutableStateOf(ContentCache.homeRecommendPlaylists.orEmpty()) }
    var newSongs by remember { mutableStateOf(ContentCache.homeNewSongs.orEmpty()) }
    var isLoadingNewSongs by remember { mutableStateOf(ContentCache.homeNewSongs == null) }
    var newSongsLoadFailed by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val firstDailySong = dailySongs.firstOrNull()
    val firstDailySource = firstDailySong?.let { rememberSongArtworkSource(it, NcrustRadius.Card) }
    val isWide = LocalConfiguration.current.screenWidthDp >= NcrustSize.WideBreakpointDp
    val wideInset = if (isWide) NcrustSpacing.PageHorizontalWide else 0.dp
    val context = LocalContext.current

    var fmProfile by remember(epoch) { mutableStateOf(ContentCache.userProfile) }
    var fmAccent by remember(epoch) { mutableStateOf<Color?>(null) }
    LaunchedEffect(epoch) {
        try {
            val profile = ContentCache.userProfile ?: PlaylistApi.getUserProfile()
            ensureActive()
            if (epoch != RetrofitClient.sessionEpoch() || profile.userId <= 0) return@LaunchedEffect
            ContentCache.putHomeProfile(epoch, profile)
            fmProfile = profile
            val accent = extractAvatarAccent(context, profile.avatarUrl)
            ensureActive()
            if (epoch == RetrofitClient.sessionEpoch()) fmAccent = accent
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { }
    }

    LaunchedEffect(epoch, refreshTrigger, dailyRequest) {
        if (epoch != RetrofitClient.sessionEpoch()) return@LaunchedEffect
        val warmedDaily = ContentCache.homeDailySongs.orEmpty()
        if (dailyRequest == 0 && ContentCache.isHomeFresh() && warmedDaily.isNotEmpty()) {
            dailySongs = warmedDaily
            return@LaunchedEffect
        }
        isRefreshingDaily = true
        dailyLoadFailed = false
        try {
            // 手动刷新绕过预热；登录后的新 epoch 不会命中上一轮预热。
            val list = PlaylistApi.getDailyRecommendSongs()
            ensureActive()
            if (epoch != RetrofitClient.sessionEpoch()) return@LaunchedEffect
            dailyLoadFailed = list.isEmpty()
            if (list.isNotEmpty()) {
                ContentCache.putHomeDailySongs(epoch, list)
                dailySongs = list
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ensureActive()
            if (epoch == RetrofitClient.sessionEpoch()) dailyLoadFailed = true
        } finally {
            isRefreshingDaily = false
        }
    }

    LaunchedEffect(epoch) {
        try {
            val list = ContentCache.homeRecommendPlaylists.takeIf { ContentCache.isHomeFresh() }
                ?: PlaylistApi.getRecommendPlaylists()
            ensureActive()
            if (epoch == RetrofitClient.sessionEpoch()) {
                ContentCache.putHomeRecommendPlaylists(epoch, list)
                playlists = list
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { }
    }

    LaunchedEffect(Unit) {
        try {
            newSongs = ContentCache.homeNewSongs.takeIf { ContentCache.isHomeFresh() }
                ?: PlaylistApi.getTopSongs(limit = NEW_SONGS_LIMIT, offset = 0)
                    .also { ContentCache.homeNewSongs = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            newSongsLoadFailed = true
        } finally {
            isLoadingNewSongs = false
        }
    }

    fun songMenu(song: SongItem): List<SongMenuAction> = listOf(
        SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
            LibraryManager.saveSong(context, song)
            Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
        },
        SongMenuAction(Icons.Default.PlaylistPlay, strings.actionInsertNext) { onSongInsertNext(song) },
        SongMenuAction(Icons.Default.PlaylistAdd, strings.actionAppendToQueue) { onSongAppendToQueue(song) }
    )

    val isContentScrolled by remember(gridState) { derivedStateOf { gridState.isAwayFromTop() } }
    val headerFraction = rememberListPositionHeaderFraction(isContentScrolled)
    val contentBackdrop = rememberSurfaceLayerBackdrop()
    val gridArtwork = rememberArtworkViewport(gridState)
    val baselineInset = wideInset + TopAppBarDefaults.TitlePadding

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            Box {
                // Measure the glass from the moving title, not from a hidden second title.
                GlassTopAppBar(
                    title = "",
                    isContentScrolled = isContentScrolled,
                    modifier = Modifier.matchParentSize(),
                    expandable = false,
                    backdrop = contentBackdrop,
                    progressiveBlur = true,
                    titleBlurRadius = 0.dp,
                )
                HomeMovingTitle(strings.tabHome, headerFraction, baselineInset)
            }
        }
    ) { innerPadding ->
        // 标题与所有首列内容共用 Miuix 标题边距；顶部只留 contentPadding，让列表可滑入玻璃栏下。
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 152.dp),
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
            contentPadding = PaddingValues(
                start = baselineInset,
                end = baselineInset,
                top = innerPadding.calculateTopPadding(),
                bottom = BottomOverlayInsetDp,
            ),
            horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
        ) {
            if (sessionExpired) {
                item(key = "sessionExpired", span = { GridItemSpan(maxLineSpan) }) {
                    SessionExpiredBanner(onRelogin = onRelogin)
                }
            }

            item(key = "dailyHeader", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = strings.dailySongsTitle,
                    onPlayAll = if (onPlayDailyAll != null && firstDailySource != null) {
                        {
                            if (epoch == RetrofitClient.sessionEpoch()) {
                                firstDailySource.onClick { onPlayDailyAll(dailySongs) }
                            }
                        }
                    } else null,
                    actions = {
                        IconButton(
                            onClick = { if (!isRefreshingDaily) dailyRefreshRequest++ },
                            enabled = !isRefreshingDaily,
                            minWidth = NcrustSize.MinTouchTarget,
                            minHeight = NcrustSize.MinTouchTarget,
                        ) {
                            if (isRefreshingDaily) {
                                InfiniteProgressIndicator(size = NcrustSize.IconSm)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = strings.refreshLabel,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(NcrustSize.IconSm),
                                )
                            }
                        }
                    },
                )
            }
            if (!sessionValid) {
                item(key = "dailyLoginHint", span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(
                        text = strings.dailySongsLoginHint,
                        onClick = onRelogin,
                        minWidth = 0.dp,
                        minHeight = NcrustSize.MinTouchTarget,
                        insideMargin = PaddingValues(0.dp),
                        colors = ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = MiuixTheme.colorScheme.primary,
                        ),
                        textStyle = MiuixTheme.textStyles.footnote1,
                    )
                }
            }
            if (dailyLoadFailed) {
                item(key = "dailyError", span = { GridItemSpan(maxLineSpan) }) {
                    HomeLoadError(strings.loadFailed(null))
                }
            }
            if (dailySongs.isNotEmpty()) {
                item(key = "dailySongs", span = { GridItemSpan(maxLineSpan) }) {
                    ArtworkListItem(gridArtwork, "dailySongs") {
                        HomeCarousel(isWide) { tileWidth, rowArtwork ->
                            artworkItems(rowArtwork, dailySongs.take(12), key = { it.id }) { song ->
                                DailySongTile(
                                    song = song,
                                    tileWidth = tileWidth,
                                    onClick = { if (epoch == RetrofitClient.sessionEpoch()) onSongClick(song) },
                                    onLongClick = { if (epoch == RetrofitClient.sessionEpoch()) onShowSongMenu(song, songMenu(song)) },
                                    artworkSource = firstDailySource.takeIf { song.id == firstDailySong?.id },
                                )
                            }
                        }
                    }
                }
            }

            if (onPlayFm != null || playlists.isNotEmpty()) {
                item(key = "recommendHeader", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(title = strings.recommendPlaylistTitle)
                }
                item(key = "recommendations", span = { GridItemSpan(maxLineSpan) }) {
                    ArtworkListItem(gridArtwork, "recommendations") {
                        HomeCarousel(isWide) { tileWidth, rowArtwork ->
                            if (onPlayFm != null) {
                                item(key = "fm") {
                                    FmRadioTile(
                                        title = fmProfile?.nickname?.takeIf { it.isNotEmpty() }
                                            ?.let { strings.fmRadioTitle(it) }
                                            ?: strings.fmRadioTitleGeneric,
                                        accent = fmAccent ?: MiuixTheme.colorScheme.surfaceContainerHigh,
                                        subtitle = strings.fmRadioSubtitle,
                                        tileWidth = tileWidth,
                                        onClick = onPlayFm,
                                    )
                                }
                            }
                            artworkItems(rowArtwork, playlists, key = { it.id }) { pl ->
                                PlaylistTile(
                                    playlist = pl,
                                    tileWidth = tileWidth,
                                    onClick = { onPlaylistClick(pl.id) },
                                    onLongClick = {
                                        onShowPlaylistMenu(
                                            PlaylistMenuTarget(pl.id, pl.name, pl.coverUrl, pl.trackCount)
                                        )
                                    },
                                    onPlayAll = { onPlayPlaylist(pl.id) },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "newSongsHeader", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = strings.newSongsTitle)
            }
            if (newSongs.isEmpty()) {
                item(key = "newSongsStatus", span = { GridItemSpan(maxLineSpan) }) {
                    Crossfade(
                        targetState = isLoadingNewSongs,
                        animationSpec = motion.tween(MotionTransition.ContentFade),
                        label = "NewSongsLoading",
                    ) { loading ->
                        if (loading) {
                            InfiniteProgressIndicator()
                        } else if (newSongsLoadFailed) {
                            HomeLoadError(strings.loadFailed(null))
                        }
                    }
                }
            }
            items(
                items = newSongs,
                key = { it.id },
                span = { if (isWide) GridItemSpan(1) else GridItemSpan(maxLineSpan) },
            ) { song ->
                ArtworkListItem(gridArtwork, song.id) {
                    if (isWide) {
                        SongGridTile(
                            song = song,
                            onClick = { onSongClick(song) },
                            onLongClick = { onShowSongMenu(song, songMenu(song)) },
                        )
                    } else {
                        SongCard(
                            song = song,
                            style = SongCardStyle.LIST,
                            onClick = { onSongClick(song) },
                            onShowMenu = { onShowSongMenu(song, songMenu(song)) },
                            horizontalPadding = 0.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeMovingTitle(title: String, fraction: State<Float>, horizontalInset: Dp) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
            .padding(horizontal = horizontalInset),
        content = {
            val styles = MiuixTheme.textStyles
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = lerp(styles.title1.fontSize, styles.title3.fontSize, fraction.value),
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) { measurables, constraints ->
        val text = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val progress = fraction.value
        val width = constraints.maxWidth
        val expandedTop = TopAppBarDefaults.CollapsedHeight.roundToPx()
        val compactHeight = maxOf(expandedTop, text.height)
        val titleY = lerp(expandedTop, (compactHeight - text.height) / 2, progress)
        val height = constraints.constrainHeight(
            maxOf(compactHeight, titleY + text.height) + TopAppBarDefaults.LargeTitleBottomPadding.roundToPx(),
        )
        layout(width, height) {
            text.placeRelative(
                x = lerp(0, (width - text.width) / 2, progress),
                y = titleY.coerceIn(0, height - text.height),
            )
        }
    }
}

@Composable
internal fun HomeCarousel(
    isWide: Boolean,
    content: LazyListScope.(tileWidth: Dp, artworkViewport: ArtworkViewport) -> Unit,
) {
    val spacing = NcrustSpacing.Md
    val rowState = rememberLazyListState()
    val artworkViewport = rememberArtworkViewport(rowState)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tileWidth = if (isWide) 156.dp else with(LocalDensity.current) {
            // Reserve a gap and a small sliver after the three full cards as a scroll cue.
            val remainingPx = constraints.maxWidth - spacing.roundToPx() * NARROW_CAROUSEL_VISIBLE_TILES -
                NcrustSpacing.Lg.roundToPx()
            (remainingPx / NARROW_CAROUSEL_VISIBLE_TILES).coerceAtLeast(1).toDp()
        }
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            content(tileWidth, artworkViewport)
        }
    }
}

@Composable
private fun HomeLoadError(message: String) {
    Text(
        text = message,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.footnote1,
    )
}

@Composable
private fun SectionHeader(
    title: String,
    onPlayAll: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = NcrustSpacing.Md, bottom = NcrustSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onSurface,
            style = MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        actions()
        if (onPlayAll != null) {
            IconButton(
                onClick = onPlayAll,
                minWidth = NcrustSize.MinTouchTarget,
                minHeight = NcrustSize.MinTouchTarget,
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = LocalStrings.current.playAllButton,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun DailySongTile(
    song: SongItem,
    tileWidth: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    artworkSource: SongArtworkSource? = null,
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val source = artworkSource ?: rememberSongArtworkSource(song, NcrustRadius.Card)
    // 首页媒体卡片只裁剪封面，透明点击容器不裁剪封面下方的文字。
    Card(
        modifier = Modifier.width(tileWidth),
        cornerRadius = 0.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        showIndication = true,
        onClick = { source.onClick(onClick) },
        onLongPress = onLongClick,
    ) {
        NcrustArtwork(
            model = CoverUrls.small(song.album?.picUrl),
            contentDescription = strings.coverDesc,
            cornerRadius = NcrustRadius.Card,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(source.modifier),
            onPreviewChanged = source.onPreviewChanged,
        )
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Column(source.labelModifier) {
            Text(
                text = song.name,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artists?.joinToString("/") { it.name } ?: strings.unknownArtist,
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SongGridTile(song: SongItem, onClick: () -> Unit, onLongClick: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val source = rememberSongArtworkSource(song, NcrustRadius.Card)
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 0.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        showIndication = true,
        onClick = { source.onClick(onClick) },
        onLongPress = onLongClick,
    ) {
        NcrustArtwork(
            model = CoverUrls.small(song.album?.picUrl),
            contentDescription = strings.coverDesc,
            cornerRadius = NcrustRadius.Card,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(source.modifier),
            onPreviewChanged = source.onPreviewChanged,
        )
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Column(source.labelModifier) {
            Text(
                text = song.name,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artists?.joinToString("/") { it.name } ?: strings.unknownArtist,
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaylistTile(
    playlist: PlaylistApi.PlaylistCard,
    tileWidth: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayAll: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.width(tileWidth),
        cornerRadius = 0.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        showIndication = true,
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            NcrustArtwork(
                model = CoverUrls.small(playlist.coverUrl),
                contentDescription = null,
                cornerRadius = NcrustRadius.Card,
                modifier = Modifier.fillMaxSize(),
            )
            PlayAllButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                size = 34.dp,
                onClick = onPlayAll
            )
        }
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Text(
            text = playlist.name,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = strings.trackCountSongs(playlist.trackCount),
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
    }
}

@Composable
private fun FmRadioTile(
    title: String,
    accent: Color,
    subtitle: String,
    tileWidth: Dp,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val onAccent = contrastColorFor(accent)
    Card(
        modifier = Modifier.width(tileWidth),
        cornerRadius = 0.dp,
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        showIndication = true,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(NcrustRadius.Card))
                .background(accent)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h * 0.45f
                val envelope = floatArrayOf(0.5f, 0.82f, 1f, 0.82f, 0.5f)
                val barW = w * 0.085f
                val gap = w * 0.055f
                val maxHalf = h * 0.22f
                val totalW = envelope.size * barW + (envelope.size - 1) * gap
                val radius = CornerRadius(barW / 2f, barW / 2f)
                var x = cx - totalW / 2f
                envelope.forEach { f ->
                    val half = maxHalf * f
                    drawRoundRect(
                        color = onAccent,
                        topLeft = Offset(x, cy - half),
                        size = Size(barW, half * 2f),
                        cornerRadius = radius,
                    )
                    x += barW + gap
                }
            }
            PlayAllButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                size = 34.dp,
                onClick = onClick
            )
        }
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Text(
            text = title,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
    }
}

private suspend fun extractAvatarAccent(context: Context, avatarUrl: String): Color? {
    if (avatarUrl.isBlank()) return null
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context)
            .data(CoverUrls.large(avatarUrl))
            .size(128, 128)
            .allowHardware(false)
            .build()
    )
    val bitmap = ((result as? SuccessResult)?.image as? BitmapImage)?.bitmap ?: return null
    val palette = Palette.from(bitmap).generate()
    val argb = palette.getVibrantColor(0).takeIf { it != 0 }
        ?: palette.getDominantColor(0).takeIf { it != 0 }
        ?: palette.getMutedColor(0).takeIf { it != 0 }
        ?: return null
    return Color(argb)
}
