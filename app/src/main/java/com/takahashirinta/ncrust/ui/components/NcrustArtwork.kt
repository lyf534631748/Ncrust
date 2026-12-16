package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一媒体封面组件。
 *
 * URL 含图床尺寸参数，不同缩略版本分别缓存。Tab 重建时同步复用同 URL 的内存图，
 * Coil 仍按当前布局请求合适的尺寸；冷加载只显示主题底色，不淡入。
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
    onPreviewChanged: ((ImageBitmap?) -> Unit)? = null,
) {
    val placeholderBg = MiuixTheme.colorScheme.surfaceContainer
    val placeholderTint = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val isBlankUrl = model == null || (model is String && model.isBlank())
    val context = LocalContext.current
    if (isBlankUrl && onPreviewChanged != null) SideEffect { onPreviewChanged(null) }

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
        } else if (!isBlankUrl) {
            val imageLoader = context.imageLoader
            val request = remember(model, context) {
                val url = model as? String
                ImageRequest.Builder(context)
                    .data(model)
                    .apply {
                        if (url != null) {
                            memoryCacheKey(url)
                            diskCacheKey(url)
                        }
                    }
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(false)
                    .build()
            }
            // Coil 的 placeholderMemoryCacheKey 在异步请求启动时才读取，首绘可能仍是空的。
            // 换 URL 时一起换 painter 和首帧图，避免复用惰性条目时串图。
            key(request, imageLoader) {
                var cachedArtwork by remember {
                    mutableStateOf(request.memoryCacheKey?.let { cacheKey ->
                        val image = imageLoader.memoryCache?.get(MemoryCache.Key(cacheKey, request.memoryCacheKeyExtras))?.image
                        (image as? BitmapImage)?.bitmap?.asImageBitmap()
                    })
                }
                var loadedArtwork by remember { mutableStateOf<ImageBitmap?>(null) }
                if (onPreviewChanged != null) SideEffect { onPreviewChanged(loadedArtwork ?: cachedArtwork) }
                cachedArtwork?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = contentScale,
                    )
                }
                AsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                    onSuccess = { result ->
                        if (onPreviewChanged != null) {
                            loadedArtwork = (result.result.image as? BitmapImage)?.bitmap?.asImageBitmap()
                        }
                        cachedArtwork = null
                    },
                )
            }
        }
    }
}
