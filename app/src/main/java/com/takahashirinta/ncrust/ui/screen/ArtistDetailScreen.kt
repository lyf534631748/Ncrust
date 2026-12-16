package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.ArtistAlbumItem
import com.takahashirinta.ncrust.network.model.ArtistDetail
import com.takahashirinta.ncrust.network.model.ArtistSongItem
import com.takahashirinta.ncrust.ui.components.DetailScaffold
import com.takahashirinta.ncrust.ui.components.NcrustArtwork
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.artworkItems
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ArtistDetailScreen(
    artistId: Long,
    onBack: () -> Unit,
    onSongClick: (SongItem) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onSongInsertNext: (SongItem) -> Unit = {},
    onSongAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> }
) {
    val cached = remember(artistId) { ContentCache.getArtistAlbums(artistId) }
    var artist by remember(artistId) {
        mutableStateOf(
            cached?.let {
                ArtistDetail(
                    id = it.artist?.id ?: artistId,
                    name = it.artist?.name ?: "",
                    picUrl = it.artist?.picUrl,
                    albumSize = it.artist?.albumSize,
                    musicSize = it.artist?.musicSize
                )
            }
        )
    }
    var hotSongs by remember(artistId) { mutableStateOf<List<ArtistSongItem>>(emptyList()) }
    var albums by remember(artistId) { mutableStateOf<List<ArtistAlbumItem>>(cached?.hotAlbums ?: emptyList()) }
    var isLoading by remember(artistId) { mutableStateOf(cached == null) }
    var error by remember(artistId) { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val strings = LocalStrings.current

    fun loadData(showLoader: Boolean) {
        coroutineScope.launch {
            if (showLoader) isLoading = true
            error = null
            try {
                val albumsResponse = RetrofitClient.api.getArtistAlbums(artistId)
                if (albumsResponse.code == 200) {
                    ContentCache.putArtistAlbums(artistId, albumsResponse)
                    artist = ArtistDetail(
                        id = albumsResponse.artist?.id ?: artistId,
                        name = albumsResponse.artist?.name ?: "",
                        picUrl = albumsResponse.artist?.picUrl,
                        albumSize = albumsResponse.artist?.albumSize,
                        musicSize = albumsResponse.artist?.musicSize
                    )
                    albums = albumsResponse.hotAlbums ?: emptyList()
                    val artistName = artist?.name ?: ""
                    if (artistName.isNotEmpty()) {
                        try {
                            val searchResponse = RetrofitClient.api.search(keyword = artistName, type = 1, limit = 30)
                            val searchSongs = searchResponse.result?.songs ?: emptyList()
                            hotSongs = searchSongs
                                .filter { it.artists?.any { a -> a.name == artistName } == true }
                                .map { song ->
                                    ArtistSongItem(
                                        id = song.id, name = song.name,
                                        artists = song.artists, album = song.album,
                                        dt = song.duration ?: 0
                                    )
                                }
                        } catch (_: Exception) {}
                    }
                } else {
                    if (artist == null) error = strings.artistDataLoadFailed(albumsResponse.code)
                }
            } catch (e: Exception) {
                if (artist == null) error = strings.loadFailed(e.message)
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(artistId) { loadData(showLoader = cached == null) }

    val albumRows = remember(albums) { albums.chunked(2) }
    val hotSongItems = remember(hotSongs) {
        hotSongs.map { s ->
            SongItem(id = s.id, name = s.name, artists = s.artists, album = s.album, duration = s.getDurationMs())
        }
    }

    DetailScaffold(
        title = strings.artistDetailTitle,
        onBack = onBack,
        isLoading = isLoading,
        hasCachedContent = artist != null,
        error = error,
        onRetry = { loadData(showLoader = true) },
        header = {
            val colors = MiuixTheme.colorScheme
            Column(modifier = Modifier.statusBarsPadding()) {
                Spacer(Modifier.height(60.dp))
                Column(modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal)) {
                    Text(
                        text = artist?.name ?: strings.unknownArtistName,
                        color = colors.onSurface,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row {
                        artist?.albumSize?.let {
                            Text(
                                text = strings.artistAlbumCount(it),
                                color = colors.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.body2,
                            )
                            Spacer(Modifier.width(NcrustSpacing.Lg))
                        }
                        artist?.musicSize?.let {
                            Text(
                                text = strings.artistSongCount(it),
                                color = colors.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.body2,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(NcrustSpacing.Lg))
                TabRow(
                    tabs = listOf(strings.categoryAlbums, strings.categoryTracks),
                    selectedTabIndex = selectedTab,
                    onTabSelected = { selectedTab = it },
                    modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal),
                )
                Spacer(Modifier.height(NcrustSpacing.Md))
            }
        },
        content = { artworkViewport ->
            when (selectedTab) {
                0 -> {
                    if (albums.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = strings.noAlbums,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body1,
                                )
                            }
                        }
                    } else {
                        artworkItems(artworkViewport, albumRows, key = { row -> row.first().id }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NcrustSpacing.PageHorizontal),
                                horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
                            ) {
                                for (album in row) {
                                    ArtistAlbumGridItem(
                                        album = album,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onAlbumClick(album.id) },
                                    )
                                }
                                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(NcrustSpacing.Md))
                        }
                    }
                }
                1 -> {
                    if (hotSongs.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = strings.noHotSongs,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body1,
                                )
                            }
                        }
                    } else {
                        artworkItems(artworkViewport, hotSongItems, key = { it.id }) { songItem ->
                            SongCard(
                                song = songItem,
                                style = SongCardStyle.COMPACT,
                                onClick = { onSongClick(songItem) },
                                onShowMenu = {
                                    onShowSongMenu(
                                        songItem,
                                        listOf(
                                            SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
                                                LibraryManager.saveSong(context, songItem)
                                                Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                            },
                                            SongMenuAction(Icons.Default.PlaylistPlay, strings.actionInsertNext) {
                                                onSongInsertNext(songItem)
                                            },
                                            SongMenuAction(Icons.Default.PlaylistAdd, strings.actionAppendToQueue) {
                                                onSongAppendToQueue(songItem)
                                            }
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun ArtistAlbumGridItem(album: ArtistAlbumItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(modifier = modifier.clickable { onClick() }) {
        NcrustArtwork(
            model = CoverUrls.small(album.picUrl),
            contentDescription = strings.albumCoverDesc,
            cornerRadius = NcrustRadius.Card,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Text(
            text = album.name,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        album.publishTime?.let {
            val year = java.text.SimpleDateFormat("yyyy", java.util.Locale.US).format(java.util.Date(it))
            Text(
                text = "$year · ${strings.trackCount(album.size ?: 0)}",
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
