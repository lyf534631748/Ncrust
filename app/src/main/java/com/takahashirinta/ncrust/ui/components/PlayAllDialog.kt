package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Keeps the dialog mounted on exit while retaining only the replacement action selected at confirmation. */
internal class PlayAllDialogState {
    var isOpen by mutableStateOf(false)
        private set
    private var show by mutableStateOf(false)
    private var afterExit: (() -> Unit)? = null

    fun open() {
        if (isOpen) return
        isOpen = true
        show = true
    }

    @Composable
    fun Content(
        songCount: Int,
        prepareReplace: () -> (() -> Unit)?,
        onInsertNext: () -> Unit,
        onAppendToQueue: (() -> Unit)? = null,
        onClosed: () -> Unit = {},
    ) {
        if (!isOpen) return
        PlayAllDialog(
            songCount = songCount,
            onDismiss = { show = false },
            onReplaceAndPlay = { if (show) afterExit = prepareReplace() },
            onInsertNext = { if (show) onInsertNext() },
            onAppendToQueue = onAppendToQueue?.let { append -> { if (show) append() } },
            show = show,
            onDismissFinished = {
                val play = afterExit
                afterExit = null
                isOpen = false
                onClosed()
                play?.invoke()
            },
        )
    }
}

/**
 * 整列表操作对话框：替换队列并播放 / 插到下一首 / 追加到队尾。
 *
 * [onAppendToQueue] 默认 null = 不显示第三项（专辑、歌单详情保持两项操作）。
 */
@Composable
fun PlayAllDialog(
    songCount: Int,
    onDismiss: () -> Unit,
    onReplaceAndPlay: () -> Unit,
    onInsertNext: () -> Unit,
    onAppendToQueue: (() -> Unit)? = null,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(show, onDismissFinished)

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = strings.songCountFormat(songCount),
        onDismissRequest = onDismiss,
        onDismissFinished = handleDismissFinished,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PlayAllOptionRow(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                iconTint = colors.primary,
                title = strings.playNowTitle,
                description = strings.playNowDesc,
                onClick = {
                    onReplaceAndPlay()
                    onDismiss()
                },
            )
            HorizontalDivider(color = colors.dividerLine)
            PlayAllOptionRow(
                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                iconTint = colors.onSurface,
                title = strings.insertNextTitle,
                description = strings.insertNextDesc,
                onClick = {
                    onInsertNext()
                    onDismiss()
                },
            )
            if (onAppendToQueue != null) {
                HorizontalDivider(color = colors.dividerLine)
                PlayAllOptionRow(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    iconTint = colors.onSurface,
                    title = strings.appendQueueTitle,
                    description = strings.appendQueueDesc,
                    onClick = {
                        onAppendToQueue()
                        onDismiss()
                    },
                )
            }
            Spacer(Modifier.height(NcrustSpacing.Lg))
            GlassDialogButton(
                onClick = onDismiss,
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = strings.cancel, style = MiuixTheme.textStyles.button)
            }
        }
    }
}

@Composable
private fun PlayAllOptionRow(
    title: String,
    description: String,
    iconTint: Color,
    onClick: () -> Unit,
    painter: Painter? = null,
    imageVector: ImageVector? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NcrustRadius.Sm))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = NcrustSpacing.Sm, vertical = NcrustSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (painter != null) {
            Icon(
                painter = painter,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(NcrustSize.IconMd),
            )
        } else if (imageVector != null) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(NcrustSize.IconMd),
            )
        }
        Spacer(Modifier.width(NcrustSpacing.Lg))
        Column {
            Text(
                text = title,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.height(NcrustSpacing.Xxs))
            Text(
                text = description,
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}
