package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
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
import com.takahashirinta.ncrust.ui.components.artworkItems
import com.takahashirinta.ncrust.ui.components.isAwayFromTop
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberArtworkViewport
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
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val LibraryHeaderTag = "library-header"
internal const val LibraryPlayAllGlyphTag = "library-play-all-circle"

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
    val wideInset = if (LocalConfiguration.current.screenWidthDp >= NcrustSize.WideBreakpointDp) {
        NcrustSpacing.PageHorizontalWide
    } else {
        0.dp
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            // Block tap-through to rows behind the glass without consuming the controls' gestures.
            Column(Modifier.pointerInput(Unit) {}) {
                Box(Modifier.testTag(LibraryHeaderTag)) {
                    // The library controls determine the height; Miuix draws the progressive glass behind them.
                    GlassTopAppBar(
                        title = "",
                        isContentScrolled = isScrolled,
                        modifier = Modifier.matchParentSize(),
                        expandable = false,
                        backdrop = contentBackdrop,
                        progressiveBlur = true,
                        titleBlurRadius = 0.dp,
                    )
                    LibraryMovingHeader(
                        categories = categories,
                        selectedCategory = selectedCategory,
                        isScrolled = isScrolled,
                        fraction = headerFraction,
                        backdrop = contentBackdrop,
                        wideInset = wideInset,
                        playAllCount = if (selectedCategory == 0) playAllCount else 0,
                        onSelect = { index ->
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
                    SessionExpiredBanner(
                        onRelogin = onRelogin,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = wideInset),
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
                // Pager can precompose a page whose inner Lazy list already reports visible rows.
                val artworkPageActive = { pagerState.currentPage == category }
                val artworkPageScrolling = { pagerState.isScrollInProgress }
                when (category) {
                    0 -> {
                        if (playAllCount == 0) {
                            LibraryEmptyPage(strings.noSavedSongs, topPadding)
                        } else {
                            CompositionLocalProvider(LocalSongCardArtworkSources provides artworkSources) {
                                val artworkViewport = rememberArtworkViewport(songListState, artworkPageActive, artworkPageScrolling)
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = songListState,
                                    contentPadding = PaddingValues(top = topPadding, bottom = BottomOverlayInsetDp),
                                ) {
                                    item(key = "tracks-header") { HorizontalDivider(color = colors.dividerLine) }
                                    artworkItems(artworkViewport, savedSongs, key = { it.id }) { song ->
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
                            val artworkViewport = rememberArtworkViewport(albumGridState, artworkPageActive, artworkPageScrolling)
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
                                artworkItems(artworkViewport, savedAlbums, key = { it.albumId }) { album ->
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
                            artworkViewport = rememberArtworkViewport(playlistGridState, artworkPageActive, artworkPageScrolling),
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

private val LibraryExpandedPlaySize = 36.dp
private val LibraryCompactPlaySize = NcrustSize.IconSm

private fun compactLaneFraction(progress: Float): Float = (progress * 2f).coerceAtMost(1f)

@Composable
private fun LibraryMovingHeader(
    categories: List<String>,
    selectedCategory: Int,
    isScrolled: Boolean,
    fraction: State<Float>,
    backdrop: Backdrop?,
    wideInset: Dp,
    playAllCount: Int,
    onSelect: (Int) -> Unit,
    playAll: @Composable () -> Unit,
) {
    val strings = LocalStrings.current
    val styles = MiuixTheme.textStyles
    val titleStyle = styles.title3
    val playLabelStyle = styles.footnote1.copy(fontWeight = FontWeight.Medium)
    val playCountStyle = styles.footnote2
    val titleColor = MiuixTheme.colorScheme.onSurface
    val neutralTabColors = GlassTabRowDefaults.neutralColors()
    val tabColors = remember(neutralTabColors) {
        neutralTabColors.copy(pressedOverlayColor = neutralTabColors.pressedOverlayColor.copy(alpha = 0f))
    }
    val materialStrength = if (isScrolled) 1f else 0f
    val showPlayAll = playAllCount > 0
    val countLabel = if (showPlayAll) strings.songCountFormat(playAllCount) else ""
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelSizes = remember(categories, textMeasurer, styles.subtitle, styles.body2, density) {
        // Reserve room for both native label styles so selection cannot change the compact lanes.
        categories.flatMap { label ->
            listOf(styles.subtitle, styles.body2).map { style ->
                textMeasurer.measure(label, style = style, maxLines = 1).size
            }
        }
    }
    val titleWidth = remember(strings.tabLibrary, textMeasurer, titleStyle, density) {
        textMeasurer.measure(strings.tabLibrary, style = titleStyle, maxLines = 1).size.width
    }
    val playLabelWidth = remember(countLabel, strings.playAllButton, textMeasurer, playLabelStyle, playCountStyle, density) {
        if (showPlayAll) {
            maxOf(
                textMeasurer.measure(strings.playAllButton, style = playLabelStyle, maxLines = 1).size.width,
                textMeasurer.measure(countLabel, style = playCountStyle, maxLines = 1).size.width,
            )
        } else {
            0
        }
    }
    val tabGap = NcrustSpacing.Sm
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = wideInset + NcrustSpacing.PageHorizontal),
    ) {
        val width = constraints.maxWidth
        val touch = with(density) { NcrustSize.MinTouchTarget.roundToPx() }
        val gap = with(density) { NcrustSpacing.Xs.roundToPx() }
        val tabsWidth = with(density) {
            val tabWidth = maxOf(touch, labelSizes.maxOf { it.width } + GlassTabRowDefaults.TabPaddingHorizontal.roundToPx() * 2)
            tabWidth * categories.size + tabGap.roundToPx() * (categories.size - 1)
        }
        val expandedTabsWidth = minOf(width, tabsWidth + gap * 2 * categories.size)
        val tabHeight = with(density) {
            maxOf(touch, labelSizes.maxOf { it.height } + GlassTabRowDefaults.TabPaddingVertical.roundToPx() * 2).toDp()
        }
        val playWidth = if (showPlayAll) {
            with(density) { maxOf(touch, LibraryCompactPlaySize.roundToPx() + gap + playLabelWidth) }
        } else {
            0
        }
        val playBesideTabs = showPlayAll && tabsWidth + gap + playWidth <= width
        val oneRow = (!showPlayAll || playBesideTabs) &&
            titleWidth + gap + tabsWidth + (if (playBesideTabs) gap + playWidth else 0) <= width

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Text(
                    text = strings.tabLibrary,
                    modifier = Modifier.semantics { heading() },
                    color = titleColor,
                    fontSize = lerp(styles.title1.fontSize, titleStyle.fontSize, compactLaneFraction(fraction.value)),
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The same native pills handle both layouts. The scrollable variant has a fixed press tint.
                val tabStrip = if (tabsWidth > width) {
                    Modifier.horizontalScroll(rememberScrollState())
                        .width(with(density) { tabsWidth.toDp() })
                } else {
                    Modifier.fillMaxWidth()
                }
                GlassTabRow(
                    tabs = categories,
                    selectedIndex = selectedCategory,
                    onSelect = onSelect,
                    backdrop = backdrop,
                    modifier = tabStrip,
                    surfaceAlpha = materialStrength,
                    height = tabHeight,
                    tabGap = tabGap,
                    shadow = null,
                    colors = tabColors,
                )
                if (showPlayAll) playAll()
            },
        ) { measurables, constraints ->
            val progress = fraction.value
            // Finish resizing into separate horizontal lanes before joining rows.
            val across = compactLaneFraction(progress)
            val join = (progress * 2f - 1f).coerceAtLeast(0f)
            val expandedTitleInset = (TopAppBarDefaults.TitlePadding - NcrustSpacing.PageHorizontal)
                .roundToPx().coerceIn(0, width / 2)
            val titleX = lerp(expandedTitleInset, 0, across)
            val compactTabsX = if (oneRow) titleWidth + gap else 0
            val tabsX = lerp(0, compactTabsX, across)
            val compactTabsWidth = minOf(width, tabsWidth)
            val playX = lerp(0, if (playBesideTabs) width - playWidth else 0, across)
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val title = measurables[0].measure(childConstraints.copy(
                maxWidth = lerp(width - expandedTitleInset * 2, if (oneRow) titleWidth else width, across),
            ))
            val tabs = measurables[1].measure(childConstraints.copy(maxWidth = lerp(expandedTabsWidth, compactTabsWidth, across)))
            val play = measurables.getOrNull(2)?.measure(childConstraints.copy(maxWidth = width - playX))
            val playHeight = play?.height ?: 0
            val rowMinHeight = TopAppBarDefaults.CollapsedHeight.roundToPx()
            val controlsRowHeight = maxOf(
                rowMinHeight,
                tabs.height,
                if (playBesideTabs) playHeight else 0,
                if (oneRow) title.height else 0,
            )
            val compactTitleTop = if (oneRow) (controlsRowHeight - title.height) / 2 else 0
            val titleY = lerp(rowMinHeight, compactTitleTop, across)
            val stackedTabsTop = titleY + title.height + gap
            val stackedPlayTop = stackedTabsTop + tabs.height + gap
            val controlsTop = if (oneRow) 0 else title.height + gap
            val tabsY = lerp(stackedTabsTop, controlsTop + (controlsRowHeight - tabs.height) / 2, join)
            val playY = lerp(stackedPlayTop, controlsTop + if (playBesideTabs) {
                (controlsRowHeight - playHeight) / 2
            } else {
                controlsRowHeight + gap
            }, join)
            val stackedBottom = if (play != null) stackedPlayTop + playHeight else stackedTabsTop + tabs.height
            val compactBottom = controlsTop + controlsRowHeight + if (play != null && !playBesideTabs) gap + playHeight else 0
            val height = lerp(stackedBottom, compactBottom, join) + lerp(gap, 0, progress)
            layout(width, constraints.constrainHeight(height)) {
                title.placeRelative(titleX, titleY)
                tabs.placeRelative(tabsX, tabsY)
                play?.placeRelative(playX, playY)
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
    val progress = compactLaneFraction(fraction.value)
    val buttonSize = lerp(LibraryExpandedPlaySize, LibraryCompactPlaySize, progress)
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
            // Keep focus feedback on the circle without shrinking the full-width tap target.
            modifier = Modifier.size(buttonSize)
                .testTag(LibraryPlayAllGlyphTag)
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
        Spacer(Modifier.width(lerp(NcrustSpacing.Md, NcrustSpacing.Xs, progress)))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = strings.playAllButton,
                color = colors.onSurface,
                fontSize = lerp(styles.body1.fontSize, styles.footnote1.fontSize, progress),
                fontWeight = FontWeight.Medium,
                style = styles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isLoading) loadingLabel else strings.songCountFormat(songCount),
                color = colors.onSurfaceVariantSummary,
                fontSize = lerp(styles.footnote1.fontSize, styles.footnote2.fontSize, progress),
                style = styles.footnote2,
                maxLines = if (isLoading) 2 else 1,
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
