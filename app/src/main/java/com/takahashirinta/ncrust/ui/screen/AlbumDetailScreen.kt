package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.library.AlbumInfo
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.components.DetailHeader
import com.takahashirinta.ncrust.ui.components.DetailScaffold
import com.takahashirinta.ncrust.ui.components.LocalSongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.PlayAllDialogState
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.artworkItems
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
fun AlbumDetailScreen(
    albumId: Long,
    onBack: () -> Unit,
    onSongClick: (SongItem) -> Unit,
    onArtistClick: (Long) -> Unit = {},
    onReplaceAndPlay: (List<SongItem>) -> Unit = {},
    onInsertNext: (List<SongItem>) -> Unit = {},
    onSongInsertNext: (SongItem) -> Unit = {},
    onSongAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> }
) {
    val cached = remember(albumId) { ContentCache.getAlbum(albumId) }
    var album by remember(albumId) { mutableStateOf(cached?.album) }
    var songs by remember(albumId) { mutableStateOf(cached?.songs ?: emptyList()) }
    var isLoading by remember(albumId) { mutableStateOf(cached == null) }
    var error by remember(albumId) { mutableStateOf<String?>(null) }
    val dialog = remember(albumId) { PlayAllDialogState() }
    val artworkSources = remember(albumId) { SongCardArtworkSources() }
    val context = LocalContext.current
    val strings = LocalStrings.current
    var albumTick by remember { mutableIntStateOf(0) }
    val isAlbumSaved = remember(albumId, albumTick) {
        LibraryManager.getSavedAlbums(context).any { it.albumId == albumId }
    }

    var retryKey by remember(albumId) { mutableIntStateOf(0) }

    LaunchedEffect(albumId, retryKey) {
        if (album == null) isLoading = true
        error = null
        try {
            val response = RetrofitClient.api.getAlbumDetail(albumId)
            ContentCache.putAlbum(albumId, response)
            album = response.album
            songs = response.songs ?: emptyList()
        } catch (e: Exception) {
            if (album == null) error = strings.loadFailed(e.message)
        } finally {
            isLoading = false
        }
    }

    val albumCover = album?.takeIf { albumId > 0 && it.id == albumId }?.picUrl?.takeIf { it.isNotBlank() }
    val songItems = remember(songs, albumId, albumCover) {
        songs.map { song ->
            val trackAlbum = song.album
            val artworkAlbum = if (trackAlbum != null && trackAlbum.id == albumId &&
                trackAlbum.picUrl.isNullOrBlank() && albumCover != null
            ) {
                trackAlbum.copy(picUrl = albumCover)
            } else {
                trackAlbum
            }
            SongItem(id = song.id, name = song.name, artists = song.artists, album = artworkAlbum, duration = song.getDurationMs())
        }
    }

    dialog.Content(
        songCount = songItems.size,
        prepareReplace = {
            { artworkSources.playFrom(songItems.firstOrNull()) { onReplaceAndPlay(songItems) } }
        },
        onInsertNext = { onInsertNext(songItems) },
    )

    DetailScaffold(
        title = strings.albumDetailTitle,
        onBack = onBack,
        isLoading = isLoading,
        hasCachedContent = album != null,
        error = error,
        onRetry = { retryKey++ },
        header = {
            DetailHeader(
                coverUrl = album?.picUrl,
                title = album?.name ?: "",
                subtitle = album?.artist?.name,
                onSubtitleClick = {
                    album?.artist?.id?.let { onArtistClick(it) }
                },
                infoLines = buildList {
                    album?.publishTime?.let { time ->
                        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .format(java.util.Date(time))
                        add(strings.albumReleaseDate(date))
                    }
                    album?.company?.let { add(strings.albumLabel(it)) }
                    add(strings.trackCountSongs(songs.size))
                },
                onPlayAll = if (songItems.isNotEmpty()) dialog::open else null,
                headerActions = {
                    if (songItems.isNotEmpty()) {
                        Spacer(Modifier.height(NcrustSpacing.Sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                text = if (isAlbumSaved) strings.actionUnsaveAlbum else strings.actionSaveAlbum,
                                onClick = {
                                    if (isAlbumSaved) {
                                        LibraryManager.removeAlbum(context, albumId)
                                        Toast.makeText(context, strings.removedFromLibrary, Toast.LENGTH_SHORT).show()
                                    } else {
                                        LibraryManager.subscribeAlbum(
                                            context,
                                            AlbumInfo(
                                                albumId = albumId,
                                                name = album?.name ?: "",
                                                picUrl = album?.picUrl ?: "",
                                                artist = album?.artist?.name ?: "",
                                                songCount = songItems.size
                                            )
                                        )
                                        Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                    }
                                    albumTick++
                                },
                                colors = if (isAlbumSaved) {
                                    ButtonDefaults.textButtonColorsPrimary()
                                } else {
                                    ButtonDefaults.textButtonColors()
                                },
                                cornerRadius = NcrustRadius.Pill,
                                minHeight = 34.dp,
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            )
        },
        content = { artworkViewport ->
            artworkItems(artworkViewport, songItems, key = { it.id }) { songItem ->
                CompositionLocalProvider(LocalSongCardArtworkSources provides artworkSources) {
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
    )
}
