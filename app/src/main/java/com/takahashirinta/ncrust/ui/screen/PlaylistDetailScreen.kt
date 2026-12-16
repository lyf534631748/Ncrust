package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.library.LibraryManager
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.playlist.PlaylistPanelMode
import com.takahashirinta.ncrust.playlist.PlaylistPanelRequest
import com.takahashirinta.ncrust.playlist.PlaylistReadApi
import com.takahashirinta.ncrust.playlist.PlaylistSnapshot
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.components.DetailScaffold
import com.takahashirinta.ncrust.ui.components.LocalSongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.PlayAllDialogState
import com.takahashirinta.ncrust.ui.components.PlaylistConfirmDialog
import com.takahashirinta.ncrust.ui.components.PlaylistDetailHeader
import com.takahashirinta.ncrust.ui.components.PlaylistEditBar
import com.takahashirinta.ncrust.ui.components.ReorderState
import com.takahashirinta.ncrust.ui.components.SongCard
import com.takahashirinta.ncrust.ui.components.SongCardArtworkSources
import com.takahashirinta.ncrust.ui.components.SongCardStyle
import com.takahashirinta.ncrust.ui.components.SongMenuAction
import com.takahashirinta.ncrust.ui.components.artworkItemsIndexed
import com.takahashirinta.ncrust.ui.components.SwipeRevealRow
import com.takahashirinta.ncrust.ui.components.rememberReorderState
import com.takahashirinta.ncrust.ui.components.reorderHandle
import com.takahashirinta.ncrust.ui.components.selectionMark
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistName: String = "",
    playlistCoverUrl: String = "",
    onBack: () -> Unit,
    onSongClick: (SongItem) -> Unit,
    onPlayPlaylist: (List<SongItem>, Long) -> Unit = { list, id -> list.find { it.id == id }?.let(onSongClick) },
    onInsertNext: (List<SongItem>) -> Unit = {},
    onSongInsertNext: (SongItem) -> Unit = {},
    onSongAppendToQueue: (SongItem) -> Unit = {},
    onShowSongMenu: (SongItem, List<SongMenuAction>) -> Unit = { _, _ -> }
) {
    val cached = remember(playlistId) { ContentCache.getPlaylistSongs(playlistId) }
    var songs by remember(playlistId) { mutableStateOf(cached ?: emptyList()) }
    var isLoading by remember(playlistId) { mutableStateOf(cached == null) }
    var error by remember(playlistId) { mutableStateOf<String?>(null) }
    var snapshot by remember(playlistId) { mutableStateOf<PlaylistSnapshot?>(null) }
    var userId by remember(playlistId) { mutableLongStateOf(0) }
    var editing by remember(playlistId) { mutableStateOf(false) }
    var selectedIds by remember(playlistId) { mutableStateOf<Set<Long>>(emptySet()) }
    var order by remember(playlistId) { mutableStateOf<List<Long>>(emptyList()) }
    var pendingOrder by remember(playlistId) { mutableStateOf<List<Long>?>(null) }
    var revealedId by remember(playlistId) { mutableStateOf<Long?>(null) }
    var removing by remember(playlistId) { mutableStateOf<List<Long>?>(null) }
    var confirmingDelete by remember(playlistId) { mutableStateOf(false) }
    var confirmingOrder by remember(playlistId) { mutableStateOf(false) }
    var confirmingDiscard by remember(playlistId) { mutableStateOf(false) }
    var loadedEpoch by remember(playlistId) { mutableIntStateOf(RetrofitClient.sessionEpoch()) }
    var loadGeneration by remember(playlistId) { mutableIntStateOf(0) }
    val revision by PlaylistManager.revision.collectAsState()
    val management by PlaylistManager.enabled.collectAsState()
    val task by PlaylistManager.state.collectAsState()
    val library by PlaylistManager.library.collectAsState()
    LaunchedEffect(management, playlistId) { if (management && library == null) PlaylistManager.refreshLibrary() }
    val dialog = remember(playlistId) { PlayAllDialogState() }
    val artworkSources = remember(playlistId) { SongCardArtworkSources() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val strings = LocalStrings.current
    val p = strings.playlists
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val motion = LocalMotion.current

    val editProgress = remember { Animatable(0f) }
    LaunchedEffect(editing, motion) {
        editProgress.animateTo(
            targetValue = if (editing) 1f else 0f,
            animationSpec = if (editing) {
                motion.tween(MotionTransition.PanelEnter)
            } else {
                motion.tween(MotionTransition.PanelExit, easing = FastOutSlowInEasing)
            },
        )
    }
    val chromeVisible by remember { derivedStateOf { editProgress.value > 0f } }

    val songIds = remember(songs) { songs.map { it.id } }
    val orderChanged = editing && order.isNotEmpty() && order != songIds
    val busyHere = (task.busy || task.loading) && task.request?.playlistId == playlistId
    val removingIds = if (busyHere && task.request?.mode == PlaylistPanelMode.REMOVE) task.request?.songIds.orEmpty().toSet() else emptySet()

    fun enterEdit() { revealedId = null; selectedIds = emptySet(); order = songIds; editing = true }
    fun exitEdit() { editing = false; selectedIds = emptySet(); order = emptyList() }

    fun loadSongs() {
        val token = ++loadGeneration
        val epoch = RetrofitClient.sessionEpoch()
        val credential = RetrofitClient.getCookie().orEmpty()
        coroutineScope.launch {
            if (loadedEpoch != epoch) {
                songs = emptyList(); snapshot = null; userId = 0; loadedEpoch = epoch
                exitEdit(); pendingOrder = null
            }
            if (songs.isEmpty()) isLoading = true
            error = null
            try {
                val reads = PlaylistReadApi(credential)
                val metadata = reads.snapshot(playlistId)
                val fresh = PlaylistApi.getPlaylistDetail(playlistId, credential, epoch)
                if (token != loadGeneration || epoch != RetrofitClient.sessionEpoch()) return@launch
                snapshot = metadata
                songs = fresh
                val freshIds = fresh.map { it.id }
                selectedIds = selectedIds.intersect(freshIds.toSet())
                if (editing) order = if (order.toSet() == freshIds.toSet() && order.size == freshIds.size) order else freshIds
                if (PlaylistManager.state.value.let { !it.busy && !it.loading }) pendingOrder = null
                revealedId = null
                ContentCache.putPlaylistSongs(playlistId, fresh)
                val owner = if (CookieManager.hasCookie(context)) runCatching { reads.userId() }.getOrDefault(0) else 0
                if (token == loadGeneration && epoch == RetrofitClient.sessionEpoch()) userId = owner
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (token != loadGeneration || epoch != RetrofitClient.sessionEpoch()) return@launch
                if (songs.isEmpty()) error = strings.loadFailed(e.message)
            } finally {
                if (token == loadGeneration) isLoading = false
            }
        }
    }

    LaunchedEffect(playlistId, revision) { loadSongs() }
    LaunchedEffect(management) { if (!management) exitEdit() }
    BackHandler(enabled = editing || revealedId != null) {
        when {
            revealedId != null -> revealedId = null
            orderChanged -> confirmingDiscard = true
            else -> exitEdit()
        }
    }

    val byId = remember(songs) { songs.associateBy { it.id } }
    val visibleSongs = when {
        editing && order.isNotEmpty() -> order.mapNotNull { byId[it] }
        pendingOrder != null -> pendingOrder!!.mapNotNull { byId[it] }.takeIf { it.size == songs.size } ?: songs
        else -> songs
    }
    val coverUrl = snapshot?.info?.coverImgUrl?.takeIf { it.isNotBlank() }
        ?: playlistCoverUrl.ifEmpty { songs.firstOrNull()?.album?.picUrl }
    val complete = snapshot?.idsComplete == true && songIds == snapshot?.trackIds
    val owned = snapshot?.info?.isOwnedBy(userId) == true
    val canReorder = management && owned && complete && songs.size > 1
    val swipeEnabled = management && owned && !editing

    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState, canMove = { it is Long }) { from, to ->
        val f = order.indexOf(from as Long)
        val t = order.indexOf(to as Long)
        if (f >= 0 && t >= 0) order = order.toMutableList().apply { add(t, removeAt(f)) }
    }
    val statusTop = WindowInsets.statusBars.getTop(density)
    reorder.edgeInsets = with(density) { (statusTop + 56.dp.toPx()) to BottomOverlayInsetDp.toPx() }

    dialog.Content(
        songCount = songs.size,
        prepareReplace = {
            val confirmedSongs = songs
            val first = confirmedSongs.firstOrNull()
            val epoch = loadedEpoch
            if (!complete || first == null) null else {
                {
                    if (epoch == RetrofitClient.sessionEpoch()) {
                        // playlistStart keeps the first occurrence of a positive ID; never skip an invalid start ID.
                        artworkSources.playFrom(first.takeIf { it.id > 0 }) {
                            onPlayPlaylist(confirmedSongs, first.id)
                        }
                    }
                }
            }
        },
        onInsertNext = { onInsertNext(songs) },
    )
    removing?.let { ids ->
        PlaylistConfirmDialog(
            text = p.removeHint(ids.size),
            confirmLabel = p.removeShort,
            onConfirm = {
                removing = null
                PlaylistManager.perform(PlaylistPanelRequest(PlaylistPanelMode.REMOVE, ids, playlistId))
            },
            onDismiss = { removing = null }
        )
    }
    if (confirmingOrder) {
        PlaylistConfirmDialog(
            text = p.reorderHint(order.size),
            confirmLabel = p.saveOrder,
            onConfirm = {
                confirmingOrder = false
                pendingOrder = order
                PlaylistManager.perform(PlaylistPanelRequest(PlaylistPanelMode.REORDER, order, playlistId))
                exitEdit()
            },
            onDismiss = { confirmingOrder = false }
        )
    }
    if (confirmingDiscard) {
        PlaylistConfirmDialog(
            text = p.discardOrderHint,
            confirmLabel = p.discardOrder,
            onConfirm = { confirmingDiscard = false; exitEdit() },
            onDismiss = { confirmingDiscard = false }
        )
    }
    if (confirmingDelete) {
        PlaylistConfirmDialog(
            text = p.deleteHint(snapshot?.info?.name ?: playlistName),
            confirmLabel = p.delete,
            onConfirm = {
                confirmingDelete = false
                PlaylistManager.deletePlaylists(listOf(playlistId))
                onBack()
            },
            onDismiss = { confirmingDelete = false }
        )
    }

    DetailScaffold(
        title = strings.playlistDetailTitle,
        onBack = onBack,
        isLoading = isLoading,
        hasCachedContent = songs.isNotEmpty() || snapshot != null,
        error = error,
        onRetry = { loadSongs() },
        listState = listState,
        topBar = if (chromeVisible) {
            {
                PlaylistEditBar(
                    progress = { editProgress.value },
                    selectionCount = selectedIds.size,
                    totalCount = songs.size,
                    owned = owned,
                    orderChanged = orderChanged,
                    busy = busyHere,
                    onExit = { if (orderChanged) confirmingDiscard = true else exitEdit() },
                    onToggleAll = { selectedIds = if (selectedIds.size == songs.size) emptySet() else songIds.toSet() },
                    onRemove = { if (selectedIds.isNotEmpty()) removing = visibleSongs.map { it.id }.filter { it in selectedIds } },
                    onAddTo = { PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.ADD, visibleSongs.map { it.id }.filter { it in selectedIds })) },
                    onSaveOrder = { confirmingOrder = true }
                )
            }
        } else null,
        header = {
            PlaylistDetailHeader(
                coverUrl = coverUrl,
                title = snapshot?.info?.name ?: playlistName.ifEmpty { strings.categoryPlaylists },
                privacy = snapshot?.info?.let { if (it.privacy == 10) p.private else if (it.privacy == 0) p.public else p.unknown },
                trackCount = snapshot?.info?.trackCount?.takeIf { it >= 0 } ?: songs.size,
                description = snapshot?.description.orEmpty(),
                complete = complete,
                management = management,
                owned = owned,
                onPlay = if (complete && songs.isNotEmpty()) dialog::open else null,
                onEditTracks = if (songs.isNotEmpty()) ({ if (!editing) enterEdit() }) else null,
                onEdit = { if (!editing) PlaylistManager.open(PlaylistPanelRequest(PlaylistPanelMode.EDIT, playlistId = playlistId)) },
                onDelete = { if (!editing) confirmingDelete = true },
                dimmed = { editProgress.value },
                subscribed = if (snapshot == null || userId <= 0) {
                    null
                } else {
                    PlaylistManager.subscriptionOf(library, playlistId) ?: snapshot?.info?.subscribed
                },
                subscribing = busyHere,
                onToggleSubscribe = {
                    val subscribed = PlaylistManager.subscriptionOf(library, playlistId) ?: snapshot?.info?.subscribed == true
                    PlaylistManager.perform(
                        PlaylistPanelRequest(
                            if (subscribed) PlaylistPanelMode.UNSUBSCRIBE else PlaylistPanelMode.SUBSCRIBE,
                            playlistId = playlistId,
                        )
                    )
                }
            )
        },
        content = { artworkViewport ->
            artworkItemsIndexed(artworkViewport, visibleSongs, key = { it.id }) { index, song ->
                val selected = song.id in selectedIds
                PlaylistTrackRow(
                    song = song,
                    editProgress = { editProgress.value },
                    editing = editing,
                    selected = selected,
                    pendingRemoval = song.id in removingIds,
                    reorder = reorder,
                    showHandle = canReorder && chromeVisible,
                    revealed = revealedId == song.id,
                    swipeEnabled = swipeEnabled && !busyHere,
                    onRevealChange = { open -> revealedId = if (open) song.id else revealedId.takeIf { it != song.id } },
                    onSwipeRemove = { removing = listOf(song.id) },
                    onClick = {
                        when {
                            revealedId != null -> revealedId = null
                            editing -> if (!orderChanged && !busyHere) {
                                selectedIds = if (selected) selectedIds - song.id else selectedIds + song.id
                            }
                            complete -> onPlayPlaylist(songs, song.id)
                            else -> Toast.makeText(context, p.incomplete, Toast.LENGTH_SHORT).show()
                        }
                    },
                    artworkSources = artworkSources,
                    onShowMenu = if (editing) null else ({
                        onShowSongMenu(
                            song,
                            listOf(
                                SongMenuAction(Icons.Default.LibraryAdd, strings.actionAddToLibrary) {
                                    LibraryManager.saveSong(context, song)
                                    Toast.makeText(context, strings.addedToLibrary, Toast.LENGTH_SHORT).show()
                                },
                                SongMenuAction(Icons.AutoMirrored.Filled.PlaylistPlay, strings.actionInsertNext) { onSongInsertNext(song) },
                                SongMenuAction(Icons.AutoMirrored.Filled.PlaylistAdd, strings.actionAppendToQueue) { onSongAppendToQueue(song) }
                            ) + if (management && owned) listOf(
                                SongMenuAction(Icons.Default.PlaylistRemove, p.remove) { removing = listOf(song.id) }
                            ) else emptyList()
                        )
                    }),
                    moveActions = listOf(
                        CustomAccessibilityAction(p.moveUp) {
                            if (index > 0) { order = order.toMutableList().apply { add(index - 1, removeAt(index)) }; true } else false
                        },
                        CustomAccessibilityAction(p.moveDown) {
                            if (index < order.lastIndex) { order = order.toMutableList().apply { add(index + 1, removeAt(index)) }; true } else false
                        }
                    )
                )
            }
            if (songs.isEmpty() && snapshot != null) {
                item {
                    Text(
                        text = strings.trackCountSongs(0),
                        color = colors.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }
    )
}

@Composable
internal fun LazyItemScope.PlaylistTrackRow(
    song: SongItem,
    editProgress: () -> Float,
    editing: Boolean,
    selected: Boolean,
    pendingRemoval: Boolean,
    reorder: ReorderState,
    showHandle: Boolean,
    revealed: Boolean,
    swipeEnabled: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onSwipeRemove: () -> Unit,
    onClick: () -> Unit,
    onShowMenu: (() -> Unit)?,
    moveActions: List<CustomAccessibilityAction>,
    artworkSources: SongCardArtworkSources? = null,
) {
    val colors = MiuixTheme.colorScheme
    val p = LocalStrings.current.playlists
    val motion = LocalMotion.current
    val dragging = reorder.draggingKey == song.id
    Box(
        Modifier
            .animateItem(
                fadeInSpec = motion.tween(MotionTransition.ItemEnter),
                placementSpec = if (dragging) null else motion.tween(MotionTransition.ItemPlacement),
                fadeOutSpec = motion.tween(MotionTransition.ItemExit),
            )
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = reorder.offsetOf(song.id)
                alpha = if (pendingRemoval) 0.4f else 1f
            }
    ) {
        SwipeRevealRow(
            open = revealed,
            onOpenChange = onRevealChange,
            actionLabel = p.removeShort,
            enabled = swipeEnabled,
            onAction = onSwipeRemove
        ) {
            val rowColor = if (dragging) colors.surfaceContainerHigh else colors.surface
            Box(Modifier.background(rowColor)) {
                CompositionLocalProvider(LocalSongCardArtworkSources provides artworkSources) {
                    SongCard(
                        song = song,
                        style = SongCardStyle.COMPACT,
                        modifier = Modifier.semantics { if (editing) this.selected = selected },
                        coverModifier = Modifier.selectionMark(editProgress, selected, colors.primary, colors.onPrimary),
                        onClick = onClick,
                        onShowMenu = onShowMenu
                    )
                }
                if (showHandle) {
                    ReorderHandle(
                        progress = editProgress,
                        background = rowColor,
                        modifier = Modifier.reorderHandle(reorder, song.id),
                        label = p.dragToReorder,
                        actions = moveActions
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ReorderHandle(
    progress: () -> Float,
    background: Color,
    modifier: Modifier,
    label: String,
    actions: List<CustomAccessibilityAction>
) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .matchParentSize()
            .wrapContentWidth(Alignment.End)
            .width(56.dp)
            .graphicsLayer {
                val t = progress()
                alpha = t
                translationX = (1f - t) * 24.dp.toPx()
            }
            .background(background)
            .then(modifier)
            .semantics { contentDescription = label; customActions = actions },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = null,
            tint = colors.onSurfaceVariantSummary,
        )
    }
}
