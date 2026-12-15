package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一媒体封面组件。
 * 收口圆角裁切、占位底色、空封面兜底图标与 ContentScale，避免各页面散落重复 AsyncImage 样式。
 */
@Composable
fun NcrustArtwork(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = NcrustRadius.Sm,
    shape: Shape = RoundedCornerShape(cornerRadius),
    placeholderIcon: ImageVector? = Icons.Default.MusicNote,
    placeholderIconSize: Dp? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val placeholderBg = MiuixTheme.colorScheme.surfaceContainerHighest
    val placeholderTint = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val isBlankUrl = model == null || (model is String && model.isBlank())

    Box(
        modifier = modifier
            .clip(shape)
            .background(placeholderBg),
        contentAlignment = Alignment.Center,
    ) {
        if (isBlankUrl && placeholderIcon != null) {
            Icon(
                imageVector = placeholderIcon,
                contentDescription = contentDescription,
                tint = placeholderTint,
                modifier = if (placeholderIconSize != null) Modifier.size(placeholderIconSize) else Modifier,
            )
        } else {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                placeholder = ColorPainter(placeholderBg),
                error = ColorPainter(placeholderBg),
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}
