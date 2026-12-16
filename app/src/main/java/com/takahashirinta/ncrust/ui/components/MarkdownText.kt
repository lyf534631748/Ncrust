package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 轻量 Markdown 渲染器（支持 h1~h3、粗斜体、行内/围栏代码、图片、链接、列表与 GFM 表格）。
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles

    Column(modifier = modifier) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Line -> MarkdownLine(block.text)
                is MarkdownBlock.Table -> MarkdownTable(block)
                is MarkdownBlock.Code -> BasicText(
                    text = block.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NcrustRadius.Sm))
                        .background(colors.surfaceContainerHighest)
                        .padding(NcrustSpacing.Md),
                    style = textStyles.body2.copy(
                        color = colors.onSurface,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MarkdownLine(line: String) {
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val onSurface = colors.onSurface
    val codeBg = colors.surfaceContainerHighest

    when {
        line.trimStart().startsWith("![") -> {
            val alt = line.substringAfter("![").substringBefore("]")
            val url = line.substringAfter("](").substringBefore(")")
            if (url.isNotBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = alt.ifBlank { null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = NcrustSpacing.Sm)
                        .clip(RoundedCornerShape(NcrustRadius.Md)),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                )
            }
        }
        line.trimStart().matches(Regex("^[-*]{3,}$")) -> {
            Spacer(Modifier.height(NcrustSpacing.Sm))
            HorizontalDivider()
            Spacer(Modifier.height(NcrustSpacing.Sm))
        }
        line.trimStart().startsWith("### ") -> {
            Spacer(Modifier.height(NcrustSpacing.Lg))
            Text(
                text = line.trimStart().removePrefix("### "),
                color = onSurface,
                style = textStyles.title4,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(NcrustSpacing.Sm))
        }
        line.trimStart().startsWith("## ") -> {
            Spacer(Modifier.height(NcrustSpacing.Xl))
            Text(
                text = line.trimStart().removePrefix("## "),
                color = onSurface,
                style = textStyles.title3,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(NcrustSpacing.Sm))
        }
        line.trimStart().startsWith("# ") -> {
            Spacer(Modifier.height(NcrustSpacing.Xxl))
            Text(
                text = line.trimStart().removePrefix("# "),
                color = colors.primary,
                style = textStyles.title2,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(NcrustSpacing.Sm))
        }
        line.trimStart().startsWith("- ") -> {
            Row(modifier = Modifier.padding(start = NcrustSpacing.Lg, top = NcrustSpacing.Xs, bottom = NcrustSpacing.Xs)) {
                Text("•", color = colors.primary, style = textStyles.body1)
                Spacer(Modifier.width(NcrustSpacing.Sm))
                BasicText(
                    text = parseInlineMarkdown(line.trimStart().removePrefix("- "), onSurface, codeBg),
                    style = textStyles.body1.copy(color = onSurface.copy(alpha = NcrustAlpha.High)),
                )
            }
        }
        line.isBlank() -> {
            Spacer(Modifier.height(NcrustSpacing.Md))
        }
        else -> {
            Spacer(Modifier.height(NcrustSpacing.Xs))
            BasicText(
                text = parseInlineMarkdown(line, onSurface, codeBg),
                style = textStyles.body1.copy(color = onSurface.copy(alpha = NcrustAlpha.High)),
            )
            Spacer(Modifier.height(NcrustSpacing.Xs))
        }
    }
}

@Composable
private fun MarkdownTable(table: MarkdownBlock.Table) {
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(vertical = NcrustSpacing.Sm)
            .clip(RoundedCornerShape(NcrustRadius.Sm)),
    ) {
        val cellWidth = maxOf(144.dp, maxWidth / table.header.size)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            (listOf(table.header) + table.rows).forEachIndexed { rowIndex, cells ->
                Row(
                    Modifier.background(
                        if (rowIndex == 0) colors.surfaceContainerHighest else Color.Transparent,
                    ),
                ) {
                    cells.forEachIndexed { column, cell ->
                        BasicText(
                            text = parseInlineMarkdown(cell, colors.onSurface, colors.surfaceContainerHighest),
                            modifier = Modifier
                                .width(cellWidth)
                                .padding(NcrustSpacing.Md),
                            style = textStyles.body2.copy(
                                color = colors.onSurface,
                                fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                textAlign = when (table.alignment[column]) {
                                    CellAlignment.START -> TextAlign.Start
                                    CellAlignment.CENTER -> TextAlign.Center
                                    CellAlignment.END -> TextAlign.End
                                },
                            ),
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

internal fun parseInlineMarkdown(line: String, onBg: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        when {
            line[i] == '[' -> {
                val labelEnd = line.indexOf("](", i + 1)
                val urlEnd = if (labelEnd >= 0) line.indexOf(')', labelEnd + 2) else -1
                val url = if (urlEnd >= 0) line.substring(labelEnd + 2, urlEnd) else ""
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    withLink(
                        LinkAnnotation.Url(
                            url,
                            TextLinkStyles(
                                SpanStyle(
                                    color = onBg,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                        ),
                    ) {
                        append(parseInlineMarkdown(line.substring(i + 1, labelEnd), onBg, codeBg))
                    }
                    i = urlEnd + 1
                } else {
                    append(line[i++])
                }
            }
            line.startsWith("**", i) -> {
                val end = line.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onBg)) {
                        append(line.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(line[i++])
                }
            }
            line.startsWith("*", i) -> {
                val end = line.indexOf("*", i + 1)
                if (end != -1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = onBg)) {
                        append(line.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(line[i++])
                }
            }
            line.startsWith("`", i) -> {
                val end = line.indexOf("`", i + 1)
                if (end != -1) {
                    withStyle(SpanStyle(background = codeBg, color = onBg)) {
                        append(line.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(line[i++])
                }
            }
            else -> append(line[i++])
        }
    }
}
