package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTokens
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 登录失效横幅（首页 / 资料库顶部）。整条卡片可点击直接进入重新登录流程。
 */
@Composable
fun SessionExpiredBanner(
    onRelogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val warning = NcrustTokens.semantic.warning
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
        cornerRadius = NcrustRadius.Card,
        colors = CardDefaults.defaultColors(
            color = warning.copy(alpha = NcrustAlpha.TintedSurface),
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
        onClick = onRelogin,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = warning,
                modifier = Modifier.size(NcrustSize.IconSm),
            )
            Spacer(Modifier.width(NcrustSpacing.Md))
            Text(
                text = strings.sessionExpiredBanner,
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
