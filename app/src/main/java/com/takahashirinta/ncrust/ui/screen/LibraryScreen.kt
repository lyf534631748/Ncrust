package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.library.AlbumInfo
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.playlist.NetworkPlaylistGateway
import com.takahashirinta.ncrust.playlist.PlaylistCollection
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.playlist.PlaylistPanelMode
import com.takahashirinta.ncrust.playlist.PlaylistPanelRequest
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.ResponsiveContent
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.PlayAllButton
import com.takahashirinta.ncrust.ui.components.PlayAllDialog
import com.takahashirinta.ncrust.ui.components.PlaylistBatchDialog
import com.takahashirinta.ncrust.ui.components.PlaylistCollectionContent
import com.takahashirinta.ncrust.ui.components.PlaylistConfirmDialog
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.SessionExpiredBanner
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LibraryScreen(
    onSongClick: (SongItem) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onPlayAlbum: (Long) -> Unit,
    onPlaylistClick: (PlaylistApi.PlaylistInfo) -> Unit = {},
    onPlayPlaylist: (Long) -> Unit = {},
    onSongInsertNext: (SongItem) -> Unit = {},
    onSongAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> },
    onShowPlaylistMenu: (PlaylistMenuTarget, List<SongMenuAction>) -> Unit = { _, _ -> },
    onPlayAllSongs: (List<SongItem>) -> Unit = {},
    onInsertAllSongsNext: (List<SongItem>) -> Unit = {},
    onAppendAllSongs: (List<SongItem>) -> Unit = {},
    refreshTrigger: Int = 0,
    onRelogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val sessionState by SessionMonitor.state.collectAsState()
    val sessionExpired = sessionState is SessionState.Expired

    var savedSongs by remember { mutableStateOf(LibraryManager.getSavedSongs(context)) }
    var savedAlbums by remember { mutableStateOf(LibraryManager.getSavedAlbums(context)) }
    var pendingSyncCount by remember { mutableIntStateOf(0) }
    val categories = listOf(strings.categoryTracks, strings.categoryAlbums, strings.categoryPlaylists)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { categories.size })
    val selectedCategory = pagerState.currentPage

    var playlists by remember { mutableStateOf<List<PlaylistApi.PlaylistInfo>>(emptyList()) }
    var playlistOwnerId by remember { mutableLongStateOf(0) }
    var playlistComplete by remember { mutableStateOf(true) }
    var playlistLoadGeneration by remember { mutableIntStateOf(0) }
    var playlistEpoch by remember { mutableIntStateOf(RetrofitClient.sessionEpoch()) }
    val playlistRevision by PlaylistManager.revision.collectAsState()
    val playlistManagement by PlaylistManager.enabled.collectAsState()
    var isLoadingPlaylists by remember { mutableStateOf(false) }
    var playlistError by remember { mutableStateOf<String?>(null) }

    var selectingPlaylists by remember { mutableStateOf(false) }
    var selectedPlaylistIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmingBatchDelete by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf<PlaylistApi.PlaylistInfo?>(null) }
    val playlistBatch by PlaylistManager.batch.collectAsState()

    var isLoadingAllSongs by remember { mutableStateOf(false) }
    var loadingAllSongsTotal by remember { mutableIntStateOf(0) }
    var playAllSongs by remember { mutableStateOf<List<SongItem>?>(null) }

    fun startPlayAll() {
        if (isLoadingAllSongs) return
        coroutineScope.launch {
            isLoadingAllSongs = true
            try {
                val expected = LibraryManager.getLikedSongIds(context).size
                loadingAllSongsTotal = expected
                val songs = LibraryManager.loadAllLikedSongs(context)
                if (songs.isEmpty()) {
                    Toast.makeText(context, strings.noSavedSongs, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (expected > songs.size) {
                    Toast.makeText(context, strings.playAllPartial(expected - songs.size), Toast.LENGTH_LONG).show()
                }
                playAllSongs = songs
            } finally {
                isLoadingAllSongs = false
            }
        }
    }

    fun loadPlaylists() {
        val token = ++playlistLoadGeneration
        coroutineScope.launch {
            val epoch = RetrofitClient.sessionEpoch()
            val credential = RetrofitClient.getCookie().orEmpty()
            if (playlistEpoch != epoch) {
                playlists = emptyList()
                playlistOwnerId = 0
                playlistComplete = false
                playlistEpoch = epoch
            }
            isLoadingPlaylists = true
            playlistError = null
            try {
                if (!CookieManager.hasCookie(context)) {
                    playlists = emptyList()
                    playlistOwnerId = 0
                    playlistError = strings.notLoggedInForPlaylists
                } else {
                    val gateway = NetworkPlaylistGateway(credential)
                    val userId = gateway.userId()
                    val result = gateway.collection(userId)
                    if (token != playlistLoadGeneration || epoch != RetrofitClient.sessionEpoch()) return@launch
                    playlistOwnerId = userId
                    playlists = result.items
                    playlistComplete = result.complete
                    PlaylistManager.publishLibrary(userId, result, RetrofitClient.getCookie().orEmpty())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (token != playlistLoadGeneration || epoch != RetrofitClient.sessionEpoch()) return@launch
                playlistError = if (!CookieManager.hasCookie(context)) {
                    strings.notLoggedInForPlaylists
                } else {
                    strings.loadFailed(e.message)
                }
            } finally {
                if (token == playlistLoadGeneration && epoch == RetrofitClient.sessionEpoch()) {
                    isLoadingPlaylists = false
                }
            }
        }
    }

    fun reloadLocal() {
        savedSongs = LibraryManager.getSavedSongs(context)
        savedAlbums = LibraryManager.getSavedAlbums(context)
        pendingSyncCount = LibraryManager.getPendingSyncSongIds(context).size
    }

    LaunchedEffect(selectedCategory, playlistRevision, refreshTrigger) {
        reloadLocal()
        if (selectedCategory == 2) {
            loadPlaylists()
        }
    }

    LaunchedEffect(Unit) {
        LibraryManager.refreshFromCloud(context)
        reloadLocal()
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            LibraryManager.refreshFromCloud(context)
            reloadLocal()
        }
    }

    val songListState = rememberLazyListState()
    LaunchedEffect(selectedCategory) {
        if (selectedCategory != 0) return@LaunchedEffect
        snapshotFlow { songListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastIndex ->
                val total = LibraryManager.getLikedSongIds(context).size
                if (lastIndex >= savedSongs.size - 5 && savedSongs.size < total) {
                    val more = LibraryManager.loadMoreLikedSongs(context)
                    if (more.isNotEmpty()) savedSongs = more
                }
            }
    }

    playAllSongs?.let { songs ->
        PlayAllDialog(
            songCount = songs.size,
            onDismiss = { playAllSongs = null },
            onReplaceAndPlay = { onPlayAllSongs(songs) },
            onInsertNext = { onInsertAllSongsNext(songs) },
            onAppendToQueue = { onAppendAllSongs(songs) }
        )
    }

    if (confirmingBatchDelete) {
        PlaylistConfirmDialog(
            text = strings.playlists.batchDeleteHint(selectedPlaylistIds.size),
            confirmLabel = strings.playlists.delete,
            onConfirm = {
                confirmingBatchDelete = false
                PlaylistManager.deletePlaylists(selectedPlaylistIds.toList())
                selectingPlaylists = false
                selectedPlaylistIds = emptySet()
            },
            onDismiss = { confirmingBatchDelete = false }
        )
    }
    confirmingDelete?.let { item ->
        PlaylistConfirmDialog(
            text = strings.playlists.deleteHint(item.name),
            confirmLabel = strings.playlists.delete,
            onConfirm = { confirmingDelete = null; PlaylistManager.deletePlaylists(listOf(item.id)) },
            onDismiss = { confirmingDelete = null }
        )
    }
    PlaylistBatchDialog(playlistBatch, PlaylistManager::dismissBatch)

    BackHandler(enabled = selectingPlaylists) { selectingPlaylists = false; selectedPlaylistIds = emptySet() }
    LaunchedEffect(selectedCategory, playlistManagement) {
        if (selectedCategory != 2 || !playlistManagement) {
            selectingPlaylists = false
            selectedPlaylistIds = emptySet()
        }
    }

    val contentBackdrop = rememberSurfaceLayerBackdrop()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = strings.tabLibrary,
                backdrop = contentBackdrop,
                progressiveBlur = true,
            )
        }
    ) { innerPadding ->
        ResponsiveContent(
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop)
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (sessionExpired) {
                    SessionExpiredBanner(onRelogin = onRelogin)
                    Spacer(Modifier.height(NcrustSpacing.Xs))
                }
                TabRow(
                    tabs = categories,
                    selectedTabIndex = selectedCategory,
                    onTabSelected = { index ->
                        coroutineScope.launch { pagerState.animateScrollToPage(index) }
                    },
                    modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
                )
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) { category ->
                    when (category) {
                        0 -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (pendingSyncCount > 0) {
                                    PendingSyncNotice(
                                        message = strings.pendingSyncCount(pendingSyncCount),
                                        retryLabel = strings.retrySync,
                                        onRetry = {
                                            coroutineScope.launch {
                                                LibraryManager.retryPendingSync(context)
                                                reloadLocal()
                                            }
                                        }
                                    )
                                }
                                val likedIdCount = LibraryManager.getLikedSongIds(context).size
                                val playAllCount = if (likedIdCount > 0) likedIdCount else savedSongs.size
                                if (savedSongs.isEmpty() && likedIdCount == 0) {
                                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = strings.noSavedSongs,
                                            color = colors.onSurfaceVariantSummary,
                                            style = MiuixTheme.textStyles.body1,
                                        )
                                    }
                                } else {
                                    LibraryPlayAllRow(
                                        songCount = playAllCount,
                                        isLoading = isLoadingAllSongs,
                                        loadingLabel = if (loadingAllSongsTotal > 0) {
                                            strings.loadingSongsCount(loadingAllSongsTotal)
                                        } else {
                                            strings.loading
                                        },
                                        onClick = { startPlayAll() }
                                    )
                                    HorizontalDivider(color = colors.dividerLine)
                                    LazyColumn(
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        state = songListState,
                                        contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                                    ) {
                                        items(savedSongs, key = { it.id }) { song ->
                                            SongCard(
                                                song = song,
                                                style = SongCardStyle.LIST,
                                                onClick = { onSongClick(song) },
                                                onShowMenu = {
                                                    val actions = mutableListOf(
                                                        SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
                                                            LibraryManager.saveSong(context, song)
                                                            Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                                        },
                                                        SongMenuAction(Icons.Default.PlaylistPlay, strings.actionInsertNext) {
                                                            onSongInsertNext(song)
                                                        },
                                                        SongMenuAction(Icons.Default.PlaylistAdd, strings.actionAppendToQueue) {
                                                            onSongAppendToQueue(song)
                                                        },
                                                        SongMenuAction(Icons.Default.Delete, strings.actionRemoveFromLibrary) {
                                                            LibraryManager.removeSong(context, song.id)
                                                            reloadLocal()
                                                        }
                                                    )
                                                    if (LibraryManager.isSongPendingSync(context, song.id)) {
                                                        actions.add(
                                                            SongMenuAction(Icons.Default.Sync, strings.retrySync) {
                                                                coroutineScope.launch {
                                                                    LibraryManager.retryPendingSync(context)
                                                                    reloadLocal()
                                                                }
                                                            }
                                                        )
                                                    }
                                                    onShowSongMenu(song, actions)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (savedAlbums.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = strings.noSavedAlbums,
                                        color = colors.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.body1,
                                    )
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 152.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                                    verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                                    contentPadding = PaddingValues(
                                        start = NcrustSpacing.PageHorizontal,
                                        end = NcrustSpacing.PageHorizontal,
                                        top = NcrustSpacing.Sm,
                                        bottom = BottomOverlayInsetDp,
                                    ),
                                ) {
                                    items(savedAlbums, key = { it.albumId }) { album ->
                                        LibraryAlbumGridItem(
                                            album = album,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem(
                                                    fadeInSpec = tween(150, easing = NcrustMotion.StandardEasing),
                                                    placementSpec = tween(220, easing = NcrustMotion.StandardEasing),
                                                    fadeOutSpec = tween(120, easing = NcrustMotion.StandardEasing),
                                                ),
                                            onClick = { onAlbumClick(album.albumId) },
                                            onPlayAll = { onPlayAlbum(album.albumId) }
                                        )
                                    }
                                }
                            }
                        }

                        2 -> PlaylistCollectionContent(
                            collection = PlaylistCollection(playlists, playlistComplete),
                            ownerId = playlistOwnerId,
                            loading = isLoadingPlaylists,
                            error = playlistError,
                            management = playlistManagement,
                            onCreate = { PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.CREATE)) },
                            onRetry = { loadPlaylists() },
                            onOpen = onPlaylistClick,
                            selecting = selectingPlaylists,
                            selectedIds = selectedPlaylistIds,
                            onToggleSelect = { item ->
                                selectedPlaylistIds = if (item.id in selectedPlaylistIds) {
                                    selectedPlaylistIds - item.id
                                } else {
                                    selectedPlaylistIds + item.id
                                }
                            },
                            onLongPress = { item ->
                                if (selectingPlaylists) {
                                    if (item.isOwnedBy(playlistOwnerId)) {
                                        selectedPlaylistIds = if (item.id in selectedPlaylistIds) {
                                            selectedPlaylistIds - item.id
                                        } else {
                                            selectedPlaylistIds + item.id
                                        }
                                    }
                                } else {
                                    val manageable = playlistManagement && item.isOwnedBy(playlistOwnerId)
                                    onShowPlaylistMenu(
                                        PlaylistMenuTarget(item.id, item.name, item.coverImgUrl, item.trackCount),
                                        if (manageable) listOf(
                                            SongMenuAction(Icons.Default.Edit, strings.playlists.editInfo) {
                                                PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.EDIT, playlistId = item.id))
                                            },
                                            SongMenuAction(Icons.Default.Checklist, strings.playlists.selectMultiple) {
                                                selectedPlaylistIds = setOf(item.id)
                                                selectingPlaylists = true
                                            },
                                            SongMenuAction(Icons.Default.DeleteOutline, strings.playlists.delete) {
                                                confirmingDelete = item
                                            }
                                        ) else emptyList()
                                    )
                                }
                            },
                            onSelectAll = {
                                val ownedIds = playlists.filter { it.isOwnedBy(playlistOwnerId) }.map { it.id }.toSet()
                                selectedPlaylistIds = if (selectedPlaylistIds.containsAll(ownedIds)) emptySet() else ownedIds
                            },
                            onCancelSelect = { selectingPlaylists = false; selectedPlaylistIds = emptySet() },
                            onDeleteSelected = { if (selectedPlaylistIds.isNotEmpty()) confirmingBatchDelete = true }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryPlayAllRow(
    songCount: Int,
    isLoading: Boolean,
    loadingLabel: String,
    onClick: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayAllButton(
            modifier = Modifier.alpha(if (isLoading) 0.4f else 1f),
            size = 44.dp,
            onClick = { if (!isLoading) onClick() }
        )
        Spacer(Modifier.width(NcrustSpacing.Md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = strings.playAllButton,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = if (isLoading) loadingLabel else strings.songCountFormat(songCount),
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
            )
        }
        if (isLoading) {
            InfiniteProgressIndicator(size = 18.dp)
        }
    }
}

@Composable
private fun PendingSyncNotice(
    message: String,
    retryLabel: String,
    onRetry: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .clickable(onClick = onRetry)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = retryLabel,
                color = colors.primary,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun LibraryAlbumGridItem(
    album: AlbumInfo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlayAll: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(modifier = modifier.clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            NcrustArtwork(
                model = CoverUrls.small(album.picUrl),
                contentDescription = strings.albumCoverDesc,
                cornerRadius = NcrustRadius.Card,
                modifier = Modifier.fillMaxSize(),
            )
            PlayAllButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                onClick = onPlayAll
            )
        }
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Text(
            text = album.name,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = strings.albumArtistAndCount(album.artist, album.songCount),
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
