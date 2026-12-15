package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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

/** 四个主题按当前亮暗模式预览；色名和勾选标记不依赖色觉。 */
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

    Row(
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
    ) {
        presets.forEachIndexed { index, preset ->
            val isSelected = index == selectedIndex
            val swatchColor = preset.primaryFor(isDark)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm),
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = NcrustSize.MinTouchTarget)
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
                        .background(swatchColor),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = contrastColorFor(swatchColor),
                            modifier = Modifier.size(NcrustSize.IconSm),
                        )
                    }
                }
                Text(
                    text = colorNames.getOrElse(index) { preset.label },
                    color = colors.onSurface,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
