package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.takahashirinta.ncrust.network.AlbumSearchItem
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 专辑搜索结果行，统一收口于 ui/components，支持长按唤起玻璃上下文菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumSearchItem(
    album: AlbumSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuItems: List<DropdownItem> = emptyList(),
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val publishYear = remember(album.publishTime) {
        album.publishTime?.let {
            SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(it))
        }.orEmpty()
    }
    var showMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (menuItems.isNotEmpty()) { { showMenu = true } } else null,
                )
                .padding(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NcrustArtwork(
                model = CoverUrls.small(album.picUrl),
                contentDescription = strings.albumCoverDesc,
                modifier = Modifier.size(NcrustSize.ArtworkPlaylistRow),
                cornerRadius = NcrustRadius.Sm,
                placeholderIcon = Icons.Default.Album,
            )
            Spacer(Modifier.width(NcrustSpacing.Md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    color = colors.onSurface,
                    style = textStyles.body1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(album.artist?.name ?: strings.unknownArtist)
                        if (publishYear.isNotEmpty()) append(" · $publishYear")
                        album.company?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    },
                    color = colors.onSurfaceVariantSummary,
                    style = textStyles.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            album.size?.let { count ->
                Spacer(Modifier.width(NcrustSpacing.Sm))
                Text(
                    text = strings.trackCount(count),
                    color = colors.onSurfaceVariantSummary,
                    style = NcrustTypographyTokens.tabular(textStyles.footnote1),
                )
            }
        }
        if (menuItems.isNotEmpty()) {
            val backdrop = LocalOverlayBackdrop.current
            OverlayCascadingListPopup(
                show = showMenu,
                entries = remember(menuItems) { listOf(DropdownEntry(menuItems)) },
                onDismissRequest = { showMenu = false },
                onDismissFinished = rememberOverlayDismissFinished(showMenu),
                alignment = PopupPositionProvider.Align.End,
                surface = glassSurface(backdrop, GlassPopupDefaults.visuals()),
            )
        }
    }
}
