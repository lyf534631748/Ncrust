package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 后台活动授权弹窗（首次启动且尚未加入电池优化白名单时弹出）。
 */
@Composable
fun BackgroundActivityDialog(
    onAllow: () -> Unit,
    onLater: () -> Unit,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(show, onDismissFinished)

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = strings.batteryTitle,
        summary = strings.batteryMessage,
        onDismissRequest = onLater,
        onDismissFinished = handleDismissFinished,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
        ) {
            GlassDialogButton(
                onClick = onLater,
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f),
                pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f),
            ) {
                Text(text = strings.batteryLater, style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = onAllow,
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.weight(1f),
                pressedColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0f),
            ) {
                Text(text = strings.batteryAllow, style = MiuixTheme.textStyles.button)
            }
        }
    }
}
