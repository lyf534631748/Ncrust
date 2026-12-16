package com.takahashirinta.ncrust.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Scale
import com.takahashirinta.ncrust.network.CoverUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 播放器模糊封面背景的离线低分辨率预模糊缓存。
 *
 * 将封面按 72x72 小尺寸解码并在后台线程做一次三趟可分离盒式模糊（近似高斯），
 * 绘制时直接放大预模糊的位图，无需创建全屏 RenderEffect。
 */
internal object ArtworkBlurCache {
    private const val TARGET_SIZE_PX = 72
    private const val BLUR_RADIUS = 7
    private const val MAX_ENTRIES = 12

    private val cache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {}

    fun peek(picUrl: String?): ImageBitmap? {
        if (picUrl.isNullOrBlank()) return null
        return cache.get(picUrl)
    }

    suspend fun loadOrBlur(context: Context, picUrl: String): ImageBitmap? {
        cache.get(picUrl)?.let { return it }
        val url = CoverUrls.small(picUrl) ?: return null
        return withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context)
                .data(url)
                .diskCacheKey(url)
                .size(TARGET_SIZE_PX, TARGET_SIZE_PX)
                .scale(Scale.FILL)
                .allowHardware(false)
                .crossfade(false)
                .build()
            val result = context.imageLoader.execute(request)
            val src = ((result as? SuccessResult)?.image as? BitmapImage)?.bitmap ?: return@withContext null

            val blurred = withContext(Dispatchers.Default) {
                val scaled = if (src.width == TARGET_SIZE_PX && src.height == TARGET_SIZE_PX && src.config == Bitmap.Config.ARGB_8888) {
                    src.copy(Bitmap.Config.ARGB_8888, true)
                } else {
                    val tmp = Bitmap.createScaledBitmap(src, TARGET_SIZE_PX, TARGET_SIZE_PX, true)
                    if (tmp.config == Bitmap.Config.ARGB_8888 && tmp.isMutable) tmp
                    else tmp.copy(Bitmap.Config.ARGB_8888, true).also {
                        if (tmp !== src) tmp.recycle()
                    }
                }
                separableBoxBlurInPlace(scaled, BLUR_RADIUS, passes = 3)
                scaled.asImageBitmap()
            }
            cache.put(picUrl, blurred)
            blurred
        }
    }

    /**
     * 滑动窗口分别计算横、纵两方向的模糊，每趟遍历像素一次。
     */
    private fun separableBoxBlurInPlace(bitmap: Bitmap, radius: Int, passes: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1 || radius <= 0) return
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val window = radius * 2 + 1
        repeat(passes) {
            // 水平方向
            for (y in 0 until h) {
                val row = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = pixels[row + i.coerceIn(0, w - 1)]
                    rSum += (c ushr 16) and 0xFF
                    gSum += (c ushr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    temp[row + x] = (0xFF shl 24) or
                        ((rSum / window) shl 16) or
                        ((gSum / window) shl 8) or
                        (bSum / window)
                    val outIdx = (x - radius).coerceIn(0, w - 1)
                    val inIdx = (x + radius + 1).coerceIn(0, w - 1)
                    val cOut = pixels[row + outIdx]
                    val cIn = pixels[row + inIdx]
                    rSum += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    gSum += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
            // 垂直方向
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = temp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (c ushr 16) and 0xFF
                    gSum += (c ushr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = (0xFF shl 24) or
                        ((rSum / window) shl 16) or
                        ((gSum / window) shl 8) or
                        (bSum / window)
                    val outIdx = (y - radius).coerceIn(0, h - 1)
                    val inIdx = (y + radius + 1).coerceIn(0, h - 1)
                    val cOut = temp[outIdx * w + x]
                    val cIn = temp[inIdx * w + x]
                    rSum += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    gSum += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
