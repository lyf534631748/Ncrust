package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takahashirinta.ncrust.formatDuration
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class TransportSizes(val side: Dp, val play: Dp, val sideIcon: Dp, val playIcon: Dp, val gap: Dp)

internal fun fullTransportSizes(compact: Boolean, landscape: Boolean) = when {
    landscape -> TransportSizes(48.dp, 56.dp, 28.dp, 34.dp, 8.dp)
    compact -> TransportSizes(48.dp, 58.dp, 30.dp, 36.dp, 14.dp)
    else -> TransportSizes(56.dp, 68.dp, 34.dp, 42.dp, 24.dp)
}

/** Chrome and fixed measurement slots only. Play, next and seek are drawn by the shared layer. */
@Composable
internal fun FullPlayerControls(
    showLyrics: Boolean,
    showQueue: Boolean,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    qualityIndexFlow: StateFlow<Int>,
    qualityOptions: List<String>,
    trialFlow: StateFlow<Boolean>,
    onPlayPrevious: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onAddToLibrary: () -> Unit,
    isInLibrary: Boolean,
    onOpenQualityPicker: () -> Unit,
    lyricsUnavailable: Boolean,
    previousEnabled: Boolean,
    compact: Boolean,
    tiny: Boolean,
    landscape: Boolean,
    enabled: Boolean,
    chromeFlight: Modifier,
    cardCoordinates: () -> LayoutCoordinates?,
    fullPlay: PlayerSharedAnchor,
    fullNext: PlayerSharedAnchor,
    fullSeek: PlayerSharedAnchor,
) {
    val feedback = LocalHapticFeedback.current
    val colors = MiuixTheme.colorScheme
    val strings = LocalStrings.current
    val dimensions = fullTransportSizes(compact, landscape)
    val horizontal = if (landscape) NcrustSpacing.Xl else if (compact) NcrustSpacing.Lg else NcrustSpacing.Xxl
    val bottom = if (landscape || compact) NcrustSpacing.Sm else NcrustSpacing.Xl
    val transport: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(dimensions.gap), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = chromeFlight.size(dimensions.side).clip(CircleShape).then(
                    if (enabled) Modifier.clickable(enabled = previousEnabled, role = Role.Button) {
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPlayPrevious()
                    } else Modifier,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SkipPrevious, strings.prevButton, modifier = Modifier.size(dimensions.sideIcon),
                    tint = if (previousEnabled) colors.onSurface else colors.onSurface.copy(alpha = NcrustAlpha.Disabled))
            }
            Spacer(Modifier.size(dimensions.play).then(fullPlay.capture(cardCoordinates)))
            Spacer(Modifier.size(dimensions.side).then(fullNext.capture(cardCoordinates)))
        }
    }
    val panels: @Composable (Modifier) -> Unit = { modifier ->
        PlayerPanelToggles(showLyrics, showQueue, isInLibrary, lyricsUnavailable, onToggleLyrics, onToggleQueue,
            onAddToLibrary, toggleBtn = 44.dp, toggleIcon = if (landscape || compact) 20.dp else 22.dp,
            modifier = modifier.then(chromeFlight), enabled = enabled)
    }
    val quality: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier.then(chromeFlight).clip(RoundedCornerShape(NcrustRadius.Pill)).background(colors.onSurface.copy(alpha = .08f))
                .then(if (enabled) Modifier.clickable(role = Role.Button) {
                    feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenQualityPicker()
                } else Modifier).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            QualityLabel(qualityIndexFlow, trialFlow, qualityOptions)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = horizontal, end = horizontal, bottom = bottom)) {
        // Keep 132dp clear on both sides of the centered 168dp transport row.
        val flat = landscape && maxWidth >= 440.dp
        Column(Modifier.fillMaxWidth()) {
            if (landscape || tiny) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm)) {
                    PositionText(positionFlow, chromeFlight.widthIn(max = 48.dp))
                    Spacer(Modifier.weight(1f).height(40.dp).then(fullSeek.capture(cardCoordinates)))
                    DurationText(durationFlow, chromeFlight.widthIn(max = 48.dp))
                    if (tiny) quality(Modifier.widthIn(max = 80.dp))
                }
            } else {
                Spacer(Modifier.fillMaxWidth().height(40.dp).then(fullSeek.capture(cardCoordinates)))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PositionText(positionFlow, Modifier.align(Alignment.CenterStart).then(chromeFlight))
                    quality(Modifier.align(Alignment.Center))
                    DurationText(durationFlow, Modifier.align(Alignment.CenterEnd).then(chromeFlight))
                }
                Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
            }
            if (flat) {
                Box(Modifier.fillMaxWidth()) {
                    panels(Modifier.align(Alignment.CenterStart))
                    Box(Modifier.align(Alignment.Center)) { transport() }
                    quality(Modifier.align(Alignment.CenterEnd).widthIn(max = 78.dp))
                }
            } else {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { transport() }
                if (landscape) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        panels(Modifier)
                        quality(Modifier.widthIn(max = 88.dp))
                    }
                } else if (!tiny) {
                    Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
                    panels(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Tiny 顶栏与常规底部切换行共用同一组动作及语义。 */
@Composable
internal fun PlayerPanelToggles(
    showLyrics: Boolean,
    showQueue: Boolean,
    isInLibrary: Boolean,
    lyricsUnavailable: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onAddToLibrary: () -> Unit,
    toggleBtn: Dp,
    toggleIcon: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val strings = LocalStrings.current
    val feedback = LocalHapticFeedback.current
    val colors = MiuixTheme.colorScheme
    val favoriteRed = LocalNcrustSemanticColors.current.favoriteActive
    val toggleShape = remember { RoundedCornerShape(NcrustRadius.Md) }
    fun toggleModifier(selected: Boolean, available: Boolean, click: () -> Unit) =
        Modifier.size(toggleBtn).clip(toggleShape)
            .then(if (selected) Modifier.background(colors.onSurface.copy(alpha = .10f)) else Modifier)
            .then(if (enabled) Modifier.clickable(enabled = available, role = Role.Button) {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                click()
            } else Modifier)
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        Box(toggleModifier(showLyrics, !lyricsUnavailable, onToggleLyrics), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Lyrics, strings.lyricsButton, modifier = Modifier.size(toggleIcon), tint = when {
                lyricsUnavailable -> colors.onSurface.copy(alpha = NcrustAlpha.Disabled)
                showLyrics -> colors.onSurface
                else -> colors.onSurfaceVariantSummary
            })
        }
        Box(toggleModifier(showQueue, true, onToggleQueue), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, strings.queueButton, modifier = Modifier.size(toggleIcon),
                tint = if (showQueue) colors.onSurface else colors.onSurfaceVariantSummary)
        }
        Box(toggleModifier(false, true, onAddToLibrary), contentAlignment = Alignment.Center) {
            Icon(if (isInLibrary) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                strings.addToLibraryButton, modifier = Modifier.size(toggleIcon),
                tint = if (isInLibrary) favoriteRed else colors.onSurface)
        }
    }
}

@Composable
private fun PositionText(positionFlow: StateFlow<Long>, modifier: Modifier) {
    val secondsFlow = remember(positionFlow) { positionFlow.map { it / 1_000L }.distinctUntilChanged() }
    val seconds by secondsFlow.collectAsStateWithLifecycle(initialValue = 0L)
    PlaybackTime(formatDuration(seconds * 1_000L), modifier)
}

@Composable
private fun DurationText(durationFlow: StateFlow<Long>, modifier: Modifier) {
    val duration by durationFlow.collectAsStateWithLifecycle()
    PlaybackTime(formatDuration(duration), modifier)
}

@Composable
private fun PlaybackTime(value: String, modifier: Modifier) {
    Text(value, modifier = modifier, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = NcrustTypographyTokens.tabular(MiuixTheme.textStyles.footnote1),
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun QualityLabel(qualityIndexFlow: StateFlow<Int>, trialFlow: StateFlow<Boolean>, options: List<String>) {
    val quality by qualityIndexFlow.collectAsState()
    val trial by trialFlow.collectAsState()
    val label = if (trial) LocalStrings.current.trialBadge else options.getOrElse(quality) { options.getOrElse(3) { "" } }
    Text(label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

/** 迷你条上的试听徽标：只在试听片段时显示「试听」。 */
@Composable
internal fun TrialBadge(trialFlow: StateFlow<Boolean>, modifier: Modifier = Modifier) {
    val isTrial by trialFlow.collectAsState()
    if (!isTrial) return
    val colorScheme = MiuixTheme.colorScheme
    val badgeShape = remember { RoundedCornerShape(NcrustRadius.Xs) }
    Box(modifier.clip(badgeShape).background(colorScheme.primary.copy(alpha = 0.14f))
        .padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(LocalStrings.current.trialBadge, color = colorScheme.primary, fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}
