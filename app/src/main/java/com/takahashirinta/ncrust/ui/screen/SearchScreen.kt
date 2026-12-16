package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.library.SearchHistoryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumItem
import com.takahashirinta.ncrust.network.model.ArtistItem
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.components.AlbumSearchItem
import com.takahashirinta.ncrust.ui.components.ArtistSearchItem
import com.takahashirinta.ncrust.ui.components.LocalOverlayBackdrop
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.PlaylistArtwork
import com.takahashirinta.ncrust.ui.components.PlaylistMenuTarget
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.artworkItems
import com.takahashirinta.ncrust.ui.components.isAwayFromTop
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberArtworkViewport
import com.takahashirinta.ncrust.ui.components.rememberListPositionTopBar
import com.takahashirinta.ncrust.ui.components.rememberOverlayDismissFinished
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.player.SongArtworkVisibility
import com.takahashirinta.ncrust.ui.player.rememberSongArtworkSource
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.viewmodel.SearchViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class BatchQueueAction { PLAY_NOW, INSERT_NEXT, APPEND }

@Composable
fun SearchScreen(
    onSongClick: (SongItem) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onPlaylistClick: (PlaylistMenuTarget) -> Unit = {},
    onShowPlaylistMenu: (PlaylistMenuTarget) -> Unit = {},
    onInsertNext: (SongItem) -> Unit = {},
    onAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> },
    onAlbumBatch: (albumId: Long, action: BatchQueueAction) -> Unit = { _, _ -> },
    onArtistBatch: (artistName: String, action: BatchQueueAction) -> Unit = { _, _ -> },
    themeIndex: Int = 0
) {
    val viewModel: SearchViewModel = viewModel()
    val query by viewModel.query.collectAsState()
    val songs by viewModel.songs.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val currentType by viewModel.currentType.collectAsState()
    val context = LocalContext.current
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val categories = listOf(
        strings.searchCategoryTracks,
        strings.searchCategoryAlbums,
        strings.searchCategoryArtists,
        strings.searchCategoryPlaylists,
    )

    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun dismissKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    DisposableEffect(Unit) {
        onDispose { keyboard?.hide() }
    }

    var songHistory by remember { mutableStateOf(SearchHistoryManager.getSongs(context)) }
    var albumHistory by remember { mutableStateOf(SearchHistoryManager.getAlbums(context)) }
    var artistHistory by remember { mutableStateOf(SearchHistoryManager.getArtists(context)) }
    var playlistHistory by remember { mutableStateOf(SearchHistoryManager.getPlaylists(context)) }

    fun refreshHistory() {
        songHistory = SearchHistoryManager.getSongs(context)
        albumHistory = SearchHistoryManager.getAlbums(context)
        artistHistory = SearchHistoryManager.getArtists(context)
        playlistHistory = SearchHistoryManager.getPlaylists(context)
    }

    LaunchedEffect(query) {
        if (query.isEmpty()) refreshHistory()
    }

    val showHistory = query.isEmpty() &&
        (songHistory.isNotEmpty() || albumHistory.isNotEmpty() || artistHistory.isNotEmpty() || playlistHistory.isNotEmpty())
    val searchContentState = when {
        showHistory -> SearchContentState.History
        query.isNotEmpty() -> SearchContentState.Results
        else -> SearchContentState.Empty
    }
    val hasResults = when (currentType) {
        1 -> songs.isNotEmpty()
        10 -> albums.isNotEmpty()
        100 -> artists.isNotEmpty()
        1000 -> playlists.isNotEmpty()
        else -> false
    }
    val activeContentState = rememberUpdatedState(searchContentState)
    val historyListState = rememberLazyListState()
    // Categories never share a position; a cleared result set starts at the top again.
    val resultListState = key(currentType, hasResults) { rememberLazyListState() }
    val historyArtwork = rememberArtworkViewport(historyListState, isActive = { activeContentState.value == SearchContentState.History })
    val resultArtwork = rememberArtworkViewport(resultListState, isActive = { activeContentState.value == SearchContentState.Results })
    val isContentScrolled by remember(searchContentState, historyListState, resultListState, hasResults) {
        derivedStateOf {
            when (searchContentState) {
                SearchContentState.History -> historyListState.isAwayFromTop()
                SearchContentState.Results -> hasResults && resultListState.isAwayFromTop()
                SearchContentState.Empty -> false
            }
        }
    }
    val scrollBehavior = rememberListPositionTopBar(isContentScrolled)
    val contentBackdrop = rememberSurfaceLayerBackdrop()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = strings.tabSearch,
                isContentScrolled = isContentScrolled,
                backdrop = contentBackdrop,
                progressiveBlur = true,
                scrollBehavior = scrollBehavior,
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop)
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            val suggestionSource = remember(songHistory, albumHistory, artistHistory, playlistHistory) {
                buildList {
                    addAll(songHistory.map { it.title })
                    addAll(albumHistory.map { it.title })
                    addAll(artistHistory.map { it.title })
                    addAll(playlistHistory.map { it.title })
                }.distinct()
            }
            val suggestions = remember(query, suggestionSource) {
                val trimmed = query.trim()
                if (trimmed.isEmpty()) {
                    emptyList()
                } else {
                    suggestionSource
                        .filter { it.contains(trimmed, ignoreCase = true) && !it.equals(trimmed, ignoreCase = true) }
                        .take(5)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Sm),
                contentAlignment = Alignment.Center,
            ) {
                Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                    TextField(
                        value = query,
                        onValueChange = { viewModel.onQueryChanged(it) },
                        label = strings.searchPlaceholder,
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        cornerRadius = NcrustRadius.Card,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = colors.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .padding(start = NcrustSpacing.Md)
                                    .size(20.dp),
                            )
                        },
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = NcrustSpacing.Xs),
                            ) {
                                if (isLoading) {
                                    InfiniteProgressIndicator(size = 18.dp)
                                    Spacer(Modifier.width(4.dp))
                                }
                                if (query.isNotEmpty()) {
                                    SearchClearButton(
                                        onClick = viewModel::clearQuery,
                                        modifier = Modifier.size(NcrustSize.MinTouchTarget),
                                        contentDescription = strings.clearSearchButton,
                                    )
                                }
                            }
                        },
                    )
                    if (suggestions.isNotEmpty()) {
                        Spacer(Modifier.height(NcrustSpacing.Xs))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = NcrustRadius.Card,
                            insideMargin = PaddingValues(vertical = NcrustSpacing.Xs),
                        ) {
                            suggestions.forEachIndexed { idx, suggestion ->
                                if (idx > 0) HorizontalDivider(color = colors.dividerLine)
                                Surface(
                                    onClick = {
                                        viewModel.onQueryChanged(suggestion)
                                        dismissKeyboard()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color.Transparent,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = NcrustSpacing.Lg, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = null,
                                            tint = colors.onSurfaceVariantSummary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(NcrustSpacing.Sm))
                                        Text(
                                            text = suggestion,
                                            color = colors.onSurface,
                                            style = MiuixTheme.textStyles.body2,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                Crossfade(
                    targetState = searchContentState,
                    animationSpec = LocalMotion.current.tween(MotionTransition.ContentFade),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxHeight(),
                    label = "SearchContentCrossfade"
                ) { state ->
                    when (state) {
                        SearchContentState.History -> SongArtworkVisibility(isVisible = { activeContentState.value == state }) {
                            LazyColumn(
                                state = historyListState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                            ) {
                                if (songHistory.isNotEmpty()) {
                                    item {
                                        SearchHistorySectionHeader(
                                            title = strings.searchCategoryTracks,
                                            onClear = {
                                                SearchHistoryManager.clearSection(context, SearchHistoryManager.TYPE_SONG)
                                                refreshHistory()
                                            },
                                            clearLabel = strings.searchHistoryClear
                                        )
                                    }
                                    artworkItems(historyArtwork, songHistory, key = { "s_${it.id}" }) { item ->
                                        val song = item.toSongItem()
                                        val source = rememberSongArtworkSource(song, NcrustRadius.Sm)
                                        val play = { source.onClick { onSongClick(song) } }
                                        SearchHistoryItemCard(
                                            item = item,
                                            onClick = play,
                                            onPlayFromMenu = play,
                                            artworkSource = source,
                                            menuItems = listOf(
                                                DropdownItem(text = strings.actionInsertNext, onClick = { onInsertNext(song) }),
                                                DropdownItem(
                                                    text = strings.actionAddToLibrary,
                                                    onClick = {
                                                        LibraryManager.saveSong(context, song)
                                                        Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                                    },
                                                ),
                                                DropdownItem(
                                                    text = strings.searchHistoryDelete,
                                                    onClick = {
                                                        SearchHistoryManager.remove(context, SearchHistoryManager.TYPE_SONG, item.id)
                                                        refreshHistory()
                                                    },
                                                ),
                                            ),
                                        )
                                    }
                                }

                                if (albumHistory.isNotEmpty()) {
                                    item {
                                        SearchHistorySectionHeader(
                                            title = strings.searchCategoryAlbums,
                                            onClear = {
                                                SearchHistoryManager.clearSection(context, SearchHistoryManager.TYPE_ALBUM)
                                                refreshHistory()
                                            },
                                            clearLabel = strings.searchHistoryClear
                                        )
                                    }
                                    artworkItems(historyArtwork, albumHistory, key = { "a_${it.id}" }) { item ->
                                        SearchHistoryItemCard(
                                            item = item,
                                            onClick = { onAlbumClick(item.id) },
                                            menuItems = listOf(
                                                DropdownItem(text = strings.albumDetailTitle, onClick = { onAlbumClick(item.id) }),
                                                DropdownItem(
                                                    text = strings.searchHistoryDelete,
                                                    onClick = {
                                                        SearchHistoryManager.remove(context, SearchHistoryManager.TYPE_ALBUM, item.id)
                                                        refreshHistory()
                                                    },
                                                ),
                                            ),
                                        )
                                    }
                                }

                                if (artistHistory.isNotEmpty()) {
                                    item {
                                        SearchHistorySectionHeader(
                                            title = strings.searchCategoryArtists,
                                            onClear = {
                                                SearchHistoryManager.clearSection(context, SearchHistoryManager.TYPE_ARTIST)
                                                refreshHistory()
                                            },
                                            clearLabel = strings.searchHistoryClear
                                        )
                                    }
                                    artworkItems(historyArtwork, artistHistory, key = { "r_${it.id}" }) { item ->
                                        SearchHistoryItemCard(
                                            item = item,
                                            onClick = { dismissKeyboard(); onArtistClick(item.id) },
                                            menuItems = listOf(
                                                DropdownItem(
                                                    text = strings.artistDetailTitle,
                                                    onClick = { dismissKeyboard(); onArtistClick(item.id) },
                                                ),
                                                DropdownItem(
                                                    text = strings.searchHistoryDelete,
                                                    onClick = {
                                                        SearchHistoryManager.remove(context, SearchHistoryManager.TYPE_ARTIST, item.id)
                                                        refreshHistory()
                                                    },
                                                ),
                                            ),
                                        )
                                    }
                                }

                                if (playlistHistory.isNotEmpty()) {
                                    item {
                                        SearchHistorySectionHeader(
                                            title = strings.searchCategoryPlaylists,
                                            onClear = {
                                                SearchHistoryManager.clearSection(context, SearchHistoryManager.TYPE_PLAYLIST)
                                                refreshHistory()
                                            },
                                            clearLabel = strings.searchHistoryClear
                                        )
                                    }
                                    artworkItems(historyArtwork, playlistHistory, key = { "p_${it.id}" }) { item ->
                                        val target = PlaylistMenuTarget(item.id, item.title, item.coverUrl, creator = item.subtitle)
                                        SearchHistoryItemCard(
                                            item = item,
                                            onClick = { dismissKeyboard(); onPlaylistClick(target) },
                                            menuItems = listOf(
                                                DropdownItem(
                                                    text = strings.playlists.open,
                                                    onClick = { dismissKeyboard(); onPlaylistClick(target) },
                                                ),
                                                DropdownItem(
                                                    text = strings.searchHistoryDelete,
                                                    onClick = {
                                                        SearchHistoryManager.remove(context, SearchHistoryManager.TYPE_PLAYLIST, item.id)
                                                        refreshHistory()
                                                    },
                                                ),
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        SearchContentState.Results -> SongArtworkVisibility(isVisible = { activeContentState.value == state }) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                TabRow(
                                    tabs = categories,
                                    selectedTabIndex = when (currentType) {
                                        1 -> 0
                                        10 -> 1
                                        100 -> 2
                                        1000 -> 3
                                        else -> 0
                                    },
                                    onTabSelected = { index ->
                                        viewModel.onTypeChanged(
                                            when (index) {
                                                0 -> 1
                                                1 -> 10
                                                2 -> 100
                                                3 -> 1000
                                                else -> 1
                                            }
                                        )
                                    },
                                    modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
                                )

                                error?.let {
                                    Text(
                                        text = strings.loadFailed(it),
                                        color = colors.error,
                                        style = MiuixTheme.textStyles.body2,
                                        modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Sm),
                                    )
                                }

                                when (currentType) {
                                    1 -> {
                                        if (songs.isEmpty() && !isLoading) {
                                            SearchEmptyPlaceholder(strings.searchSongsEmpty)
                                        } else {
                                            LazyColumn(
                                                state = resultListState,
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                                            ) {
                                                artworkItems(resultArtwork, songs, key = { it.id }) { item ->
                                                    SongCard(
                                                        song = item,
                                                        style = SongCardStyle.LIST,
                                                        onClick = {
                                                            SearchHistoryManager.addSong(context, item)
                                                            dismissKeyboard(); onSongClick(item)
                                                        },
                                                        onShowMenu = {
                                                            onShowSongMenu(
                                                                item,
                                                                listOf(
                                                                    SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
                                                                        SearchHistoryManager.addSong(context, item)
                                                                        LibraryManager.saveSong(context, item)
                                                                        Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                                                    },
                                                                    SongMenuAction(Icons.Default.PlaylistPlay, strings.actionInsertNext) {
                                                                        SearchHistoryManager.addSong(context, item)
                                                                        onInsertNext(item)
                                                                    },
                                                                    SongMenuAction(Icons.Default.PlaylistAdd, strings.actionAppendToQueue) {
                                                                        SearchHistoryManager.addSong(context, item)
                                                                        onAppendToQueue(item)
                                                                    }
                                                                )
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    10 -> {
                                        if (albums.isEmpty() && !isLoading) {
                                            SearchEmptyPlaceholder(strings.searchAlbumsEmpty)
                                        } else {
                                            LazyColumn(
                                                state = resultListState,
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                                            ) {
                                                artworkItems(resultArtwork, albums, key = { it.id }) { album ->
                                                    AlbumSearchItem(
                                                        album = album,
                                                        onClick = {
                                                            SearchHistoryManager.addAlbum(context, album)
                                                            dismissKeyboard(); onAlbumClick(album.id)
                                                        },
                                                        menuItems = listOf(
                                                            DropdownItem(
                                                                text = strings.playAllButton,
                                                                onClick = {
                                                                    SearchHistoryManager.addAlbum(context, album)
                                                                    onAlbumBatch(album.id, BatchQueueAction.PLAY_NOW)
                                                                },
                                                            ),
                                                            DropdownItem(
                                                                text = strings.actionInsertNext,
                                                                onClick = {
                                                                    SearchHistoryManager.addAlbum(context, album)
                                                                    onAlbumBatch(album.id, BatchQueueAction.INSERT_NEXT)
                                                                },
                                                            ),
                                                            DropdownItem(
                                                                text = strings.actionAppendToQueue,
                                                                onClick = {
                                                                    SearchHistoryManager.addAlbum(context, album)
                                                                    onAlbumBatch(album.id, BatchQueueAction.APPEND)
                                                                },
                                                            ),
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    100 -> {
                                        if (artists.isEmpty() && !isLoading) {
                                            SearchEmptyPlaceholder(strings.searchArtistsEmpty)
                                        } else {
                                            LazyColumn(
                                                state = resultListState,
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                                            ) {
                                                artworkItems(resultArtwork, artists, key = { it.id }) { artist ->
                                                    ArtistSearchItem(
                                                        artist = artist,
                                                        onClick = {
                                                            SearchHistoryManager.addArtist(context, artist)
                                                            dismissKeyboard(); onArtistClick(artist.id)
                                                        },
                                                        menuItems = listOf(
                                                            DropdownItem(
                                                                text = strings.playAllButton,
                                                                onClick = {
                                                                    SearchHistoryManager.addArtist(context, artist)
                                                                    onArtistBatch(artist.name, BatchQueueAction.PLAY_NOW)
                                                                },
                                                            ),
                                                            DropdownItem(
                                                                text = strings.actionInsertNext,
                                                                onClick = {
                                                                    SearchHistoryManager.addArtist(context, artist)
                                                                    onArtistBatch(artist.name, BatchQueueAction.INSERT_NEXT)
                                                                },
                                                            ),
                                                            DropdownItem(
                                                                text = strings.actionAppendToQueue,
                                                                onClick = {
                                                                    SearchHistoryManager.addArtist(context, artist)
                                                                    onArtistBatch(artist.name, BatchQueueAction.APPEND)
                                                                },
                                                            ),
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    1000 -> {
                                        if (playlists.isEmpty() && !isLoading) {
                                            SearchEmptyPlaceholder(strings.searchPlaylistsEmpty)
                                        } else {
                                            LazyColumn(
                                                state = resultListState,
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                                            ) {
                                                artworkItems(resultArtwork, playlists, key = { it.id }) { playlist ->
                                                    val target = PlaylistMenuTarget(
                                                        playlist.id,
                                                        playlist.name.orEmpty(),
                                                        playlist.coverImgUrl,
                                                        playlist.trackCount ?: -1,
                                                        playlist.creator?.nickname,
                                                    )
                                                    PlaylistSearchRow(
                                                        target = target,
                                                        onClick = {
                                                            SearchHistoryManager.addPlaylist(context, playlist)
                                                            dismissKeyboard(); onPlaylistClick(target)
                                                        },
                                                        onLongClick = {
                                                            SearchHistoryManager.addPlaylist(context, playlist)
                                                            dismissKeyboard(); onShowPlaylistMenu(target)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SearchContentState.Empty -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = NcrustSpacing.Xxl, vertical = 48.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariantSummary.copy(alpha = 0.5f),
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = strings.searchPlaceholder,
                                        color = colors.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.body2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class SearchContentState { History, Results, Empty }

@Composable
private fun SearchEmptyPlaceholder(text: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body1,
        )
    }
}

@Composable
private fun SearchHistorySectionHeader(title: String, clearLabel: String, onClear: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = NcrustSpacing.PageHorizontal, end = NcrustSpacing.Sm, top = NcrustSpacing.Lg, bottom = NcrustSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            text = clearLabel,
            onClick = onClear,
            cornerRadius = 0.dp,
            minWidth = 0.dp,
            minHeight = 0.dp,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            colors = ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                textColor = colors.onSurfaceVariantSummary,
            ),
            textStyle = MiuixTheme.textStyles.footnote1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchHistoryItemCard(
    item: SearchHistoryManager.HistoryItem,
    onClick: () -> Unit,
    menuItems: List<DropdownItem>,
    artworkSource: com.takahashirinta.ncrust.ui.player.SongArtworkSource? = null,
    onPlayFromMenu: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    val strings = LocalStrings.current
    var showMenu by remember { mutableStateOf(false) }
    var hasQueuedPlay by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { showMenu = true }
                )
                .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NcrustArtwork(
                model = CoverUrls.small(item.coverUrl),
                contentDescription = null,
                cornerRadius = NcrustRadius.Sm,
                modifier = Modifier.size(if (artworkSource != null) NcrustSize.ArtworkRow else NcrustSize.ArtworkPlaylistRow)
                    .then(artworkSource?.modifier ?: Modifier),
                onPreviewChanged = artworkSource?.onPreviewChanged,
            )
            Spacer(Modifier.width(NcrustSpacing.Md))
            Column(Modifier.weight(1f).then(artworkSource?.labelModifier ?: Modifier)) {
                Text(
                    text = item.title,
                    color = colors.onSurface,
                    style = MiuixTheme.textStyles.body1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.subtitle.isNullOrEmpty()) {
                    Text(
                        text = item.subtitle,
                        color = colors.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val backdrop = LocalOverlayBackdrop.current
        val entries = remember(menuItems, strings.playButton, onPlayFromMenu != null) {
            val actions = if (onPlayFromMenu == null) menuItems else listOf(
                DropdownItem(text = strings.playButton, onClick = { hasQueuedPlay = true; showMenu = false }),
            ) + menuItems
            listOf(DropdownEntry(actions))
        }
        OverlayCascadingListPopup(
            show = showMenu,
            entries = entries,
            onDismissRequest = { showMenu = false },
            onDismissFinished = rememberOverlayDismissFinished(showMenu) {
                if (hasQueuedPlay) {
                    hasQueuedPlay = false
                    onPlayFromMenu?.invoke()
                }
            },
            alignment = PopupPositionProvider.Align.End,
            surface = glassSurface(backdrop, GlassPopupDefaults.visuals()),
        )
    }
}

private fun SearchHistoryManager.HistoryItem.toSongItem(): SongItem = SongItem(
    id = id,
    name = title,
    artists = subtitle?.let { listOf(ArtistItem(name = it)) },
    album = AlbumItem(id = null, name = null, picUrl = coverUrl),
    duration = null
)

@Composable
fun SongSearchItem(
    song: SongItem,
    onPlay: () -> Unit,
    onAddToLibrary: () -> Unit,
    onInsertNext: () -> Unit = {},
    onAppendToQueue: () -> Unit = {}
) {
    val strings = LocalStrings.current
    val tint = MiuixTheme.colorScheme.onSurface
    SongCard(
        song = song,
        style = SongCardStyle.LIST,
        onClick = onPlay,
        actions = {
            IconButton(onClick = onAddToLibrary) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = strings.actionAddToLibrary,
                    tint = tint,
                )
            }
            IconButton(onClick = onInsertNext) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = strings.actionInsertNext,
                    tint = tint,
                )
            }
            IconButton(onClick = onAppendToQueue) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = strings.actionAddToPlaylist,
                    tint = tint,
                )
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaylistSearchRow(target: PlaylistMenuTarget, onClick: () -> Unit, onLongClick: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlaylistArtwork(target.coverUrl, Modifier.size(NcrustSize.ArtworkPlaylistRow))
        Spacer(Modifier.width(NcrustSpacing.Md))
        Column(Modifier.weight(1f)) {
            Text(
                text = target.name,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!target.creator.isNullOrEmpty()) {
                Text(
                    text = target.creator,
                    color = colors.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (target.trackCount >= 0) {
            Spacer(Modifier.width(NcrustSpacing.Sm))
            Text(
                text = strings.trackCount(target.trackCount),
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}

internal fun fittingTabStyle(measurer: TextMeasurer, titles: List<String>, tabWidthPx: Int): TextStyle {
    val size = listOf(14, 13, 12).firstOrNull { sp ->
        val probe = TextStyle(fontSize = sp.sp, fontWeight = FontWeight.Medium)
        titles.all { measurer.measure(it, probe, constraints = Constraints(maxWidth = tabWidthPx)).lineCount == 1 }
    } ?: 12
    return TextStyle(fontSize = size.sp, fontWeight = FontWeight.Normal)
}
