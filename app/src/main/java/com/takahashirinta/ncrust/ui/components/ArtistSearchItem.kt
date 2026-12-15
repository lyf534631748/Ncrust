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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.takahashirinta.ncrust.network.ArtistSearchItem
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌手搜索结果行，圆形头像 + 别名/统计信息，支持长按唤起玻璃上下文菜单。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistSearchItem(
    artist: ArtistSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuItems: List<DropdownItem> = emptyList(),
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val aliasStr = remember(artist.alias) { artist.alias?.joinToString(" / ").orEmpty() }
    val transStr = artist.trans.orEmpty()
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
                model = CoverUrls.small(artist.picUrl),
                contentDescription = strings.artistAvatarDesc,
                modifier = Modifier.size(NcrustSize.ArtworkPlaylistRow),
                shape = CircleShape,
                placeholderIcon = Icons.Default.Person,
            )
            Spacer(Modifier.width(NcrustSpacing.Md))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.name,
                        color = colors.onSurface,
                        style = textStyles.body1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (transStr.isNotEmpty()) {
                        Text(
                            text = " · $transStr",
                            color = colors.onSurfaceVariantSummary,
                            style = textStyles.body2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (aliasStr.isNotEmpty()) {
                    Text(
                        text = aliasStr,
                        color = colors.onSurfaceVariantSummary,
                        style = textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = strings.artistStats(artist.albumSize ?: 0, artist.musicSize ?: 0),
                    color = colors.onSurfaceVariantSummary,
                    style = textStyles.footnote1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
