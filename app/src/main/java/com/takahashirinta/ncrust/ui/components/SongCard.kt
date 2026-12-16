package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.network.CoverUrls
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.player.SongArtworkSource
import com.takahashirinta.ncrust.ui.player.rememberSongArtworkSource
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTokens
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class SongCardStyle {
    LIST,
    COMPACT,
    GRID,
}

/** Screen-local index of composed cards; captures only when dispatching confirmed playback. */
internal class SongCardArtworkSources {
    private val byId = mutableMapOf<Long, SongArtworkSource>()

    fun register(source: SongArtworkSource) {
        byId[source.songId] = source
    }

    fun unregister(source: SongArtworkSource) {
        if (byId[source.songId] === source) byId.remove(source.songId)
    }

    fun playFrom(first: SongItem?, play: () -> Unit) {
        val url = CoverUrls.small(first?.album?.picUrl)?.takeIf { it.isNotBlank() }
        val source = if (first == null || url == null) null else byId[first.id]?.takeIf { it.url == url }
        // onClick captures the actual card now and runs play synchronously, even if capture fails.
        if (source != null) source.onClick(play) else play()
    }
}

internal val LocalSongCardArtworkSources = staticCompositionLocalOf<SongCardArtworkSources?> { null }

/**
 * 统一歌曲条目与宫格卡片。
 *
 * - LIST / COMPACT：使用 Miuix 间距与圆角封面，当前播放项以主题浅底 + 左侧 3dp 强调条标识；
 * - GRID：保留基于 Animatable + graphicsLayer 的 0.97f 按压缩放，零重组。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongCard(
    song: SongItem,
    style: SongCardStyle = SongCardStyle.LIST,
    modifier: Modifier = Modifier,
    coverSize: Dp = Dp.Unspecified,
    onClick: () -> Unit = {},
    onShowMenu: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    isCurrentPlaying: Boolean = false,
    showCover: Boolean = true,
    // 叠加在封面上的绘制（如编辑态选中标记）；仅作用于封面，不改变行布局。
    coverModifier: Modifier = Modifier,
    horizontalPadding: Dp = NcrustSpacing.Lg,
    enabled: Boolean = true,
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val semantic = NcrustTokens.semantic
    val artistStr = song.artists?.joinToString("/") { it.name } ?: strings.unknownArtist
    val albumName = song.album?.name.orEmpty()
    val durationStr = song.duration?.let { formatDuration(it) }.orEmpty()
    val radius = if (style == SongCardStyle.GRID) NcrustRadius.Md else NcrustRadius.Sm
    val source = rememberSongArtworkSource(song, radius)
    val batchSources = LocalSongCardArtworkSources.current
    if (batchSources != null && enabled && (showCover || style == SongCardStyle.GRID)) {
        DisposableEffect(batchSources, source) {
            batchSources.register(source)
            onDispose { batchSources.unregister(source) }
        }
    }
    val click = { source.onClick(onClick) }

    when (style) {
        SongCardStyle.LIST, SongCardStyle.COMPACT -> {
            val defaultCoverSize = if (style == SongCardStyle.COMPACT) NcrustSize.ArtworkMini else NcrustSize.ArtworkRow
            val actualCoverSize = if (coverSize != Dp.Unspecified) coverSize else defaultCoverSize

            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = NcrustSize.MinTouchTarget)
                    .then(
                        if (isCurrentPlaying) {
                            Modifier.background(semantic.playingContainer)
                        } else {
                            Modifier
                        },
                    )
                    .then(if (enabled) Modifier.combinedClickable(onClick = click, onLongClick = onShowMenu) else Modifier),
            ) {
                if (isCurrentPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(3.dp)
                            .height((actualCoverSize - NcrustSpacing.Sm).coerceAtLeast(0.dp))
                            .clip(RoundedCornerShape(topEnd = NcrustRadius.Xs, bottomEnd = NcrustRadius.Xs))
                            .background(colors.primary),
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = NcrustSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showCover) {
                        NcrustArtwork(
                            model = CoverUrls.small(song.album?.picUrl),
                            contentDescription = strings.coverDesc,
                            modifier = Modifier
                                .size(actualCoverSize)
                                .then(coverModifier)
                                .then(source.modifier),
                            cornerRadius = radius,
                            onPreviewChanged = source.onPreviewChanged,
                        )
                        Spacer(Modifier.width(NcrustSpacing.Md))
                    }

                    Column(Modifier.weight(1f).then(source.labelModifier)) {
                        Text(
                            text = song.name,
                            color = if (isCurrentPlaying) colors.primary else colors.onSurface,
                            style = textStyles.body1.copy(
                                fontWeight = if (isCurrentPlaying) FontWeight.Medium else FontWeight.Normal,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(NcrustSpacing.Xxs))
                        Text(
                            text = buildString {
                                append(artistStr)
                                if (albumName.isNotEmpty()) append(" · $albumName")
                                if (durationStr.isNotEmpty()) append("  $durationStr")
                            },
                            color = colors.onSurfaceVariantSummary,
                            style = textStyles.footnote1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (actions != null) {
                        Spacer(Modifier.width(NcrustSpacing.Xs))
                        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
                    }
                }
            }
        }

        SongCardStyle.GRID -> {
            val scaleAnim = remember { Animatable(1f) }
            val scaleScope = rememberCoroutineScope()
            val currentClick by rememberUpdatedState(click)
            val currentMenu by rememberUpdatedState(onShowMenu)
            val motion by rememberUpdatedState(LocalMotion.current)
            Column(
                modifier = modifier
                    .then(if (enabled) Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                scaleScope.launch { scaleAnim.animateTo(0.97f, motion.tween(MotionTransition.ItemExit)) }
                                tryAwaitRelease()
                                scaleScope.launch { scaleAnim.animateTo(1f, motion.tween(MotionTransition.ItemEnter)) }
                            },
                            onTap = { currentClick() },
                            onLongPress = { currentMenu?.invoke() },
                        )
                    } else Modifier)
                    .graphicsLayer {
                        val s = scaleAnim.value
                        scaleX = s
                        scaleY = s
                    },
            ) {
                NcrustArtwork(
                    model = CoverUrls.small(song.album?.picUrl),
                    contentDescription = strings.coverDesc,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .then(source.modifier),
                    cornerRadius = radius,
                    onPreviewChanged = source.onPreviewChanged,
                )
                Spacer(Modifier.height(NcrustSpacing.Sm))
                Column(source.labelModifier) {
                    Text(
                        text = song.name,
                        color = colors.onSurface,
                        style = textStyles.body2.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(NcrustSpacing.Xxs))
                    Text(
                        text = if (albumName.isNotEmpty()) "$artistStr · $albumName" else artistStr,
                        color = colors.onSurfaceVariantSummary,
                        style = textStyles.footnote1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 详情页 / 分组页通用圆形主播放按钮，前景色跟随主题主色对比度自动适配。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayAllButton(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.primary)
            .combinedClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = LocalStrings.current.playAllButton,
            tint = colors.onPrimary,
            modifier = Modifier.size(size * 0.54f),
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
