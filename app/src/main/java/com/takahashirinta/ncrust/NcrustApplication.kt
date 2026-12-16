package com.takahashirinta.ncrust

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Bundle
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.network.CacheStrategy
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import coil3.request.addLastModifiedToFileCacheKey
import coil3.request.crossfade
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.player.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.Path.Companion.toOkioPath

/**
 * 全局 Application，提供 Coil ImageLoader 的分级缓存配置 + 内存压力响应。
 *
 * 分级依据设备总内存：
 * - ≤ 3GB：20MB 内存缓存（避免挤压音频缓冲）
 * - ≤ 6GB：36MB
 * - > 6GB：64MB
 *
 * 封面磁盘缓存上限 128MB，全局 Coil crossfade 默认关闭。
 *
 * onTrimMemory 分级响应：内存紧张时先清 ContentCache，再清 Coil 内存缓存，
 * 避免低端机后台被杀。
 */
class NcrustApplication : Application(), SingletonImageLoader.Factory {
    private var startedActivities = 0
    private val _hasVisibleActivity = MutableStateFlow(false)
    internal val hasVisibleActivity = _hasVisibleActivity.asStateFlow()
    internal val hasStartedActivity: Boolean get() = hasVisibleActivity.value

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (++startedActivities == 1) {
                    _hasVisibleActivity.value = true
                    PlaybackService.instance?.refreshProgressSampling(publishNow = true)
                }
            }
            override fun onActivityStopped(activity: Activity) {
                if (--startedActivities == 0) {
                    _hasVisibleActivity.value = false
                    PlaybackService.instance?.refreshProgressSampling()
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun newImageLoader(context: Context): ImageLoader {
        val memoryBytes = memoryCacheSizeBytes(context)
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(
                    cacheStrategy = { ArtworkCacheStrategy },
                    // Share the disk fill between startup warmup and visible copies of the URL.
                    concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
                ))
            }
            .addLastModifiedToFileCacheKey(true)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(memoryBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .maxSizeBytes(128L * 1024 * 1024)
                    .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                    .build()
            }
            .build()
    }

    private fun memoryCacheSizeBytes(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = info.totalMem / (1024 * 1024)
        return when {
            totalMb <= 3072 -> 20L * 1024 * 1024
            totalMb <= 6144 -> 36L * 1024 * 1024
            else -> 64L * 1024 * 1024
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 只能用精确匹配：`level >= TRIM_MEMORY_RUNNING_LOW` 会把 UI_HIDDEN(20) 和 BACKGROUND(40/60/80)
        // 也算进来，于是每次锁屏都清空图片缓存 —— 熄屏边听边播时，下一首封面只能冷解码（实测数百毫秒
        // 的 CPU/分配尖峰），正好落在蓝牙最容易被饿死的窗口里。
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> ContentCache.clearAll()
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                ContentCache.clearAll()
                imageLoader.memoryCache?.clear()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ContentCache.clearAll()
        imageLoader.memoryCache?.clear()
    }
}

/** 像旧版 respectCacheHeaders(false) 一样忽略缓存响应头，但不把 404 等失败写入磁盘。 */
@OptIn(ExperimentalCoilApi::class)
private object ArtworkCacheStrategy : CacheStrategy by CacheStrategy.DEFAULT {
    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult = if (networkResponse.code in 200..299 || networkResponse.code == 304) {
        CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
    } else {
        CacheStrategy.WriteResult.DISABLED
    }
}

