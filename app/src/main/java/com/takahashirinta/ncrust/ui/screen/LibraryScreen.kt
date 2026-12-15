package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.account.SessionMonitor
import com.takahashirinta.ncrust.account.SessionState
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.AlbumInfo
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.playlist.NetworkPlaylistGateway
import com.takahashirinta.ncrust.playlist.PlaylistCollection
import com.takahashirinta.ncrust.playlist.PlaylistLibrary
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
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustMotion
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBarState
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
    val epoch = RetrofitClient.sessionEpoch()
    fun isCurrentSession() = epoch == RetrofitClient.sessionEpoch()

    var savedSongs by remember { mutableStateOf(LibraryManager.getSavedSongs(context)) }
    var savedAlbums by remember { mutableStateOf(LibraryManager.getSavedAlbums(context)) }
    var pendingSyncCount by remember { mutableIntStateOf(0) }
    val categories = listOf(strings.categoryTracks, strings.categoryAlbums, strings.categoryPlaylists)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { categories.size })
    val selectedCategory = pagerState.currentPage

    var playlistLibrary by remember(epoch) { mutableStateOf(ContentCache.getLibraryPlaylists(epoch)) }
    val playlistRevision by PlaylistManager.revision.collectAsState()
    val playlistManagement by PlaylistManager.enabled.collectAsState()
    var playlistRetry by remember(epoch) { mutableIntStateOf(0) }
    // 每次请求持有独立的 loading 状态，旧请求在 finally 结束时不会关掉新请求的 loader。
    var isLoadingPlaylists by remember(epoch, refreshTrigger, selectedCategory, playlistRevision, playlistRetry) {
        mutableStateOf(selectedCategory == 2)
    }
    var playlistError by remember(epoch) { mutableStateOf<String?>(null) }

    var selectingPlaylists by remember(epoch) { mutableStateOf(false) }
    var selectedPlaylistIds by remember(epoch) { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmingBatchDelete by remember(epoch) { mutableStateOf(false) }
    var confirmingDelete by remember(epoch) { mutableStateOf<PlaylistApi.PlaylistInfo?>(null) }
    val playlistBatch by PlaylistManager.batch.collectAsState()

    fun togglePlaylistSelection(id: Long) {
        selectedPlaylistIds = if (id in selectedPlaylistIds) selectedPlaylistIds - id else selectedPlaylistIds + id
    }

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

    LaunchedEffect(epoch, refreshTrigger, selectedCategory, playlistRevision, playlistRetry) {
        if (selectedCategory != 2 || !isCurrentSession()) return@LaunchedEffect
        playlistError = null
        try {
            if (!CookieManager.hasCookie(context)) {
                playlistError = strings.notLoggedInForPlaylists
                return@LaunchedEffect
            }
            val gateway = NetworkPlaylistGateway(RetrofitClient.getCookie().orEmpty())
            val ownerId = gateway.userId()
            ensureActive()
            if (!isCurrentSession()) return@LaunchedEffect
            val collection = gateway.collection(ownerId)
            ensureActive()
            if (!isCurrentSession()) return@LaunchedEffect
            val result = PlaylistLibrary(ownerId, collection)
            if (collection.complete) {
                ContentCache.putLibraryPlaylists(epoch, result)
                PlaylistManager.publishLibrary(ownerId, collection, RetrofitClient.getCookie().orEmpty())
                playlistLibrary = result
            } else {
                // 首次加载可展示已取到的部分；部分结果不能替换最近一次完整快照。
                if (playlistLibrary?.collection?.complete != true) playlistLibrary = result
                playlistError = strings.playlists.incomplete
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            ensureActive()
            if (isCurrentSession()) {
                playlistError = if (!CookieManager.hasCookie(context)) {
                    strings.notLoggedInForPlaylists
                } else {
                    strings.loadFailed(e.message)
                }
            }
        } finally {
            isLoadingPlaylists = false
        }
    }

    fun reloadLocal() {
        savedSongs = LibraryManager.getSavedSongs(context)
        savedAlbums = LibraryManager.getSavedAlbums(context)
        pendingSyncCount = LibraryManager.getPendingSyncSongIds(context).size
    }

    LaunchedEffect(selectedCategory, playlistRevision, epoch) { reloadLocal() }

    // 首次挂载（包括已经有登录触发值时）和后续重新登录走同一入口，页内不会并发发两次。
    LaunchedEffect(epoch, refreshTrigger) {
        if (!isCurrentSession()) return@LaunchedEffect
        LibraryManager.refreshFromCloud(context)
        ensureActive()
        if (isCurrentSession()) reloadLocal()
    }

    val songListState = rememberLazyListState()
    val albumGridState = rememberLazyGridState()
    val playlistGridState = rememberLazyGridState()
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
                if (isCurrentSession()) PlaylistManager.deletePlaylists(selectedPlaylistIds.toList())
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
            onConfirm = {
                confirmingDelete = null
                if (isCurrentSession()) PlaylistManager.deletePlaylists(listOf(item.id))
            },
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

    val isScrolled by remember(selectedCategory, songListState, albumGridState, playlistGridState) {
        derivedStateOf {
            when (selectedCategory) {
                0 -> songListState.canScrollBackward || songListState.firstVisibleItemIndex > 0 ||
                    songListState.firstVisibleItemScrollOffset > 0
                1 -> albumGridState.isAwayFromTop()
                else -> playlistGridState.isAwayFromTop()
            }
        }
    }
    val appBarState = remember { TopAppBarState(0f, 0f, 0f) }
    val scrollBehavior = MiuixScrollBehavior(state = appBarState)
    val collapseFraction = animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = NcrustMotion.coverFade(),
        label = "LibraryTitleCollapse",
    )
    LaunchedEffect(appBarState, collapseFraction) {
        // 用当前页真实位置驱动 Miuix 标题；中途反向滚动不会提前拉出大标题。
        snapshotFlow { appBarState.heightOffsetLimit * collapseFraction.value }
            .collect { appBarState.heightOffset = it }
    }

    Scaffold(
        containerColor = colors.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            // 列表视口从页签下方开始，这里不采样整体下移的 Pager，避免顶部残影。
            TopAppBar(title = strings.tabLibrary, scrollBehavior = scrollBehavior)
        },
    ) { innerPadding ->
        ResponsiveContent(
            modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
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
                                    state = albumGridState,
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

                        2 -> {
                            val library = playlistLibrary
                            val collection = library?.collection ?: PlaylistCollection(emptyList(), complete = false)
                            val ownerId = library?.ownerId ?: 0L
                            PlaylistCollectionContent(
                                collection = collection,
                                ownerId = ownerId,
                                loading = isLoadingPlaylists,
                                error = playlistError,
                                management = playlistManagement,
                                onCreate = {
                                    if (isCurrentSession()) PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.CREATE))
                                },
                                onRetry = { if (isCurrentSession() && !isLoadingPlaylists) playlistRetry++ },
                                onOpen = { if (isCurrentSession()) onPlaylistClick(it) },
                                selecting = selectingPlaylists,
                                selectedIds = selectedPlaylistIds,
                                onToggleSelect = { if (isCurrentSession()) togglePlaylistSelection(it.id) },
                                onLongPress = longPress@{ item ->
                                    if (!isCurrentSession()) return@longPress
                                    if (selectingPlaylists) {
                                        if (item.isOwnedBy(ownerId)) togglePlaylistSelection(item.id)
                                    } else {
                                        val manageable = playlistManagement && item.isOwnedBy(ownerId)
                                        onShowPlaylistMenu(
                                            PlaylistMenuTarget(item.id, item.name, item.coverImgUrl, item.trackCount),
                                            if (manageable) listOf(
                                                SongMenuAction(Icons.Default.Edit, strings.playlists.editInfo) {
                                                    if (isCurrentSession()) {
                                                        PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.EDIT, playlistId = item.id))
                                                    }
                                                },
                                                SongMenuAction(Icons.Default.Checklist, strings.playlists.selectMultiple) {
                                                    if (isCurrentSession()) {
                                                        selectedPlaylistIds = setOf(item.id)
                                                        selectingPlaylists = true
                                                    }
                                                },
                                                SongMenuAction(Icons.Default.DeleteOutline, strings.playlists.delete) {
                                                    if (isCurrentSession()) confirmingDelete = item
                                                }
                                            ) else emptyList()
                                        )
                                    }
                                },
                                onSelectAll = {
                                    if (isCurrentSession()) {
                                        val ownedIds = collection.items.filter { it.isOwnedBy(ownerId) }.map { it.id }.toSet()
                                        selectedPlaylistIds = if (selectedPlaylistIds.containsAll(ownedIds)) emptySet() else ownedIds
                                    }
                                },
                                onCancelSelect = { selectingPlaylists = false; selectedPlaylistIds = emptySet() },
                                onDeleteSelected = {
                                    if (isCurrentSession() && selectedPlaylistIds.isNotEmpty()) confirmingBatchDelete = true
                                },
                                gridState = playlistGridState,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 首次布局前 canScrollBackward 还未更新，索引和偏移可反映从 Tab 恢复的位置。
private fun LazyGridState.isAwayFromTop(): Boolean =
    canScrollBackward || firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0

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
