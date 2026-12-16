package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class SongMenuAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

/** 播放列表操作表的抬头信息；首页卡片、搜索结果与库页行各自只带得出这些字段。 */
data class PlaylistMenuTarget(
    val id: Long,
    val name: String,
    val coverUrl: String?,
    val trackCount: Int = -1,
    val creator: String? = null,
)

@Composable
fun SongMenuSheet(
    song: SongItem,
    actions: List<SongMenuAction>,
    onDismiss: () -> Unit,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    ActionMenuSheet(
        coverUrl = song.album?.picUrl,
        placeholder = Icons.Default.MusicNote,
        title = song.name,
        subtitle = song.artists?.joinToString("/") { it.name } ?: "",
        caption = song.album?.name,
        actions = actions,
        onDismiss = onDismiss,
        show = show,
        onDismissFinished = onDismissFinished,
    )
}

/** 播放列表长按的自下而上操作表：与歌曲菜单同一版式，只换抬头。 */
@Composable
fun PlaylistMenuSheet(
    target: PlaylistMenuTarget,
    actions: List<SongMenuAction>,
    onDismiss: () -> Unit,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    ActionMenuSheet(
        coverUrl = target.coverUrl,
        placeholder = Icons.AutoMirrored.Filled.QueueMusic,
        title = target.name,
        subtitle = target.creator.orEmpty(),
        caption = target.trackCount.takeIf { it >= 0 }?.let { s.trackCount(it) },
        actions = actions,
        onDismiss = onDismiss,
        show = show,
        onDismissFinished = onDismissFinished,
    )
}

@Composable
private fun ActionMenuSheet(
    coverUrl: String?,
    title: String,
    subtitle: String,
    caption: String?,
    placeholder: ImageVector,
    actions: List<SongMenuAction>,
    onDismiss: () -> Unit,
    show: Boolean,
    onDismissFinished: (() -> Unit)?,
) {
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(show, onDismissFinished)

    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
        onDismissFinished = handleDismissFinished,
        progressiveBlur = false,
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding)
                .padding(bottom = NcrustSpacing.Md),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = NcrustSpacing.Md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NcrustArtwork(
                    model = coverUrl?.let(CoverUrls::small),
                    contentDescription = null,
                    cornerRadius = NcrustRadius.Sm,
                    placeholderIcon = placeholder,
                    modifier = Modifier.size(NcrustSize.ArtworkRow),
                )
                Spacer(Modifier.width(NcrustSpacing.Lg))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Xxs),
                ) {
                    Text(
                        text = title,
                        color = colors.onSurface,
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = colors.primary,
                            style = MiuixTheme.textStyles.footnote1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!caption.isNullOrEmpty()) {
                        Text(
                            text = caption,
                            color = colors.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.dividerLine)
            Spacer(Modifier.height(NcrustSpacing.Xs))

            actions.forEach { action ->
                Button(
                    onClick = {
                        action.onClick()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = NcrustRadius.Sm,
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(horizontal = NcrustSpacing.Sm, vertical = NcrustSpacing.Md + NcrustSpacing.Xxs),
                    colors = ButtonDefaults.buttonColors(color = Color.Transparent),
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(NcrustSize.IconMd),
                    )
                    Spacer(Modifier.width(NcrustSpacing.Lg))
                    Text(
                        text = action.label,
                        modifier = Modifier.weight(1f),
                        color = colors.onSurface,
                        style = MiuixTheme.textStyles.body1,
                    )
                }
            }
        }
    }
}
