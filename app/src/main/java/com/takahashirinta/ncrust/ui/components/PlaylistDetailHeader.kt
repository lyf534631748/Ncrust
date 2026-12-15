package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌单详情页头。播放保持主操作；高频管理动作平铺为圆角次级按钮，破坏性的「删除」收进「⋯」毛玻璃弹出菜单。
 * [dimmed] 为编辑态提供：按钮保留原位只降低不透明度，避免页头高度随模式变化。
 */
@Composable
fun PlaylistDetailHeader(
    coverUrl: String?,
    title: String,
    privacy: String?,
    trackCount: Int,
    description: String,
    complete: Boolean,
    management: Boolean,
    owned: Boolean,
    onPlay: (() -> Unit)?,
    onEditTracks: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    dimmed: () -> Float = { 0f },
    subscribed: Boolean? = null,
    subscribing: Boolean = false,
    onToggleSubscribe: () -> Unit = {},
) {
    val s = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    var menu by remember { mutableStateOf(false) }
    var expanded by remember(description) { mutableStateOf(false) }
    val handleMenuDismissFinished = rememberOverlayDismissFinished(menu)
    LaunchedEffect(management, owned) { menu = false }

    val metadata: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.onSurface,
                    style = MiuixTheme.textStyles.title2.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(NcrustSpacing.Xs + NcrustSpacing.Xxs))
                Text(
                    text = listOfNotNull(privacy, s.trackCountSongs(trackCount)).joinToString(" · "),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            if (onPlay != null) {
                Spacer(Modifier.width(NcrustSpacing.Lg))
                PlayAllButton(size = NcrustSize.MinTouchTarget, onClick = onPlay)
            }
        }
        if (description.isNotBlank()) {
            Spacer(Modifier.height(NcrustSpacing.Md))
            Text(
                text = description,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded },
            )
        }
        if (!complete) {
            Spacer(Modifier.height(NcrustSpacing.Md))
            Text(
                text = s.playlists.incomplete,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
        val canSubscribe = management && !owned && subscribed != null
        if (management && (onEditTracks != null || owned || canSubscribe)) {
            Spacer(Modifier.height(NcrustSpacing.Lg))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 1f - 0.62f * dimmed().coerceIn(0f, 1f) },
                horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canSubscribe) {
                    HeaderActionChip(
                        icon = if (subscribed == true) Icons.Default.LibraryAddCheck else Icons.Default.LibraryAdd,
                        label = if (subscribed == true) s.playlists.subscribedLabel else s.playlists.subscribe,
                        enabled = !subscribing,
                        onClick = onToggleSubscribe,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (onEditTracks != null) {
                    HeaderActionChip(
                        icon = Icons.Default.Checklist,
                        label = if (owned) s.playlists.editTracks else s.playlists.selectTracks,
                        enabled = true,
                        onClick = onEditTracks,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (owned) {
                    HeaderActionChip(
                        icon = Icons.Default.Edit,
                        label = s.playlists.editInfo,
                        enabled = true,
                        onClick = onEdit,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreHoriz,
                                contentDescription = s.playlists.manage,
                                tint = colors.onSurface,
                                modifier = Modifier.size(NcrustSize.IconMd),
                            )
                        }
                        OverlayCascadingListPopup(
                            show = menu,
                            entries = listOf(
                                DropdownEntry(
                                    items = listOf(
                                        DropdownItem(
                                            text = s.playlists.delete,
                                            onClick = {
                                                menu = false
                                                onDelete()
                                            },
                                        ),
                                    ),
                                ),
                            ),
                            onDismissRequest = { menu = false },
                            onDismissFinished = handleMenuDismissFinished,
                            alignment = PopupPositionProvider.Align.BottomEnd,
                            surface = glassSurface(backdrop, GlassPopupDefaults.visuals()),
                        )
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = NcrustSpacing.PageHorizontal,
                        end = NcrustSpacing.PageHorizontal,
                        top = 64.dp,
                        bottom = NcrustSpacing.Xxl,
                    ),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Xxl),
            ) {
                PlaylistArtwork(
                    url = coverUrl,
                    modifier = Modifier.size(220.dp),
                    large = true,
                    cornerRadius = NcrustRadius.Card,
                )
                Column(Modifier.weight(1f), content = metadata)
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                PlaylistArtwork(
                    url = coverUrl,
                    modifier = if (coverUrl.isNullOrBlank()) {
                        Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    },
                    large = true,
                    cornerRadius = 0.dp,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = NcrustSpacing.PageHorizontal,
                            end = NcrustSpacing.PageHorizontal,
                            top = NcrustSpacing.Xl,
                            bottom = NcrustSpacing.Md,
                        ),
                    content = metadata,
                )
            }
        }
    }
}

@Composable
private fun HeaderActionChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        cornerRadius = NcrustRadius.Card,
        colors = ButtonDefaults.buttonColors(
            color = colors.surfaceContainer,
            disabledColor = colors.surfaceContainer,
        ),
        minWidth = 0.dp,
        minHeight = 38.dp,
        insideMargin = PaddingValues(horizontal = NcrustSpacing.Md + NcrustSpacing.Xxs, vertical = NcrustSpacing.Sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.onSurface else colors.onSurfaceVariantSummary,
            modifier = Modifier.size(NcrustSize.IconXs),
        )
        Spacer(Modifier.width(NcrustSpacing.Xs + NcrustSpacing.Xxs))
        Text(
            text = label,
            color = if (enabled) colors.onSurface else colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
