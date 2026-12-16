package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takahashirinta.ncrust.formatDuration
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustIsDark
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

@Composable
fun FullPlayerControls(
    isPlaying: Boolean,
    showLyrics: Boolean,
    showQueue: Boolean,
    progressFlow: StateFlow<Float>,
    positionFlow: StateFlow<Long>,
    durationFlow: StateFlow<Long>,
    qualityIndexFlow: StateFlow<Int>,
    qualityOptions: List<String>,
    trialFlow: StateFlow<Boolean>,
    onPlayPause: () -> Unit,
    onPlayPrevious: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onAddToLibrary: () -> Unit = {},
    isInLibrary: Boolean = false,
    isBufferingFlow: StateFlow<Boolean>,
    onSeek: (Float) -> Unit = {},
    onOpenQualityPicker: () -> Unit = {},
    lyricsUnavailable: Boolean = false,
    previousEnabled: Boolean = true,
    compact: Boolean = false,
    tiny: Boolean = false,
    landscape: Boolean = false,
    isProgressVisible: Boolean = true,
) {
    val strings = LocalStrings.current
    val colorScheme = MiuixTheme.colorScheme
    val isDark = LocalNcrustIsDark.current
    val haptic = LocalHapticFeedback.current
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.LongPress)

    val chipShape = remember { RoundedCornerShape(NcrustRadius.Pill) }
    val chipFill = colorScheme.onSurface.copy(alpha = if (isDark) 0.12f else 0.08f)
    val chipBorder = colorScheme.onSurface.copy(alpha = if (isDark) 0.18f else 0.12f)

    val hPad = if (compact) NcrustSpacing.Lg else NcrustSpacing.Xxl
    val bottomPad = if (compact) NcrustSpacing.Sm else NcrustSpacing.Xxxl
    val gapTight = if (compact) NcrustSpacing.Xs else NcrustSpacing.Sm
    val gapLoose = if (compact) NcrustSpacing.Sm else NcrustSpacing.Lg
    val ctrlRowPad = if (compact) 2.dp else NcrustSpacing.Md
    val sideBtn = if (compact) 48.dp else 56.dp
    val sideIcon = if (compact) 30.dp else 36.dp
    val playBtn = if (compact) 58.dp else 72.dp
    val playIcon = if (compact) 34.dp else 42.dp
    val sideGap = if (compact) 20.dp else 28.dp
    val toggleBtn = if (compact) 44.dp else 52.dp
    val toggleIcon = if (compact) 24.dp else 26.dp

    if (landscape) {
        val panelToggles: @Composable () -> Unit = {
            PlayerPanelToggles(
                showLyrics = showLyrics,
                showQueue = showQueue,
                isInLibrary = isInLibrary,
                lyricsUnavailable = lyricsUnavailable,
                onToggleLyrics = onToggleLyrics,
                onToggleQueue = onToggleQueue,
                onAddToLibrary = onAddToLibrary,
                toggleBtn = 40.dp,
                toggleIcon = 22.dp,
            )
        }
        val transportRow: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(enabled = previousEnabled) {
                            tick()
                            onPlayPrevious()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = strings.prevButton,
                        tint = if (previousEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled),
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.width(NcrustSpacing.Sm))
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primary)
                        .clickable {
                            tick()
                            onPlayPause()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) strings.pauseButton else strings.playButton,
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.width(NcrustSpacing.Sm))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            tick()
                            onPlayNext()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = strings.nextButton,
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
        val qualityChip: @Composable (Modifier) -> Unit = { m ->
            Box(
                modifier = m
                    .clip(chipShape)
                    .background(chipFill)
                    .border(1.dp, chipBorder, chipShape)
                    .clickable {
                        tick()
                        onOpenQualityPicker()
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                QualityLabel(
                    qualityIndexFlow = qualityIndexFlow,
                    trialFlow = trialFlow,
                    options = qualityOptions,
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Xs),
        ) {
            // 平铺所需最小内宽约 398dp；宽屏双栏压缩左栏时自动退回三行堆叠，避免图标重叠（#37）。
            val flatLayout = maxWidth >= 398.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PositionText(positionFlow = positionFlow, modifier = Modifier)
                    Spacer(Modifier.width(NcrustSpacing.Sm))
                    SlimProgressBar(
                        progressFlow = progressFlow,
                        durationFlow = durationFlow,
                        isBufferingFlow = isBufferingFlow,
                        isProgressVisible = isProgressVisible,
                        onSeek = onSeek,
                        modifier = Modifier.weight(1f),
                        horizontalPadding = 0.dp,
                    )
                    Spacer(Modifier.width(NcrustSpacing.Sm))
                    DurationText(durationFlow = durationFlow, modifier = Modifier)
                }
                Spacer(Modifier.height(6.dp))
                if (flatLayout) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.align(Alignment.CenterStart)) { panelToggles() }
                        Box(Modifier.align(Alignment.Center)) { transportRow() }
                        Box(Modifier.align(Alignment.CenterEnd)) { qualityChip(Modifier) }
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { transportRow() }
                    Spacer(Modifier.height(NcrustSpacing.Xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        panelToggles()
                        qualityChip(Modifier.widthIn(max = 88.dp))
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = bottomPad)) {
        if (tiny) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = hPad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PositionText(positionFlow, Modifier.widthIn(max = 48.dp))
                Spacer(Modifier.width(NcrustSpacing.Sm))
                SlimProgressBar(
                    progressFlow = progressFlow,
                    durationFlow = durationFlow,
                    isBufferingFlow = isBufferingFlow,
                    isProgressVisible = isProgressVisible,
                    onSeek = onSeek,
                    modifier = Modifier.weight(1f),
                    horizontalPadding = 0.dp,
                )
                Spacer(Modifier.width(NcrustSpacing.Sm))
                DurationText(durationFlow, Modifier.widthIn(max = 48.dp))
                Spacer(Modifier.width(NcrustSpacing.Sm))
                Box(
                    Modifier
                        .widthIn(max = 80.dp)
                        .clip(chipShape)
                        .background(chipFill)
                        .border(1.dp, chipBorder, chipShape)
                        .clickable {
                            tick()
                            onOpenQualityPicker()
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    QualityLabel(qualityIndexFlow, trialFlow, qualityOptions)
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad),
            ) {
                PositionText(
                    positionFlow = positionFlow,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(chipShape)
                        .background(chipFill)
                        .border(1.dp, chipBorder, chipShape)
                        .clickable {
                            tick()
                            onOpenQualityPicker()
                        }
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    QualityLabel(
                        qualityIndexFlow = qualityIndexFlow,
                        trialFlow = trialFlow,
                        options = qualityOptions,
                    )
                }
                DurationText(
                    durationFlow = durationFlow,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
            Spacer(Modifier.height(gapTight))
            SlimProgressBar(
                progressFlow = progressFlow,
                durationFlow = durationFlow,
                isBufferingFlow = isBufferingFlow,
                isProgressVisible = isProgressVisible,
                onSeek = onSeek,
                horizontalPadding = hPad,
            )
        }
        Spacer(Modifier.height(gapLoose))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ctrlRowPad),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(sideBtn)
                    .clip(CircleShape)
                    .clickable(enabled = previousEnabled) {
                        tick()
                        onPlayPrevious()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = strings.prevButton,
                    tint = if (previousEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled),
                    modifier = Modifier.size(sideIcon),
                )
            }
            Spacer(Modifier.width(sideGap))
            Box(
                modifier = Modifier
                    .size(playBtn)
                    .clip(CircleShape)
                    .background(colorScheme.primary)
                    .clickable {
                        tick()
                        onPlayPause()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) strings.pauseButton else strings.playButton,
                    tint = colorScheme.onPrimary,
                    modifier = Modifier.size(playIcon),
                )
            }
            Spacer(Modifier.width(sideGap))
            Box(
                modifier = Modifier
                    .size(sideBtn)
                    .clip(CircleShape)
                    .clickable {
                        tick()
                        onPlayNext()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = strings.nextButton,
                    tint = colorScheme.onSurface,
                    modifier = Modifier.size(sideIcon),
                )
            }
        }
        if (!tiny) {
            Spacer(Modifier.height(NcrustSpacing.Xs))
            PlayerPanelToggles(
                showLyrics = showLyrics,
                showQueue = showQueue,
                isInLibrary = isInLibrary,
                lyricsUnavailable = lyricsUnavailable,
                onToggleLyrics = onToggleLyrics,
                onToggleQueue = onToggleQueue,
                onAddToLibrary = onAddToLibrary,
                toggleBtn = toggleBtn,
                toggleIcon = toggleIcon,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Tiny 顶栏与常规底部切换行共用同一组动作及语义。 */
@Composable
fun PlayerPanelToggles(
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
) {
    val strings = LocalStrings.current
    val haptic = LocalHapticFeedback.current
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    val colorScheme = MiuixTheme.colorScheme
    val isDark = LocalNcrustIsDark.current
    val activeBg = colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.14f)
    val toggleShape = remember { RoundedCornerShape(NcrustRadius.Md) }

    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly) {
        Box(
            modifier = Modifier
                .size(toggleBtn)
                .clip(toggleShape)
                .then(if (showLyrics) Modifier.background(activeBg) else Modifier)
                .clickable(enabled = !lyricsUnavailable) {
                    tick()
                    onToggleLyrics()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lyrics,
                contentDescription = strings.lyricsButton,
                tint = when {
                    lyricsUnavailable -> colorScheme.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled)
                    showLyrics -> colorScheme.primary
                    else -> colorScheme.onSurface
                },
                modifier = Modifier.size(toggleIcon),
            )
        }
        Box(
            modifier = Modifier
                .size(toggleBtn)
                .clip(toggleShape)
                .then(if (showQueue) Modifier.background(activeBg) else Modifier)
                .clickable {
                    tick()
                    onToggleQueue()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                contentDescription = strings.queueButton,
                tint = if (showQueue) colorScheme.primary else colorScheme.onSurface,
                modifier = Modifier.size(toggleIcon),
            )
        }
        Box(
            modifier = Modifier
                .size(toggleBtn)
                .clip(toggleShape)
                .then(if (isInLibrary) Modifier.background(activeBg) else Modifier)
                .clickable {
                    tick()
                    onAddToLibrary()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isInLibrary) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = strings.addToLibraryButton,
                tint = if (isInLibrary) colorScheme.primary else colorScheme.onSurface,
                modifier = Modifier.size(toggleIcon),
            )
        }
    }
}

@Composable
private fun PositionText(positionFlow: StateFlow<Long>, modifier: Modifier) {
    val secondsFlow = remember(positionFlow) { positionFlow.map { it / 1_000L }.distinctUntilChanged() }
    val seconds by secondsFlow.collectAsStateWithLifecycle(initialValue = 0L)
    Text(
        text = formatDuration(seconds * 1_000L),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = NcrustTypographyTokens.tabular(MiuixTheme.textStyles.footnote1),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun DurationText(durationFlow: StateFlow<Long>, modifier: Modifier) {
    val duration by durationFlow.collectAsStateWithLifecycle()
    Text(
        text = formatDuration(duration),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = NcrustTypographyTokens.tabular(MiuixTheme.textStyles.footnote1),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun QualityLabel(
    qualityIndexFlow: StateFlow<Int>,
    trialFlow: StateFlow<Boolean>,
    options: List<String>,
) {
    val qualityIndex by qualityIndexFlow.collectAsState()
    val isTrial by trialFlow.collectAsState()
    val label = if (isTrial) {
        LocalStrings.current.trialBadge
    } else {
        options.getOrElse(qualityIndex) { options.getOrElse(3) { "" } }
    }
    Text(
        text = label,
        color = MiuixTheme.colorScheme.primary,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 迷你条上的试听徽标：只在试听片段时显示「试听」。
 */
@Composable
fun TrialBadge(trialFlow: StateFlow<Boolean>, modifier: Modifier = Modifier) {
    val isTrial by trialFlow.collectAsState()
    if (!isTrial) return
    val colorScheme = MiuixTheme.colorScheme
    val badgeShape = remember { RoundedCornerShape(NcrustRadius.Xs) }
    Box(
        modifier = modifier
            .clip(badgeShape)
            .background(colorScheme.primary.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = LocalStrings.current.trialBadge,
            color = colorScheme.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
