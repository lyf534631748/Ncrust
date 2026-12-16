package com.takahashirinta.ncrust

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Bundle
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.takahashirinta.ncrust.cache.ContentCache
import com.takahashirinta.ncrust.player.PlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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
class NcrustApplication : Application(), ImageLoaderFactory {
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

    override fun newImageLoader(): ImageLoader {
        val memoryBytes = memoryCacheSizeBytes(this)
        return ImageLoader.Builder(this)
            .respectCacheHeaders(false)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(memoryBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .maxSizeBytes(128L * 1024 * 1024)
                    .directory(cacheDir.resolve("image_cache"))
                    .build()
            }
            .build()
    }

    private fun memoryCacheSizeBytes(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = info.totalMem / (1024 * 1024)
        return when {
            totalMb <= 3072 -> 20 * 1024 * 1024
            totalMb <= 6144 -> 36 * 1024 * 1024
            else -> 64 * 1024 * 1024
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
                Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ContentCache.clearAll()
        Coil.imageLoader(this).memoryCache?.clear()
    }
}

