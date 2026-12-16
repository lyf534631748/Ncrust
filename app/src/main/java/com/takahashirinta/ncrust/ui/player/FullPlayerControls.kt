package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takahashirinta.ncrust.formatDuration
import com.takahashirinta.ncrust.player.SleepTimer
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.ui.tokens.NcrustTypographyTokens
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class TransportSizes(val side: Dp, val play: Dp, val sideIcon: Dp, val playIcon: Dp, val gap: Dp)

internal fun fullTransportSizes(compact: Boolean, landscape: Boolean) = when {
    landscape -> TransportSizes(48.dp, 56.dp, 28.dp, 34.dp, 8.dp)
    compact -> TransportSizes(48.dp, 58.dp, 30.dp, 36.dp, 14.dp)
    else -> TransportSizes(56.dp, 68.dp, 34.dp, 42.dp, 24.dp)
}

/** Chrome and fixed measurement slots; mode, play, next and seek are drawn by the shared layer. */
@Composable
internal fun FullPlayerControls(
    showQueue: Boolean,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    qualityIndexFlow: StateFlow<Int>,
    qualityOptions: List<String>,
    trialFlow: StateFlow<Boolean>,
    onPlayPrevious: () -> Unit,
    onToggleQueue: () -> Unit,
    onAddToLibrary: () -> Unit,
    isInLibrary: Boolean,
    onOpenQualityPicker: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSkipOrDislike: (() -> Unit)?,
    offersFmDislike: Boolean,
    previousEnabled: Boolean,
    compact: Boolean,
    tiny: Boolean,
    landscape: Boolean,
    enabled: Boolean,
    chromeFlight: Modifier,
    cardCoordinates: () -> LayoutCoordinates?,
    fullPlayMode: PlayerSharedAnchor,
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
            IconButton(modifier = chromeFlight.size(dimensions.side), enabled = enabled && previousEnabled, onClick = {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onPlayPrevious()
            }) {
                Icon(Icons.Rounded.SkipPrevious, strings.prevButton, modifier = Modifier.size(dimensions.sideIcon),
                    tint = if (previousEnabled) colors.onSurface else colors.onSurface.copy(alpha = NcrustAlpha.Disabled))
            }
            Spacer(Modifier.size(dimensions.play).then(fullPlay.capture(cardCoordinates)))
            Spacer(Modifier.size(dimensions.side).then(fullNext.capture(cardCoordinates)))
        }
    }
    val modeSlot: @Composable () -> Unit = {
        Spacer(Modifier.size(NcrustSize.MinTouchTarget).then(fullPlayMode.capture(cardCoordinates)))
    }
    val actions: @Composable (Modifier) -> Unit = { modifier ->
        PlayerBottomActions(showQueue, isInLibrary, onToggleQueue, onAddToLibrary, onOpenSleepTimer,
            onSkipOrDislike, offersFmDislike, iconSize = if (landscape || compact) 20.dp else 22.dp,
            modifier = modifier, buttonFlight = chromeFlight, enabled = enabled, modeSlot = modeSlot)
    }
    val quality: @Composable (Modifier) -> Unit = { modifier ->
        val capsuleColor = colors.onSurface.copy(alpha = .08f)
        Button(
            onClick = {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onOpenQualityPicker()
            },
            modifier = modifier.then(chromeFlight),
            enabled = enabled,
            cornerRadius = NcrustRadius.Pill,
            colors = ButtonDefaults.buttonColors(color = capsuleColor, disabledColor = capsuleColor),
            minWidth = 0.dp,
            minHeight = 0.dp,
            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            QualityLabel(qualityIndexFlow, trialFlow, qualityOptions)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val actionsWidth = NcrustSize.MinTouchTarget * 5
        // Spend side insets before wrapping controls, so each retains its full touch target.
        val inset = ((maxWidth - actionsWidth) / 2).coerceIn(0.dp, horizontal)
        val transportWidth = dimensions.side * 2 + dimensions.play + dimensions.gap * 2
        val flankWidth = (maxWidth - inset * 2 - transportWidth) / 2
        val qualityMaxWidth = 78.dp
        val transportOffset = (actionsWidth - flankWidth).coerceAtLeast(0.dp)
        val flat = landscape && flankWidth - transportOffset >= qualityMaxWidth
        Column(Modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = bottom)) {
            if (landscape || tiny) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Sm)) {
                    PositionText(positionFlow, chromeFlight.widthIn(max = 48.dp))
                    Spacer(Modifier.weight(1f).height(40.dp).then(fullSeek.capture(cardCoordinates)))
                    DurationText(durationFlow, chromeFlight.widthIn(max = 48.dp))
                    if (tiny || !flat) quality(Modifier.widthIn(max = 80.dp))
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
                    actions(Modifier.align(Alignment.CenterStart))
                    Box(Modifier.align(Alignment.Center).offset(x = transportOffset)) { transport() }
                    quality(Modifier.align(Alignment.CenterEnd).widthIn(max = qualityMaxWidth))
                }
            } else {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { transport() }
                if (!landscape && !tiny) Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
                actions(Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerBottomActions(
    showQueue: Boolean,
    isInLibrary: Boolean,
    onToggleQueue: () -> Unit,
    onAddToLibrary: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSkipOrDislike: (() -> Unit)?,
    offersFmDislike: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    buttonFlight: Modifier,
    enabled: Boolean,
    modeSlot: @Composable () -> Unit,
) {
    val strings = LocalStrings.current
    val feedback = LocalHapticFeedback.current
    val colors = MiuixTheme.colorScheme
    val favoriteRed = LocalNcrustSemanticColors.current.favoriteActive
    val sleepMinutes by SleepTimer.selectedMinutes.collectAsStateWithLifecycle()
    val touchTarget = buttonFlight.size(NcrustSize.MinTouchTarget)
    val icon = Modifier.size(iconSize)
    fun withHaptic(action: () -> Unit): () -> Unit = {
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        action()
    }
    FlowRow(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = withHaptic(onOpenSleepTimer), enabled = enabled,
            modifier = touchTarget.semantics {
                stateDescription = if (sleepMinutes > 0) strings.sleepTimerSet(sleepMinutes) else strings.sleepTimerOff
            }) {
            Icon(if (sleepMinutes > 0) Icons.Rounded.Timer else Icons.Rounded.TimerOff, strings.sleepTimer,
                modifier = icon, tint = if (sleepMinutes > 0) colors.primary else colors.onSurfaceVariantSummary)
        }
        IconButton(onClick = withHaptic { onSkipOrDislike?.invoke() },
            enabled = enabled && onSkipOrDislike != null, modifier = touchTarget) {
            Icon(if (offersFmDislike) Icons.Rounded.ThumbDownOffAlt else Icons.Rounded.SkipNext,
                if (offersFmDislike) strings.playerActions.dislike else strings.playerActions.skipOnce,
                modifier = icon, tint = colors.onSurfaceVariantSummary.copy(
                    alpha = if (onSkipOrDislike != null) 1f else NcrustAlpha.Disabled))
        }
        modeSlot()
        IconButton(onClick = withHaptic(onToggleQueue), enabled = enabled,
            modifier = touchTarget.semantics { selected = showQueue }) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, strings.queueButton, modifier = icon,
                tint = if (showQueue) colors.primary else colors.onSurfaceVariantSummary)
        }
        IconButton(onClick = withHaptic(onAddToLibrary), enabled = enabled,
            modifier = touchTarget.semantics { selected = isInLibrary }) {
            Icon(if (isInLibrary) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                strings.addToLibraryButton, modifier = icon, tint = if (isInLibrary) favoriteRed else colors.onSurface)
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
