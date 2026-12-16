package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.ui.BottomOverlayInsetDp
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 沉浸式详情页骨架。
 *
 * 内容列表延伸到状态栏下方，通过独立 `contentBackdrop` 驱动顶部按钮的实时毛玻璃采样，
 * 并辅以轻薄顶部渐隐 scrim 保证高对比封面下的可读性。
 */
@Composable
internal fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    isLoading: Boolean = false,
    hasCachedContent: Boolean = false,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    topBar: (@Composable BoxScope.() -> Unit)? = null,
    listState: LazyListState? = null,
    header: @Composable () -> Unit,
    content: LazyListScope.(ArtworkViewport) -> Unit,
) {
    val strings = LocalStrings.current
    val motion = LocalMotion.current
    val colors = MiuixTheme.colorScheme
    val contentBackdrop = rememberSurfaceLayerBackdrop(colors.surface)

    Box(
        // 必须不透明：导航转场时遮住下层主 tab 页面，避免 popExit 透视残影。
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        val stateKey = when {
            error != null -> DetailScaffoldState.Error
            isLoading && !hasCachedContent -> DetailScaffoldState.Loading
            else -> DetailScaffoldState.Content
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (contentBackdrop != null) Modifier.layerBackdrop(contentBackdrop) else Modifier),
        ) {
            Crossfade(
                targetState = stateKey,
                animationSpec = motion.tween(MotionTransition.ContentFade),
                modifier = Modifier.fillMaxSize(),
                label = "DetailScaffoldCrossfade",
            ) { state ->
                when (state) {
                    DetailScaffoldState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            InfiniteProgressIndicator()
                        }
                    }
                    DetailScaffoldState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = NcrustSpacing.Xxl),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = error ?: "",
                                    color = colors.error,
                                    style = MiuixTheme.textStyles.body1,
                                )
                                if (onRetry != null) {
                                    Spacer(Modifier.height(NcrustSpacing.Lg))
                                    TextButton(
                                        text = strings.retry,
                                        onClick = onRetry,
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                    )
                                }
                            }
                        }
                    }
                    DetailScaffoldState.Content -> {
                        val density = LocalDensity.current
                        val slideOffsetPx = with(density) { NcrustSpacing.Md.roundToPx() }
                        val cascadeState = remember {
                            MutableTransitionState(false).apply { targetState = true }
                        }
                        AnimatedVisibility(
                            visibleState = cascadeState,
                            enter = fadeIn(
                                animationSpec = motion.tween(MotionTransition.DetailEnter),
                            ) + slideInVertically(
                                animationSpec = motion.tween(MotionTransition.DetailEnter),
                                initialOffsetY = { slideOffsetPx },
                            ),
                        ) {
                            val actualListState = listState ?: rememberLazyListState()
                            val artworkViewport = rememberArtworkViewport(actualListState)
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                state = actualListState,
                                contentPadding = PaddingValues(bottom = BottomOverlayInsetDp),
                            ) {
                                item(key = DetailHeaderKey) { header() }
                                content(artworkViewport)
                            }
                        }
                    }
                }
            }
        }

        TopScrimIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = strings.back,
            onClick = onBack,
            backdrop = contentBackdrop,
        )

        if (topBar != null) topBar()
    }
}

/**
 * 顶部渐隐 scrim + 圆形 Miuix Glass 浮窗图标按钮。
 * 供详情页、关于页与 WebView 登录页共用；传入 [backdrop] 时启用实时毛玻璃折射，否则回退半透明表层。
 */
@Composable
fun TopScrimIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    alignment: Alignment = Alignment.TopStart,
    backdrop: Backdrop? = null,
) {
    val railStart = if (alignment == Alignment.TopStart) rememberWideRailObstructionStart() else 0.dp
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.24f),
                            Color.Transparent,
                        ),
                    ),
                )
                .statusBarsPadding()
                .height(68.dp),
        )
        Box(
            modifier = Modifier
                .align(alignment)
                .statusBarsPadding()
                .padding(
                    start = NcrustSpacing.Md + railStart,
                    end = NcrustSpacing.Md,
                    top = NcrustSpacing.Sm,
                ),
        ) {
            IconButton(
                onClick = onClick,
                modifier = Modifier.topActionGlass(backdrop, GlassTopAppBarDefaults.buttonFill()),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(NcrustSize.IconSm),
                )
            }
        }
    }
}

/** 页头在列表中的固定 key；拖拽排序据此把它排除在可交换目标之外。 */
const val DetailHeaderKey = "detail-header"

private enum class DetailScaffoldState { Loading, Error, Content }

/**
 * 详情页头部：窄屏通铺方封面（与顶部毛玻璃返回胶囊自然衔接），宽屏（>=600dp）改为左图右文两栏。
 */
@Composable
fun DetailHeader(
    coverUrl: String?,
    title: String,
    subtitle: String? = null,
    infoLines: List<String> = emptyList(),
    onPlayAll: (() -> Unit)? = null,
    onSubtitleClick: (() -> Unit)? = null,
    headerActions: @Composable ColumnScope.() -> Unit = {},
) {
    val strings = LocalStrings.current
    val isWide = LocalConfiguration.current.screenWidthDp >= 600

    if (isWide) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(
                    start = NcrustSpacing.PageHorizontal,
                    end = NcrustSpacing.PageHorizontal,
                    top = 64.dp,
                    bottom = NcrustSpacing.Xl,
                ),
            verticalAlignment = Alignment.Bottom,
        ) {
            NcrustArtwork(
                model = CoverUrls.large(coverUrl),
                contentDescription = strings.coverDesc,
                cornerRadius = NcrustRadius.Card,
                modifier = Modifier.size(220.dp),
            )
            Spacer(Modifier.width(NcrustSpacing.Xxl))
            Column(modifier = Modifier.weight(1f)) {
                DetailHeaderInfoRow(
                    title = title,
                    subtitle = subtitle,
                    infoLines = infoLines,
                    onPlayAll = onPlayAll,
                    onSubtitleClick = onSubtitleClick,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    content = headerActions,
                )
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        NcrustArtwork(
            model = CoverUrls.large(coverUrl),
            contentDescription = strings.coverDesc,
            cornerRadius = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Spacer(Modifier.height(NcrustSpacing.Xl))
        DetailHeaderInfoRow(
            title = title,
            subtitle = subtitle,
            infoLines = infoLines,
            onPlayAll = onPlayAll,
            onSubtitleClick = onSubtitleClick,
            modifier = Modifier.padding(horizontal = NcrustSpacing.PageHorizontal),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NcrustSpacing.PageHorizontal),
            content = headerActions,
        )
        Spacer(Modifier.height(NcrustSpacing.Lg))
    }
}

/** 标题 / 副标题 / info 行 + 右侧大圆播放按钮。宽窄屏共用。 */
@Composable
private fun DetailHeaderInfoRow(
    title: String,
    subtitle: String?,
    infoLines: List<String>,
    onPlayAll: (() -> Unit)?,
    onSubtitleClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.title2.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(NcrustSpacing.Xs + NcrustSpacing.Xxs))
                Text(
                    text = subtitle,
                    color = colors.primary,
                    style = MiuixTheme.textStyles.body2,
                    modifier = if (onSubtitleClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onSubtitleClick,
                        )
                    } else {
                        Modifier
                    },
                )
            }
            infoLines.forEach { line ->
                Spacer(Modifier.height(NcrustSpacing.Xxs))
                Text(
                    text = line,
                    color = colors.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
        }
        if (onPlayAll != null) {
            Spacer(Modifier.width(NcrustSpacing.Md))
            PlayAllButton(size = NcrustSize.MinTouchTarget, onClick = onPlayAll)
        }
    }
}
