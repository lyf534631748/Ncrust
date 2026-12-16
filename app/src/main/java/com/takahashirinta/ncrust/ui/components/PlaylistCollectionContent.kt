package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.PlaylistApi.PlaylistInfo
import com.takahashirinta.ncrust.playlist.PlaylistCollection
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 库 → 播放列表。
 *
 * 行本身负责打开，长按弹出自下而上的操作表（多选从表里进入）。
 * 选择标记绘制在封面上、工具条叠在列表顶端，进出选择态不引起布局重排。
 */
@Composable
internal fun PlaylistCollectionContent(
    collection: PlaylistCollection,
    ownerId: Long,
    loading: Boolean,
    error: String?,
    management: Boolean,
    onCreate: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (PlaylistInfo) -> Unit,
    selecting: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: (PlaylistInfo) -> Unit = {},
    onLongPress: (PlaylistInfo) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onCancelSelect: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    topPadding: Dp = 0.dp,
    artworkViewport: ArtworkViewport = rememberArtworkViewport(gridState),
) {
    val s = LocalStrings.current
    val motion = LocalMotion.current
    val colors = MiuixTheme.colorScheme
    val owned = remember(collection.items, ownerId) { collection.items.filter { it.isOwnedBy(ownerId) } }
    val subscribed = remember(collection.items, ownerId) { collection.items.filterNot { it.isOwnedBy(ownerId) } }
    // 完整的空列表也是成功快照，后台重读时保留空态，不切成全屏加载。
    val waiting = loading && !collection.complete && collection.items.isEmpty()
    val selectProgress = remember { Animatable(0f) }
    LaunchedEffect(selecting) {
        selectProgress.animateTo(
            if (selecting) 1f else 0f,
            motion.tween(if (selecting) MotionTransition.PanelEnter else MotionTransition.PanelExit),
        )
    }
    val barVisible by remember { derivedStateOf { selectProgress.value > 0f } }

    Crossfade(
        targetState = waiting,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
        animationSpec = motion.tween(MotionTransition.ContentFade),
        label = "PlaylistCollectionLoad",
    ) { showLoader ->
        if (showLoader) {
            Box(Modifier.fillMaxSize().padding(top = topPadding), contentAlignment = Alignment.Center) {
                InfiniteProgressIndicator()
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(340.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Xxl),
                    verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Xxs),
                    contentPadding = PaddingValues(top = topPadding, bottom = BottomOverlayInsetDp),
                ) {
                    // Keep the first key stable when refresh fails or recovers, including at scroll offset zero.
                    item(span = { GridItemSpan(maxLineSpan) }, key = "load-notice") {
                        if (error != null || !collection.complete) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Md),
                                verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
                            ) {
                                Text(
                                    text = error ?: s.playlists.incomplete,
                                    color = colors.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body2,
                                )
                                if (error != null) {
                                    PlaylistButton(
                                        text = s.retry,
                                        onClick = onRetry,
                                        enabled = !loading,
                                        containerColor = colors.surfaceContainerHigh,
                                        contentColor = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    if (owned.isNotEmpty() || management) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "owned") {
                            PlaylistGroupHeading(s.playlists.owned, owned.size, if (management) onCreate else null)
                        }
                    }
                    artworkItems(artworkViewport, owned, key = { it.id }) { item ->
                        PlaylistCollectionRow(
                            playlist = item,
                            selecting = selecting,
                            selected = item.id in selectedIds,
                            selectable = management,
                            selectProgress = { selectProgress.value },
                            onClick = { if (selecting) onToggleSelect(item) else onOpen(item) },
                            onLongClick = { onLongPress(item) },
                        )
                    }
                    if (subscribed.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "subscribed") {
                            PlaylistGroupHeading(s.playlists.subscribed, subscribed.size)
                        }
                    }
                    artworkItems(artworkViewport, subscribed, key = { it.id }) { item ->
                        PlaylistCollectionRow(
                            playlist = item,
                            selecting = selecting,
                            selected = false,
                            selectable = false,
                            selectProgress = { selectProgress.value },
                            onClick = { onOpen(item) },
                            onLongClick = { onLongPress(item) },
                        )
                    }
                    if (collection.complete && collection.items.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                            Text(
                                text = s.noPlaylists,
                                color = colors.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.body1,
                                modifier = Modifier.padding(
                                    horizontal = NcrustSpacing.PageHorizontal,
                                    vertical = NcrustSpacing.Xxl,
                                ),
                            )
                        }
                    }
                }
                if (barVisible) {
                    // Clip the sliding toolbar at the tabs without clipping the grid's backdrop.
                    Box(Modifier.fillMaxWidth().padding(top = topPadding).clipToBounds()) {
                        PlaylistSelectionBar(
                            progress = { selectProgress.value },
                            count = selectedIds.size,
                            allSelected = owned.isNotEmpty() && selectedIds.containsAll(owned.map { it.id }),
                            onCancel = onCancelSelect,
                            onSelectAll = onSelectAll,
                            onDelete = onDeleteSelected,
                        )
                    }
                }
            }
        }
    }
}

/** 选择态工具条：叠在列表顶端，不插进布局把列表往下推，进度只在 graphicsLayer 读取。 */
@Composable
private fun PlaylistSelectionBar(
    progress: () -> Float,
    count: Int,
    allSelected: Boolean,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val t = progress()
                translationY = -size.height * (1f - t)
                alpha = t
            }
            .background(colors.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = NcrustSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCancel) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = s.cancel,
                    tint = colors.onSurface,
                    modifier = Modifier.size(NcrustSize.IconSm),
                )
            }
            Text(
                text = s.playlists.playlistSelectionCount(count),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = NcrustSpacing.Xs),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
            )
            BarIconAction(
                icon = if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                label = s.playlists.selectAll,
                enabled = true,
                onClick = onSelectAll,
            )
            BarIconAction(
                icon = Icons.Default.DeleteOutline,
                label = s.playlists.delete,
                enabled = count > 0,
                onClick = onDelete,
            )
        }
        HorizontalDivider(color = colors.dividerLine)
    }
}

@Composable
private fun PlaylistGroupHeading(
    title: String,
    count: Int,
    onCreate: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(
                start = NcrustSpacing.PageHorizontal,
                end = NcrustSpacing.Xs,
                top = NcrustSpacing.Sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
    ) {
        Text(
            text = title,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = count.toString(),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        if (onCreate != null) {
            val label = LocalStrings.current.playlists.create
            Button(
                onClick = onCreate,
                cornerRadius = NcrustRadius.Xs,
                minWidth = 0.dp,
                minHeight = 0.dp,
                insideMargin = PaddingValues(NcrustSpacing.Md),
                colors = ButtonDefaults.buttonColors(color = Color.Transparent),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(NcrustSize.IconXs),
                )
                Spacer(Modifier.width(NcrustSpacing.Xs + NcrustSpacing.Xxs))
                Text(
                    text = label,
                    color = colors.primary,
                    style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}

/**
 * 单行：圆角封面 + 标题/曲目数；选择态标记直接绘制在封面上（[selectionMark]），进出选择态不跳位。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistCollectionRow(
    playlist: PlaylistInfo,
    selecting: Boolean,
    selected: Boolean,
    selectable: Boolean,
    selectProgress: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .graphicsLayer { if (!selectable) alpha = 1f - 0.55f * selectProgress() }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { if (selecting && selectable) this.selected = selected }
            .padding(
                horizontal = NcrustSpacing.PageHorizontal,
                vertical = NcrustSpacing.Xs + NcrustSpacing.Xxs,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistArtwork(
            url = playlist.coverImgUrl,
            modifier = Modifier
                .size(NcrustSize.ArtworkPlaylistRow)
                .clip(RoundedCornerShape(NcrustRadius.Sm))
                .then(
                    if (selectable) {
                        Modifier.selectionMark(selectProgress, selected, colors.primary, colors.onPrimary)
                    } else {
                        Modifier
                    },
                ),
        )
        Spacer(Modifier.width(NcrustSpacing.Md + NcrustSpacing.Xxs))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Xs),
        ) {
            Text(
                text = playlist.name,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val count = if (playlist.trackCount >= 0) s.trackCount(playlist.trackCount) else s.playlists.unknown
            Text(
                text = listOfNotNull(count, s.playlists.private.takeIf { playlist.privacy == 10 }).joinToString(" · "),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
internal fun PlaylistArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    cornerRadius: androidx.compose.ui.unit.Dp = NcrustRadius.Sm,
) {
    NcrustArtwork(
        model = url?.let { if (large) CoverUrls.large(it) else CoverUrls.small(it) },
        contentDescription = LocalStrings.current.playlistCoverDesc,
        cornerRadius = cornerRadius,
        placeholderIcon = Icons.AutoMirrored.Filled.QueueMusic,
        modifier = modifier,
    )
}
