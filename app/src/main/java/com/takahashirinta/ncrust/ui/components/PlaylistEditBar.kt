package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 歌单内编辑态的上下文工具条：固定一行 56dp，选中数变化、顺序变化都不改变它的高度。
 * 顺序被拖动过时整条切换为「顺序已调整 · 保存顺序」，此时选择动作暂停。
 *
 * [progress] 0→1 自上方滑入，只在 graphicsLayer 读取。
 */
@Composable
fun PlaylistEditBar(
    progress: () -> Float,
    selectionCount: Int,
    totalCount: Int,
    owned: Boolean,
    orderChanged: Boolean,
    busy: Boolean,
    onExit: () -> Unit,
    onToggleAll: () -> Unit,
    onRemove: () -> Unit,
    onAddTo: () -> Unit,
    onSaveOrder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalStrings.current.playlists
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val t = progress()
                translationY = -size.height * (1f - t)
                alpha = t
            }
            .background(colors.surfaceContainer)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = NcrustSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onExit) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = p.done,
                    tint = colors.onSurface,
                    modifier = Modifier.size(NcrustSize.IconSm),
                )
            }
            Text(
                text = when {
                    orderChanged -> p.orderChanged
                    selectionCount == 0 -> p.selectTracks
                    else -> p.selectionCount(selectionCount)
                },
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = NcrustSpacing.Xs),
            )
            if (orderChanged) {
                BarTextAction(p.saveOrder, enabled = !busy, onClick = onSaveOrder, primary = true)
            } else {
                val all = totalCount > 0 && selectionCount == totalCount
                BarIconAction(
                    icon = if (all) Icons.Default.Deselect else Icons.Default.SelectAll,
                    label = p.selectAll,
                    enabled = !busy && totalCount > 0,
                    onClick = onToggleAll,
                )
                BarIconAction(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    label = p.add,
                    enabled = !busy && selectionCount > 0,
                    onClick = onAddTo,
                )
                if (owned) {
                    BarIconAction(
                        icon = Icons.Default.PlaylistRemove,
                        label = p.remove,
                        enabled = !busy && selectionCount > 0,
                        onClick = onRemove,
                    )
                }
            }
        }
        HorizontalDivider(color = colors.dividerLine)
    }
}

@Composable
internal fun BarIconAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    // Miuix IconButton 在 enabled=false 时会移除 clickable 语义；补齐标准禁用按钮语义（mergeDescendants + Role.Button + disabled + noop onClick）以与 TalkBack 及 Compose clickable(enabled = false) 行为一致。
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
            if (!enabled) {
                disabled()
                onClick { false }
            }
        },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.onSurface else colors.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled),
            modifier = Modifier.size(NcrustSize.IconMd),
        )
    }
}

/** 文字型动作按钮：主操作用主题强调填充，次操作用透明文字按钮。 */
@Composable
internal fun BarTextAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    primary: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val buttonColors = if (primary) {
        ButtonDefaults.textButtonColorsPrimary()
    } else {
        ButtonDefaults.textButtonColors(
            color = Color.Transparent,
            textColor = colors.onSurface,
            disabledColor = Color.Transparent,
            disabledTextColor = colors.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled),
        )
    }
    TextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        colors = buttonColors,
        insideMargin = PaddingValues(horizontal = NcrustSpacing.Md, vertical = NcrustSpacing.Sm),
        modifier = Modifier.padding(horizontal = NcrustSpacing.Xs),
    )
}
