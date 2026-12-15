package com.takahashirinta.ncrust.ui.screen

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.ResponsiveContent
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.PlayAllButton
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.SessionExpiredBanner
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.theme.contrastColorFor
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val NEW_SONGS_LIMIT = 20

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
    onRelogin: () -> Unit = {}
) {
    val strings = LocalStrings.current
    val sessionState by SessionMonitor.state.collectAsState()
    val sessionExpired = sessionState is SessionState.Expired
    val sessionValid = sessionState is SessionState.Valid

    var dailySongs by remember { mutableStateOf(ContentCache.homeDailySongs ?: emptyList()) }
    var playlists by remember { mutableStateOf(ContentCache.homeRecommendPlaylists ?: emptyList()) }
    val newSongs = remember {
        mutableStateListOf<SongItem>().apply { ContentCache.homeNewSongs?.let { addAll(it) } }
    }
    var isLoading by remember {
        mutableStateOf(dailySongs.isEmpty() && playlists.isEmpty() && newSongs.isEmpty())
    }
    var error by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val coroutineScope = rememberCoroutineScope()

    var fmProfile by remember { mutableStateOf(ContentCache.userProfile) }
    var fmAccent by remember { mutableStateOf<Color?>(null) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        val profile = ContentCache.userProfile
            ?: runCatching { PlaylistApi.getUserProfile() }.getOrNull()
        if (profile != null && profile.userId > 0) {
            fmProfile = profile
            ContentCache.userProfile = profile
            val accent = runCatching { extractAvatarAccent(context, profile.avatarUrl) }.getOrNull()
            if (accent != null) fmAccent = accent
        }
    }

    fun loadDailySongs() {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val list = PlaylistApi.getDailyRecommendSongs()
                withContext(Dispatchers.Main) {
                    dailySongs = list
                    ContentCache.homeDailySongs = list
                }
            } catch (e: Exception) {
                android.util.Log.e("DailySongs", "Error", e)
            }
        }
    }

    fun loadPlaylists() {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val list = PlaylistApi.getRecommendPlaylists()
                withContext(Dispatchers.Main) {
                    playlists = list
                    ContentCache.homeRecommendPlaylists = list
                }
            } catch (_: Exception) { }
        }
    }

    fun loadNewSongs() {
        coroutineScope.launch(Dispatchers.IO) {
            if (newSongs.isEmpty()) isLoading = true
            error = null
            try {
                val list = PlaylistApi.getTopSongs(limit = NEW_SONGS_LIMIT, offset = 0)
                withContext(Dispatchers.Main) {
                    newSongs.clear()
                    newSongs.addAll(list)
                    ContentCache.homeNewSongs = list.toList()
                    isLoading = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    error = strings.loadFailed(e.message)
                    isLoading = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (ContentCache.isHomeFresh()) return@LaunchedEffect
        loadDailySongs()
        loadPlaylists()
        loadNewSongs()
    }

    fun songMenu(song: SongItem): List<SongMenuAction> = listOf(
        SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
            LibraryManager.saveSong(context, song)
            Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
        },
        SongMenuAction(Icons.Default.PlaylistPlay, strings.actionInsertNext) { onSongInsertNext(song) },
        SongMenuAction(Icons.Default.PlaylistAdd, strings.actionAppendToQueue) { onSongAppendToQueue(song) }
    )

    val scrollBehavior = MiuixScrollBehavior()
    val contentBackdrop = rememberSurfaceLayerBackdrop()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = strings.tabHome,
                backdrop = contentBackdrop,
                progressiveBlur = true,
                scrollBehavior = scrollBehavior,
            )
        }
    ) { innerPadding ->
        Crossfade(
            targetState = isLoading,
            animationSpec = tween(NcrustMotion.NormalMs),
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop),
            label = "HomeContentCrossfade"
        ) { loading ->
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator()
                }
            } else {
                ResponsiveContent {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding(),
                            bottom = BottomOverlayInsetDp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                    ) {
                        if (sessionExpired) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SessionExpiredBanner(onRelogin = onRelogin)
                            }
                        }

                        if (dailySongs.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(
                                    title = strings.dailySongsTitle,
                                    onPlayAll = { onPlayDailyAll?.invoke(dailySongs) },
                                    actions = {
                                        IconButton(onClick = { loadDailySongs() }) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = strings.refreshLabel,
                                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                )
                            }
                            if (!sessionValid) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        text = strings.dailySongsLoginHint,
                                        color = MiuixTheme.colorScheme.primary,
                                        style = MiuixTheme.textStyles.footnote1,
                                        modifier = Modifier
                                            .clickable(onClick = onRelogin)
                                            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = 2.dp)
                                    )
                                }
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                                    contentPadding = PaddingValues(horizontal = NcrustSpacing.PageHorizontal),
                                ) {
                                    items(dailySongs.take(12), key = { it.id }) { song ->
                                        DailySongTile(
                                            song = song,
                                            onClick = { onSongClick(song) },
                                            onLongClick = { onShowSongMenu(song, songMenu(song)) }
                                        )
                                    }
                                }
                            }
                        }

                        if (onPlayFm != null || playlists.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(title = strings.recommendPlaylistTitle)
                            }
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                                    contentPadding = PaddingValues(horizontal = NcrustSpacing.PageHorizontal),
                                ) {
                                    if (onPlayFm != null) {
                                        item(key = "fm") {
                                            FmRadioTile(
                                                title = fmProfile?.nickname?.takeIf { it.isNotEmpty() }
                                                    ?.let { strings.fmRadioTitle(it) }
                                                    ?: strings.fmRadioTitleGeneric,
                                                accent = fmAccent ?: MiuixTheme.colorScheme.surfaceContainerHigh,
                                                subtitle = strings.fmRadioSubtitle,
                                                onClick = { onPlayFm() }
                                            )
                                        }
                                    }
                                    items(playlists, key = { it.id }) { pl ->
                                        PlaylistTile(
                                            playlist = pl,
                                            onClick = { onPlaylistClick(pl.id) },
                                            onLongClick = {
                                                onShowPlaylistMenu(
                                                    PlaylistMenuTarget(pl.id, pl.name, pl.coverUrl, pl.trackCount)
                                                )
                                            },
                                            onPlayAll = { onPlayPlaylist(pl.id) }
                                        )
                                    }
                                }
                            }
                        }

                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(title = strings.newSongsTitle)
                        }
                        items(
                            items = newSongs,
                            key = { it.id },
                            span = { if (isWide) GridItemSpan(1) else GridItemSpan(maxLineSpan) }
                        ) { song ->
                            if (isWide) {
                                SongGridTile(
                                    song = song,
                                    onClick = { onSongClick(song) },
                                    onLongClick = { onShowSongMenu(song, songMenu(song)) }
                                )
                            } else {
                                SongCard(
                                    song = song,
                                    style = SongCardStyle.LIST,
                                    onClick = { onSongClick(song) },
                                    onShowMenu = { onShowSongMenu(song, songMenu(song)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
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
            .padding(
                start = NcrustSpacing.PageHorizontal,
                end = NcrustSpacing.Sm,
                top = NcrustSpacing.Md,
                bottom = NcrustSpacing.Xs,
            ),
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
            IconButton(onClick = onPlayAll) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DailySongTile(song: SongItem, onClick: () -> Unit, onLongClick: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .width(156.dp)
            .combinedClickableFallback(onClick, onLongClick)
    ) {
        NcrustArtwork(
            model = CoverUrls.small(song.album?.picUrl),
            contentDescription = strings.coverDesc,
            cornerRadius = NcrustRadius.Card,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Spacer(Modifier.height(NcrustSpacing.Sm))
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongGridTile(song: SongItem, onClick: () -> Unit, onLongClick: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.Xs)
            .combinedClickableFallback(onClick, onLongClick)
    ) {
        NcrustArtwork(
            model = CoverUrls.small(song.album?.picUrl),
            contentDescription = strings.coverDesc,
            cornerRadius = NcrustRadius.Card,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Spacer(Modifier.height(NcrustSpacing.Sm))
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

@Composable
private fun PlaylistTile(
    playlist: PlaylistApi.PlaylistCard,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayAll: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .width(156.dp)
            .combinedClickableFallback(onClick, onLongClick)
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
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val onAccent = contrastColorFor(accent)
    Column(
        modifier = Modifier
            .width(156.dp)
            .clickable { onClick() }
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
    val loader = Coil.imageLoader(context)
    val result = loader.execute(
        ImageRequest.Builder(context)
            .data(CoverUrls.large(avatarUrl))
            .size(128, 128)
            .allowHardware(false)
            .build()
    )
    val bitmap = (result as? SuccessResult)?.drawable
        ?.let { (it as BitmapDrawable).bitmap }
        ?: return null
    val palette = Palette.from(bitmap).generate()
    val argb = palette.getVibrantColor(0).takeIf { it != 0 }
        ?: palette.getDominantColor(0).takeIf { it != 0 }
        ?: palette.getMutedColor(0).takeIf { it != 0 }
        ?: return null
    return Color(argb)
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableFallback(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)
