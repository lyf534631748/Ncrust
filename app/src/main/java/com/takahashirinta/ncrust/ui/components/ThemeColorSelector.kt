package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.theme.ThemeColorPreset
import com.takahashirinta.ncrust.ui.theme.contrastColorFor
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTokens
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 主题色选择器：6 个圆角色块一行排列，随当前亮暗模式展示对应主色（含素白浅色反转）。
 */
@Composable
fun ThemeColorSelector(
    selectedIndex: Int,
    presets: List<ThemeColorPreset>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorNames = LocalStrings.current.themeColorNames
    val isDark = NcrustTokens.isDark
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(NcrustRadius.Md)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
        ) {
            presets.forEachIndexed { index, preset ->
                val isSelected = index == selectedIndex
                val swatchColor = preset.primaryFor(isDark)
                val checkColor = contrastColorFor(swatchColor)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(shape)
                        .then(
                            if (isSelected) {
                                Modifier
                                    .border(2.dp, colors.onSurface, shape)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(NcrustRadius.Sm))
                            } else {
                                Modifier.border(1.dp, colors.dividerLine, shape)
                            },
                        )
                        .background(swatchColor)
                        .clickable(role = Role.RadioButton) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = colorNames.getOrElse(index) { preset.label },
                            tint = checkColor,
                            modifier = Modifier.size(NcrustSize.IconSm),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Text(
            text = colorNames.getOrElse(selectedIndex) {
                presets.getOrElse(selectedIndex) { presets[0] }.label
            },
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
    }
}
