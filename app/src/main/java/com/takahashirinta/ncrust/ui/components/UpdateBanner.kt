package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.update.UpdateService
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「发现新版本 X.Y.Z · 查看」横幅（用户页顶部）。
 * 整条卡片可点击进入更新页，与 [SessionExpiredBanner] 保持同一套 Miuix 分组卡片语言。
 */
@Composable
fun UpdateAvailableBanner(
    version: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val primary = MiuixTheme.colorScheme.primary
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
        cornerRadius = NcrustRadius.Card,
        colors = CardDefaults.defaultColors(
            color = primary.copy(alpha = NcrustAlpha.TintedSurface),
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
        onClick = onOpen,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Update),
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(NcrustSize.IconSm),
            )
            Spacer(Modifier.width(NcrustSpacing.Md))
            Text(
                text = strings.updateAvailableBanner(version),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(NcrustSpacing.Sm))
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.size(NcrustSize.IconXs),
            )
        }
    }
}

/**
 * 导航栏「用户」图标角标，直接挂入 [top.yukonga.miuix.kmp.glass.GlassNavigationItem.badge]。
 * 状态在组件内部订阅，避免更新检查触发主界面重组。
 */
@Composable
fun UpdateNavDot(modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val state by UpdateService.state.collectAsState()
    if (!state.shouldNotify) return
    Badge(
        modifier = modifier.semantics { contentDescription = strings.updateDotDesc },
        containerColor = MiuixTheme.colorScheme.primary,
    )
}
