package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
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
import com.takahashirinta.ncrust.ui.components.LocalSongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.PlayAllButton
import com.takahashirinta.ncrust.ui.components.PlayAllDialogState
import com.takahashirinta.ncrust.ui.components.PlaylistBatchDialog
import com.takahashirinta.ncrust.ui.components.PlaylistCollectionContent
import com.takahashirinta.ncrust.ui.components.PlaylistConfirmDialog
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.SessionExpiredBanner
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.isAwayFromTop
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberListPositionHeaderFraction
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.player.SongArtworkVisibility
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val LibraryHeaderTag = "library-header"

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
    val motion = LocalMotion.current
    val colors = MiuixTheme.colorScheme
    val sessionState by SessionMonitor.state.collectAsState()
    val sessionExpired = sessionState is SessionState.Expired
    val epoch = RetrofitClient.sessionEpoch()
    fun isCurrentSession() = epoch == RetrofitClient.sessionEpoch()

    var savedSongs by remember { mutableStateOf(LibraryManager.getSavedSongs(context)) }
    var savedAlbums by remember { mutableStateOf(LibraryManager.getSavedAlbums(context)) }
    val categories = listOf(strings.categoryTracks, strings.categoryAlbums, strings.libraryPlaylistsFilter)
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
    var playAllSongs by remember(epoch) { mutableStateOf<List<SongItem>?>(null) }
    val dialog = remember(epoch) { PlayAllDialogState() }
    val artworkSources = remember { SongCardArtworkSources() }

    fun startPlayAll() {
        if (isLoadingAllSongs || dialog.isOpen) return
        coroutineScope.launch {
            isLoadingAllSongs = true
            try {
                val expected = LibraryManager.getLikedSongIds(context).size
                loadingAllSongsTotal = expected
                val songs = LibraryManager.loadAllLikedSongs(context)
                if (!isCurrentSession()) return@launch
                if (songs.isEmpty()) {
                    Toast.makeText(context, strings.noSavedSongs, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (expected > songs.size) {
                    Toast.makeText(context, strings.playAllPartial(expected - songs.size), Toast.LENGTH_LONG).show()
                }
                playAllSongs = songs
                dialog.open()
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
        // Index zero belongs to the divider, not a song.
        snapshotFlow { songListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.minus(1) ?: -1 }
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
        dialog.Content(
            songCount = songs.size,
            prepareReplace = {
                {
                    if (isCurrentSession()) {
                        val first = songs.firstOrNull().takeIf {
                            pagerState.currentPage == 0 && pagerState.settledPage == 0
                        }
                        artworkSources.playFrom(first) { onPlayAllSongs(songs) }
                    }
                }
            },
            onInsertNext = { onInsertAllSongsNext(songs) },
            onAppendToQueue = { onAppendAllSongs(songs) },
            onClosed = { playAllSongs = null },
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
                0 -> songListState.isAwayFromTop()
                1 -> albumGridState.isAwayFromTop()
                else -> playlistGridState.isAwayFromTop()
            }
        }
    }
    val headerFraction = rememberListPositionHeaderFraction(isScrolled)
    val contentBackdrop = rememberSurfaceLayerBackdrop()
    val playAllCount = LibraryManager.getLikedSongIds(context).size.takeIf { it > 0 } ?: savedSongs.size

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            // Block tap-through to rows behind the glass without consuming the controls' gestures.
            Column(Modifier.pointerInput(Unit) {}) {
                Box(Modifier.testTag(LibraryHeaderTag)) {
                    // The moving controls own the height; Miuix renders the same band as Home behind them.
                    GlassTopAppBar(
                        title = "",
                        isContentScrolled = isScrolled,
                        modifier = Modifier.matchParentSize(),
                        expandable = false,
                        backdrop = contentBackdrop,
                        progressiveBlur = true,
                        titleBlurRadius = 0.dp,
                        buttonShadow = null,
                    )
                    LibraryMovingHeader(
                        title = strings.tabLibrary,
                        categories = categories,
                        selectedCategory = selectedCategory,
                        fraction = headerFraction,
                        showPlayAll = selectedCategory == 0 && playAllCount > 0,
                        onTabSelected = { index ->
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = index,
                                    animationSpec = motion.tween(MotionTransition.PanelEnter),
                                )
                            }
                        },
                        playAll = {
                            LibraryPlayAllRow(
                                songCount = playAllCount,
                                isLoading = isLoadingAllSongs,
                                loadingLabel = if (loadingAllSongsTotal > 0) {
                                    strings.loadingSongsCount(loadingAllSongsTotal)
                                } else {
                                    strings.loading
                                },
                                fraction = headerFraction,
                                onClick = { startPlayAll() },
                            )
                        },
                    )
                }
                if (sessionExpired) {
                    // Keep the banner out of the lazy item order so session changes never re-anchor any list.
                    val wide = LocalConfiguration.current.screenWidthDp >= NcrustSize.WideBreakpointDp
                    SessionExpiredBanner(
                        onRelogin = onRelogin,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = if (wide) NcrustSpacing.PageHorizontalWide else 0.dp),
                    )
                    Spacer(Modifier.height(NcrustSpacing.Xs))
                }
            }
        },
    ) { innerPadding ->
        val topPadding = innerPadding.calculateTopPadding()
        ResponsiveContent(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surface)
                .optionalLayerBackdrop(contentBackdrop)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
        ) {
            // Pad the list contents, not the viewport, so all three pages can scroll behind the glass.
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { category ->
                when (category) {
                    0 -> {
                        if (playAllCount == 0) {
                            LibraryEmptyPage(strings.noSavedSongs, topPadding)
                        } else {
                            CompositionLocalProvider(LocalSongCardArtworkSources provides artworkSources) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = songListState,
                                    contentPadding = PaddingValues(top = topPadding, bottom = BottomOverlayInsetDp),
                                ) {
                                    item(key = "tracks-header") { HorizontalDivider(color = colors.dividerLine) }
                                    items(savedSongs, key = { it.id }) { song ->
                                        SongArtworkVisibility({
                                            // Rows may now be partially behind the header, not only clipped by the list.
                                            songListState.layoutInfo.visibleItemsInfo.any { it.key == song.id && it.offset >= 0 }
                                        }) {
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
                    }

                    1 -> {
                        if (savedAlbums.isEmpty()) {
                            LibraryEmptyPage(strings.noSavedAlbums, topPadding)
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
                                    top = topPadding + NcrustSpacing.Sm,
                                    bottom = BottomOverlayInsetDp,
                                ),
                            ) {
                                items(savedAlbums, key = { it.albumId }) { album ->
                                    LibraryAlbumGridItem(
                                        album = album,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                fadeInSpec = motion.tween(MotionTransition.ItemEnter),
                                                placementSpec = motion.tween(MotionTransition.ItemPlacement),
                                                fadeOutSpec = motion.tween(MotionTransition.ItemExit),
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
                            topPadding = topPadding,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyPage(message: String, topPadding: Dp) {
    Box(Modifier.fillMaxSize().padding(top = topPadding), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body1,
        )
    }
}

@Composable
private fun LibraryMovingHeader(
    title: String,
    categories: List<String>,
    selectedCategory: Int,
    fraction: State<Float>,
    showPlayAll: Boolean,
    onTabSelected: (Int) -> Unit,
    playAll: @Composable () -> Unit,
) {
    val wide = LocalConfiguration.current.screenWidthDp >= NcrustSize.WideBreakpointDp
    val wideInset = if (wide) NcrustSpacing.PageHorizontalWide else 0.dp
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = wideInset),
        content = {
            LibraryHeaderTitle(title, fraction)
            LibraryHeaderTabs(categories, selectedCategory, fraction, onTabSelected)
            if (showPlayAll) playAll()
        },
    ) { measurables, constraints ->
        val progress = fraction.value
        // First move into disjoint horizontal lanes, then bring the rows together without overlapping hit targets.
        val across = (progress * 2f).coerceAtMost(1f)
        val join = (progress * 2f - 1f).coerceAtLeast(0f)
        val width = constraints.maxWidth
        val compactInset = NcrustSpacing.Sm.roundToPx()
        val gap = NcrustSpacing.Xs.roundToPx()
        val touch = NcrustSize.MinTouchTarget.roundToPx()
        val compactWidth = (width - 2 * compactInset).coerceAtLeast(0)
        val oneRow = compactWidth >= 304.dp.roundToPx() && fontScale <= 1.3f
        val playBesideTabs = showPlayAll && (oneRow || compactWidth >= 248.dp.roundToPx())
        val playWidth = when {
            !showPlayAll -> 0
            playBesideTabs -> (compactWidth * 0.32f).toInt().coerceIn(touch, 176.dp.roundToPx())
            else -> compactWidth
        }
        val titleLane = if (oneRow) {
            (compactWidth - playWidth - categories.size * touch - 2 * gap).coerceIn(touch, 76.dp.roundToPx())
        } else {
            compactWidth
        }
        // A one-character title should not reserve the same lane as a long translation.
        val compactTitleWidth = if (oneRow) {
            measurables[0].maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(titleLane)
        } else {
            titleLane
        }
        val compactTabsStart = if (oneRow) compactInset + compactTitleWidth + gap else compactInset
        val compactTabsEnd = width - compactInset - (if (playBesideTabs) playWidth + gap else 0)
        val expandedInset = NcrustSpacing.PageHorizontal.roundToPx()
        val titleX = lerp(TopAppBarDefaults.TitlePadding.roundToPx(), compactInset, across)
        val tabsX = lerp(expandedInset, compactTabsStart, across)
        val tabsEnd = lerp(width - expandedInset, compactTabsEnd, across)
        val playX = lerp(expandedInset, width - compactInset - playWidth, across)
        val playEnd = lerp(width - expandedInset, width - compactInset, across)
        val titlePlaceable = measurables[0].measure(
            Constraints(maxWidth = lerp((width - 2 * titleX).coerceAtLeast(0), compactTitleWidth, across)),
        )
        val tabs = measurables[1].measure(Constraints.fixedWidth((tabsEnd - tabsX).coerceAtLeast(0)))
        val play = measurables.getOrNull(2)?.measure(Constraints.fixedWidth((playEnd - playX).coerceAtLeast(0)))
        val playHeight = play?.height ?: 0
        val leadRowHeight = if (oneRow) {
            val minRowHeight = if (showPlayAll) 64.dp else 56.dp
            maxOf(minRowHeight.roundToPx(), titlePlaceable.height, tabs.height, playHeight)
        } else {
            maxOf(32.dp.roundToPx(), titlePlaceable.height)
        }
        val actionRowHeight = if (oneRow) leadRowHeight else maxOf(tabs.height, playHeight)
        val stackedTop = lerp(TopAppBarDefaults.CollapsedHeight.roundToPx(), 24.dp.roundToPx(), across)
        val stackedTabsTop = stackedTop + titlePlaceable.height + gap
        val stackedPlayTop = stackedTabsTop + tabs.height + gap
        val compactTabsTop = (if (oneRow) 0 else leadRowHeight) + (actionRowHeight - tabs.height) / 2
        val compactPlayTop = when {
            oneRow -> (leadRowHeight - playHeight) / 2
            playBesideTabs -> leadRowHeight + (actionRowHeight - playHeight) / 2
            else -> compactTabsTop + tabs.height + gap
        }
        val titleY = lerp(stackedTop, (leadRowHeight - titlePlaceable.height) / 2, join)
        val tabsY = lerp(stackedTabsTop, compactTabsTop, join)
        val playY = lerp(stackedPlayTop, compactPlayTop, join)
        val height = maxOf(titleY + titlePlaceable.height, tabsY + tabs.height, if (play != null) playY + playHeight else 0)
        val bottomPadding = lerp(gap, 0, progress)
        layout(width, constraints.constrainHeight(maxOf(height + bottomPadding, leadRowHeight))) {
            titlePlaceable.placeRelative(titleX, titleY)
            tabs.placeRelative(tabsX, tabsY)
            play?.placeRelative(playX, playY)
        }
    }
}

@Composable
private fun LibraryHeaderTitle(title: String, fraction: State<Float>) {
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
}

@Composable
private fun LibraryHeaderTabs(
    categories: List<String>,
    selectedCategory: Int,
    fraction: State<Float>,
    onTabSelected: (Int) -> Unit,
) {
    val progress = fraction.value
    val colors = MiuixTheme.colorScheme
    val rounding = lerp(12.dp, 9.dp, progress)
    val indication = LocalIndication.current
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(lerp(8.dp, 0.dp, progress)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        categories.forEachIndexed { index, label ->
            val selected = index == selectedCategory
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.weight(1f).heightIn(min = NcrustSize.MinTouchTarget)
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onTabSelected(index) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // Keep the full touch target, but draw feedback only inside the visible pill.
                Box(
                    modifier = Modifier.matchParentSize()
                        .padding(vertical = lerp(3.dp, 8.dp, progress))
                        .then(if (selected) {
                            Modifier.squircleBackground(colors.surfaceContainer, rounding)
                        } else {
                            Modifier.squircleBorder(lerp(1.dp, 0.dp, progress), colors.outline, rounding)
                        })
                        .squircleClip(rounding)
                        .indication(interactionSource, indication),
                )
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = lerp(6.dp, 2.dp, progress)),
                    fontSize = lerp(MiuixTheme.textStyles.body1.fontSize, MiuixTheme.textStyles.footnote1.fontSize, progress),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) colors.onBackground else colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LibraryPlayAllRow(
    songCount: Int,
    isLoading: Boolean,
    loadingLabel: String,
    fraction: State<Float>,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val progress = fraction.value
    val buttonSize = lerp(44.dp, 24.dp, progress)
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = NcrustSize.MinTouchTarget),
        enabled = !isLoading,
        cornerRadius = 0.dp,
        insideMargin = PaddingValues(vertical = lerp(NcrustSpacing.Sm, 0.dp, progress)),
        colors = ButtonDefaults.buttonColors(color = Color.Transparent, disabledColor = Color.Transparent),
        interactionSource = interactionSource,
        indication = null,
    ) {
        Box(
            // The label remains tappable, but only the round play surface shows the press.
            modifier = Modifier.size(buttonSize)
                .clip(CircleShape)
                .background(colors.primary)
                .indication(interactionSource, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                InfiniteProgressIndicator(size = buttonSize * 0.54f, color = colors.onPrimary)
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = colors.onPrimary,
                    modifier = Modifier.size(buttonSize * 0.54f))
            }
        }
        Spacer(Modifier.width(lerp(NcrustSpacing.Md, 4.dp, progress)))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = strings.playAllButton,
                color = colors.onSurface,
                fontSize = lerp(styles.body1.fontSize, styles.footnote1.fontSize, progress),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isLoading) loadingLabel else strings.songCountFormat(songCount),
                color = colors.onSurfaceVariantSummary,
                fontSize = lerp(styles.footnote1.fontSize, styles.footnote2.fontSize, progress),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
