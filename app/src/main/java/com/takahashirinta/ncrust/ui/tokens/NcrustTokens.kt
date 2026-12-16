package com.takahashirinta.ncrust.ui.tokens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takahashirinta.ncrust.ui.HeightClass

/**
 * Ncrust Android 统一 Design Token 体系。
 *
 * 规范优先级：
 * 1. 优先直接使用 Miuix 原生颜色、排版与组件默认参数（MiuixTheme.colorScheme / textStyles / *Defaults）；
 * 2. Miuix 未覆盖的业务语义、间距网格、触控热区、等宽数字、歌词三档与层级契约统一收口于此，
 *    补齐标准遵循 Google Android (Material 3)。
 */
object NcrustAlpha {
    const val Disabled: Float = 0.38f
    const val Muted: Float = 0.45f
    const val Secondary: Float = 0.64f
    const val High: Float = 0.87f
    const val Divider: Float = 0.12f
    const val TintedSurface: Float = 0.14f
    const val Scrim: Float = 0.50f
}

/** 严格 4dp 步进间距网格 + 页面语义间距。 */
object NcrustSpacing {
    val Xxs: Dp = 2.dp
    val Xs: Dp = 4.dp
    val Sm: Dp = 8.dp
    val Md: Dp = 12.dp
    val Lg: Dp = 16.dp
    val Xl: Dp = 20.dp
    val Xxl: Dp = 24.dp
    val Xxxl: Dp = 32.dp

    /** 窄屏页面水平外边距（对齐 Miuix 分组卡片边距）。 */
    val PageHorizontal: Dp = 12.dp

    /** 宽屏（>=600dp）页面水平外边距。 */
    val PageHorizontalWide: Dp = 24.dp

    /** 分组卡片标准内边距。 */
    val CardPadding: Dp = 16.dp

    /** 模块/分组之间的垂直间距。 */
    val SectionGap: Dp = 20.dp

    /** 同组元素之间的标准间隔。 */
    val ItemGap: Dp = 12.dp

    /** 宫格卡片间距。 */
    val GridGap: Dp = 10.dp

    /** 悬浮玻璃迷你播放器封面内边距，与外框 20.dp、内框 10.dp 形成同心圆角。 */
    val MiniPlayerArtworkPadding: Dp = 10.dp
}

/** 圆角层级，以 Miuix CardDefaults (16.dp)、GlassCardDefaults (20.dp) 与 GlassPopupDefaults (24.dp) 为锚点。 */
object NcrustRadius {
    val None: Dp = 0.dp
    val Xs: Dp = 6.dp
    val Sm: Dp = 8.dp
    val MiniArtwork: Dp = 10.dp
    val Md: Dp = 12.dp
    val Card: Dp = 16.dp
    val GlassCard: Dp = 20.dp
    val Sheet: Dp = 20.dp
    val GlassPopup: Dp = 24.dp
    val Pill: Dp = 999.dp
}

/** 图标、封面、触控热区与壳层几何尺寸。 */
object NcrustSize {
    /** M3 无障碍最小触控热区。 */
    val MinTouchTarget: Dp = 48.dp

    val IconXs: Dp = 16.dp
    val IconSm: Dp = 20.dp
    val IconMd: Dp = 24.dp
    val IconLg: Dp = 28.dp
    val IconHero: Dp = 44.dp

    val ArtworkMini: Dp = 40.dp
    val ArtworkRow: Dp = 48.dp
    val ArtworkPlaylistRow: Dp = 56.dp
    val ArtworkDetailHeader: Dp = 148.dp

    /** 悬浮玻璃迷你播放器尺寸。 */
    val MiniPlayerHeight: Dp = 60.dp
    val MiniPlayerBottomGap: Dp = 8.dp
    val MiniPlayerHorizontalMargin: Dp = 12.dp
    val MiniPlayerWideMaxWidth: Dp = 560.dp

    /** Miuix GlassNavigationBar 与 GlassNavigationRail 几何尺寸。 */
    val NavBarHeight: Dp = 54.dp
    val NavBarMinBottomMargin: Dp = 24.dp
    val NavBarHorizontalMargin: Dp = 16.dp
    val WideMinBottomMargin: Dp = 16.dp
    val NavRailExpandedWidth: Dp = 250.dp
    val NavRailMargin: Dp = 12.dp
    val NavRailCollapsedHeight: Dp = 44.dp

    /** 宽屏断点（dp）。 */
    const val WideBreakpointDp: Int = 600
}

/** 全局 Z-Index 层级契约。 */
object NcrustZIndex {
    const val Content: Float = 0f
    const val Navigation: Float = 10f
    const val PlayerOverlay: Float = 20f
    const val Notice: Float = 30f
    const val GlobalOverlay: Float = 40f
}

/** 统一动效时长与缓动（播放器展开/收起仍走 Animatable + graphicsLayer 零重组）。 */
object NcrustMotion {
    const val FastMs: Int = 150
    const val NormalMs: Int = 250
    const val EmphasizedMs: Int = 350
    const val ExpandMs: Int = 400
    const val CollapseMs: Int = 260

    val ExpandEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val CollapseEasing: Easing = FastOutSlowInEasing
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> coverFade(): FiniteAnimationSpec<T> = tween(durationMillis = NormalMs, easing = StandardEasing)
    fun <T> fastTween(): FiniteAnimationSpec<T> = tween(durationMillis = FastMs, easing = StandardEasing)
    fun <T> emphasizedTween(): FiniteAnimationSpec<T> = tween(durationMillis = EmphasizedMs, easing = StandardEasing)
}

/** 仅补充 Miuix ColorScheme 未涵盖的音乐业务语义色。 */
@Immutable
data class NcrustSemanticColors(
    val favoriteActive: Color,
    val vipBadge: Color,
    val success: Color,
    val warning: Color,
    val playingContainer: Color,
    val scrim: Color,
    val pureBlack: Color,
    val pureWhite: Color,
)

val LightNcrustSemanticColors = NcrustSemanticColors(
    favoriteActive = Color(0xFFE53935),
    vipBadge = Color(0xFFD97706),
    success = Color(0xFF16A34A),
    warning = Color(0xFFD97706),
    playingContainer = Color(0x14000000),
    scrim = Color(0x80000000),
    pureBlack = Color(0xFF000000),
    pureWhite = Color(0xFFFFFFFF),
)

val DarkNcrustSemanticColors = NcrustSemanticColors(
    favoriteActive = Color(0xFFFF5252),
    vipBadge = Color(0xFFF59E0B),
    success = Color(0xFF22C55E),
    warning = Color(0xFFF59E0B),
    playingContainer = Color(0x1FFFFFFF),
    scrim = Color(0x99000000),
    pureBlack = Color(0xFF000000),
    pureWhite = Color(0xFFFFFFFF),
)

val LocalNcrustSemanticColors = compositionLocalOf { DarkNcrustSemanticColors }

val LocalNcrustIsDark = compositionLocalOf { true }

/** 排版补齐工具：M3 等宽数字（tnum）与歌词三档字号规格。 */
@Immutable
data class LyricTypeSpec(
    val primarySize: TextUnit,
    val primaryLineHeight: TextUnit,
    val translationSize: TextUnit,
    val translationLineHeight: TextUnit,
)

object NcrustTypographyTokens {
    /** 播放时间、倒计时、曲目序号统一应用等宽数字，避免数值刷新抖动。 */
    fun tabular(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")

    fun lyricSpec(heightClass: HeightClass): LyricTypeSpec = when (heightClass) {
        HeightClass.Regular -> LyricTypeSpec(
            primarySize = 32.sp,
            primaryLineHeight = 42.sp,
            translationSize = 20.sp,
            translationLineHeight = 26.sp,
        )
        HeightClass.Compact -> LyricTypeSpec(
            primarySize = 24.sp,
            primaryLineHeight = 32.sp,
            translationSize = 16.sp,
            translationLineHeight = 21.sp,
        )
        HeightClass.Tiny -> LyricTypeSpec(
            primarySize = 20.sp,
            primaryLineHeight = 27.sp,
            translationSize = 14.sp,
            translationLineHeight = 18.sp,
        )
    }
}

/** 线性区间映射工具，用于播放器手势进度在 graphicsLayer 内的插值计算。 */
fun mapRange(value: Float, inMin: Float, inMax: Float, outMin: Float, outMax: Float): Float {
    if (inMax == inMin) return outMin
    val t = (value - inMin) / (inMax - inMin)
    return outMin + (outMax - outMin) * t
}

fun mapRangeClamped(value: Float, inMin: Float, inMax: Float, outMin: Float, outMax: Float): Float {
    if (inMax == inMin) return outMin
    val t = ((value - inMin) / (inMax - inMin)).coerceIn(0f, 1f)
    return outMin + (outMax - outMin) * t
}

object NcrustTokens {
    val semantic: NcrustSemanticColors
        @Composable get() = LocalNcrustSemanticColors.current

    val isDark: Boolean
        @Composable get() = LocalNcrustIsDark.current
}
