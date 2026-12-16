package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.takahashirinta.ncrust.playlist.PlaylistBatch
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 破坏性动作的极简毛玻璃确认弹窗：一句说明 + 取消/确认。
 * 写操作仍走完整的「备份 → 提交 → 读回」，结果由 [PlaylistBatchDialog] 或面板结果页承接。
 */
@Composable
fun PlaylistConfirmDialog(
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(show, onDismissFinished)

    GlassDialog(
        show = show,
        backdrop = backdrop,
        summary = text,
        onDismissRequest = onDismiss,
        onDismissFinished = handleDismissFinished,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
        ) {
            GlassDialogButton(
                onClick = onDismiss,
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f),
                pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f),
            ) {
                Text(text = s.cancel, style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = onConfirm,
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f),
                pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f),
            ) {
                Text(text = confirmLabel, style = MiuixTheme.textStyles.button, maxLines = 1)
            }
        }
    }
}

/**
 * 批量删除的失败汇总弹窗。进度与全部成功由 [PlaylistNoticeHost] 承接；
 * 仅存在未完成项时弹出，如实给出已删除 / 未完成数量与第一个失败原因。
 */
@Composable
fun PlaylistBatchDialog(
    batch: PlaylistBatch,
    onDismiss: () -> Unit,
) {
    val visible = batch.visible && !batch.running
    val p = LocalStrings.current.playlists
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(visible)

    if (!visible) return

    GlassDialog(
        show = true,
        backdrop = backdrop,
        title = p.delete,
        onDismissRequest = onDismiss,
        onDismissFinished = handleDismissFinished,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
        ) {
            Text(
                text = p.batchSummary(batch.deleted, batch.failed),
                color = colors.onSurface,
                style = MiuixTheme.textStyles.body1,
            )
            batch.problem?.let {
                Text(
                    text = playlistProblemText(it, p),
                    color = colors.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2,
                )
            }
            Spacer(Modifier.height(NcrustSpacing.Sm))
            GlassDialogButton(
                onClick = onDismiss,
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.fillMaxWidth(),
                pressedColor = colors.onBackground.copy(alpha = 0f),
            ) {
                Text(text = p.done, style = MiuixTheme.textStyles.button)
            }
        }
    }
}
