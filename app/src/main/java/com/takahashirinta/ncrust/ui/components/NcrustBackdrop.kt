package com.takahashirinta.ncrust.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 捕获主页面内容区（HorizontalPager + MainNavGraph）的 Backdrop。
 * 由底栏 GlassNavigationBar、宽屏 GlassNavigationRail、折叠态悬浮 Glass MiniPlayer 与通知条采样，
 * 与外层覆盖层严格隔离以避免采样自循环。
 */
val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 捕获完整持久壳层（页面内容 + 导航栏 + 播放器覆盖层 + 通知条）的 Backdrop。
 * 位于根 Scaffold 的 MiuixPopupHost 之下，供 GlassDialog、GlassBottomSheet、
 * GlassDropdownPreference 与玻璃上下文菜单采样，即使播放器展开时弹窗仍可模糊其背景。
 */
val LocalOverlayBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 根壳层 Backdrop 的活跃消费方集合（按需采集，参考 Melox MiuixBlur 设计）：
 * 仅在弹窗、底部抽屉或玻璃菜单可见/退场动画期间开启根层离屏捕获，常态滑动零额外离屏开销。
 */
val LocalOverlayBackdropConsumers = compositionLocalOf<SnapshotStateMap<Any, Unit>?> { null }

/**
 * 宽屏（>= 600dp）悬浮 GlassNavigationRail 状态，供主屏位移动画与 TopAppBar 避让读取。
 */
val LocalWideNavRailState = staticCompositionLocalOf<GlassNavigationRailState?> { null }

/**
 * 仅在支持 AGSL RuntimeShader 的设备上创建并记住与当前页面底色匹配的 [LayerBackdrop]。
 */
@Composable
fun rememberSurfaceLayerBackdrop(
    backgroundColor: Color = MiuixTheme.colorScheme.surface,
): LayerBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    return if (backgroundColor.alpha == 1f) {
        rememberLayerBackdrop(backgroundColor = backgroundColor)
    } else {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(backgroundColor) })
    }
}

/** Paint the native top-action material independently of the IconButton's indication. */
@Composable
internal fun Modifier.topActionGlass(backdrop: Backdrop?, fill: Color): Modifier {
    val size = GlassTopAppBarDefaults.ButtonSize
    val shape = remember(size) { GlassShape(size / 2) }
    return size(size).glassPanel(
        backdrop = backdrop,
        shape = shape,
        material = if (backdrop != null) GlassTopAppBarDefaults.buttonMaterial() else null,
        stroke = GlassTopAppBarDefaults.buttonStroke(),
        shading = false,
        fallback = Modifier.clip(shape).background(fill),
    )
}

/**
 * 在支持 Backdrop 时挂载离屏采集；不支持时无副作用直通。
 */
fun Modifier.optionalLayerBackdrop(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) layerBackdrop(backdrop) else this

/**
 * 在根壳层上按需挂载 [LayerBackdrop] 采集：仅当存在活跃浮层消费方时才开启离屏绘制。
 */
@Composable
fun Modifier.captureOverlayBackdrop(backdrop: LayerBackdrop?): Modifier {
    if (backdrop == null) return this
    val consumers = LocalOverlayBackdropConsumers.current
    return if (consumers == null || consumers.isNotEmpty()) {
        layerBackdrop(backdrop)
    } else {
        this
    }
}

/**
 * 向根壳层登记一个需要采样 [LocalOverlayBackdrop] 的浮层消费方。
 */
@Composable
fun TrackOverlayBackdrop(active: Boolean) {
    val consumers = LocalOverlayBackdropConsumers.current ?: return
    if (active) {
        val key = remember { Any() }
        DisposableEffect(consumers, key) {
            consumers[key] = Unit
            onDispose { consumers.remove(key) }
        }
    }
}

/**
 * 为 GlassDialog / GlassBottomSheet / 玻璃菜单保持采集直到退场动画结束，避免关闭瞬间模糊闪烁。
 */
@Composable
fun rememberOverlayDismissFinished(
    show: Boolean,
    onDismissFinished: (() -> Unit)? = null,
): () -> Unit {
    var retained by remember { mutableStateOf(false) }
    val latestShow by rememberUpdatedState(show)
    val latestCallback by rememberUpdatedState(onDismissFinished)
    if (show && !retained) SideEffect { retained = true }
    TrackOverlayBackdrop(show || retained)
    return remember {
        {
            if (!latestShow) retained = false
            latestCallback?.invoke()
        }
    }
}

/**
 * 返回宽屏折叠态顶部胶囊对 TopAppBar 标题的遮挡起点；窄屏或侧栏展开时返回 [Dp.Unspecified]。
 */
@Composable
fun rememberWideRailObstructionStart(): Dp {
    val railState = LocalWideNavRailState.current ?: return Dp.Unspecified
    return if (!railState.expanded) railState.collapsedStart else Dp.Unspecified
}
