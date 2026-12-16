package com.takahashirinta.ncrust.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Layout-only endpoints; the stationary slots never draw or receive pointer input. */
@Stable
internal class PlayerSharedAnchor {
    var bounds by mutableStateOf(Rect.Zero)
        private set

    fun capture(root: () -> LayoutCoordinates?): Modifier = Modifier.onGloballyPositioned { child ->
        val card = root()?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        // In card-local coordinates the outer sheet translation cancels out, even during a drag.
        bounds = card.localBoundingBoxOf(child, clipBounds = false)
    }

    fun or(fallback: Rect): Rect = bounds.takeUnless { it.isEmpty } ?: fallback
}

internal data class MiniPlayerGeometry(
    val artworkCenter: Offset,
    val title: Rect,
    val playMode: Rect,
    val play: Rect,
    val next: Rect,
    val seek: Rect,
)

internal fun Density.miniPlayerGeometry(size: IntSize, statusBarPx: Float): MiniPlayerGeometry {
    val margin = NcrustSize.MiniPlayerHorizontalMargin.roundToPx()
    val width = (size.width - 2 * margin).coerceIn(0, NcrustSize.MiniPlayerWideMaxWidth.roundToPx())
    val left = ((size.width - width) / 2).toFloat()
    val height = NcrustSize.MiniPlayerHeight.roundToPx().toFloat()
    val card = Rect(left, statusBarPx, left + width, statusBarPx + height)
    val touch = NcrustSize.MinTouchTarget.roundToPx().toFloat()
    val nextRight = card.right - NcrustSpacing.Xs.roundToPx()
    val buttonTop = card.center.y - touch / 2f
    val artworkLeft = card.left + NcrustSpacing.Md.roundToPx()
    val artwork = NcrustSize.ArtworkMini.roundToPx().toFloat()
    val modeLeft = nextRight - touch * 3
    val titleLeft = (artworkLeft + artwork + NcrustSpacing.Sm.roundToPx()).coerceAtMost(modeLeft)
    val seekInset = NcrustRadius.GlassCard.roundToPx().toFloat()
    val seekCenterY = card.bottom - 2.dp.toPx() / 2f
    return MiniPlayerGeometry(
        artworkCenter = Offset(artworkLeft + artwork / 2f, card.center.y),
        title = Rect(titleLeft, card.top, modeLeft, card.bottom),
        playMode = Rect(modeLeft, buttonTop, nextRight - touch * 2, buttonTop + touch),
        play = Rect(nextRight - touch * 2, buttonTop, nextRight - touch, buttonTop + touch),
        next = Rect(nextRight - touch, buttonTop, nextRight, buttonTop + touch),
        seek = Rect(card.left + seekInset, seekCenterY - 20.dp.toPx(), card.right - seekInset, seekCenterY + 20.dp.toPx()),
    )
}

/** The visual player elements live above the fixed slots, not under either endpoint's alpha. */
internal fun Modifier.placePlayerElement(bounds: () -> Rect, sheetOffset: () -> Float): Modifier =
    layout { measurable, constraints ->
        val rect = bounds()
        val width = rect.width.roundToInt().coerceIn(0, constraints.maxWidth)
        val height = rect.height.roundToInt().coerceIn(0, constraints.maxHeight)
        val child = measurable.measure(Constraints.fixed(width, height))
        layout(width, height) { child.place(0, 0) }
    }.graphicsLayer {
        val rect = bounds()
        translationX = rect.left
        translationY = rect.top - sheetOffset()
    }

@Composable
internal fun SharedTransportButton(
    image: ImageVector,
    label: String,
    miniIconSize: Dp,
    fullIconSize: Dp,
    progress: () -> Float,
    bounds: () -> Rect,
    sheetOffset: () -> Float,
    onClick: () -> Unit,
    miniDrag: Modifier,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    stateLabel: String? = null,
    interactionEnabled: Boolean = true,
) {
    val foreground = MiuixTheme.colorScheme.onSurface
    val feedback = LocalHapticFeedback.current
    val canClick = { interactionEnabled && (progress() < .05f || progress() > .9f) }
    ThresholdScope(condition = canClick) { enabled ->
        Box(modifier.placePlayerElement(bounds, sheetOffset).then(miniDrag)) {
            if (primary) Box(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = progress() }
                    .background(foreground.copy(alpha = .09f), CircleShape),
            )
            IconButton(
                modifier = Modifier.matchParentSize().then(
                    if (stateLabel != null) Modifier.semantics { stateDescription = stateLabel } else Modifier,
                ),
                enabled = enabled,
                minWidth = 0.dp,
                minHeight = 0.dp,
                onClick = {
                    if (canClick()) {
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClick()
                    }
                },
            ) {
                Icon(
                    imageVector = image,
                    contentDescription = label,
                    tint = foreground,
                    modifier = Modifier.size(fullIconSize).graphicsLayer {
                        val scale = lerp(miniIconSize, fullIconSize, progress()) / fullIconSize
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
        }
    }
}

@Composable
internal fun PlayerTitleSlot(
    title: String,
    artist: String,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    gap: Dp,
    modifier: Modifier,
) {
    // Place the anchor itself so onGloballyPositioned can report its bounds. Only the
    // measuring copy of the text stays unplaced, with no drawing or accessibility nodes.
    Box(modifier) {
        Column(Modifier.layout { measurable, constraints ->
            val child = measurable.measure(constraints)
            layout(child.width, child.height) {}
        }) {
            Text(title, style = titleStyle, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Spacer(Modifier.height(gap))
            Text(artist, style = artistStyle, maxLines = 1, softWrap = false)
        }
    }
}

internal data class PlayerTitlePlacement(val left: Float, val top: Float, val width: Float, val scale: Float, val opacity: Float = 1f)

@Composable
internal fun SharedPlayerTitle(
    title: String,
    artist: String,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    gap: Dp,
    progress: () -> Float,
    onSongInfoClick: () -> Unit,
    onOpenMini: () -> Unit,
    canOpenInfo: () -> Boolean,
    canOpenMini: () -> Boolean,
    miniDrag: Modifier,
    trialFlow: StateFlow<Boolean>,
    placement: (Float) -> PlayerTitlePlacement,
    sheetOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    ThresholdScope(condition = { canOpenInfo() || canOpenMini() }) { clickable ->
        Column(
            modifier = modifier.layout { measurable, constraints ->
                val here = placement(progress())
                val width = (here.width / here.scale).roundToInt().coerceIn(0, constraints.maxWidth)
                val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, child.height) { child.place(0, 0) }
            }.graphicsLayer {
                val here = placement(progress())
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = here.scale
                scaleY = here.scale
                translationX = here.left
                translationY = here.top - sheetOffset()
                alpha = here.opacity
            }.then(miniDrag).then(if (clickable) Modifier.clickable {
                if (canOpenMini()) onOpenMini() else if (canOpenInfo()) onSongInfoClick()
            } else Modifier),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ThresholdScope(condition = { progress() >= 1f && canOpenInfo() }) { marquee ->
                    Text(
                        title,
                        style = titleStyle,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                            .then(if (marquee) Modifier.basicMarquee() else Modifier),
                    )
                }
                ThresholdScope(condition = { progress() < .05f }) { mini ->
                    if (mini) TrialBadge(trialFlow, Modifier.padding(start = 6.dp))
                }
            }
            Spacer(Modifier.height(gap))
            Text(artist, color = colors.onSurfaceVariantSummary, style = artistStyle, maxLines = 1,
                softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun playerTitlePlacement(
    p: Float,
    mini: Rect,
    bottom: Rect,
    panel: Rect,
    panelFraction: Float,
    miniScale: Float,
    fullTitleHeight: Float,
    flight: PlayerCoverFlight?,
    viewport: Offset,
): PlayerTitlePlacement {
    val miniTextHeight = fullTitleHeight * miniScale
    val miniText = Rect(Offset(mini.left, mini.center.y - miniTextHeight / 2f), Size(mini.width, miniTextHeight))
    val full = if (bottom.isEmpty) miniText else bottom
    val target = if (panel.isEmpty) full else lerp(full, panel, panelFraction)
    val listOffset = Offset(-viewport.x, -viewport.y)
    fun labelOpacity(fraction: Float) = (fraction * 5f).coerceIn(0f, 1f)
    val turn = flight?.labelTurn
    val incoming = flight?.takeUnless { it.returning }
    val incomingFraction = incoming?.fraction(p)
    val incomingBounds = incoming?.source?.labelBounds
    val here: Rect
    val opacity: Float
    when {
        turn != null -> {
            val source = turn.sourceBounds.translate(listOffset)
            if (p <= turn.progress) {
                // Reversal during a list entrance: leave the actual in-flight position and
                // continue to the mini bar while the independently owned cover returns to the list.
                val t = turn.miniToTurn(p)
                val pivot = lerp(source, target, turn.fraction)
                here = lerp(miniText, pivot, t)
                opacity = 1f + (labelOpacity(turn.fraction) - 1f) * t
            } else {
                // A cancelled collapse can reopen; continue the original trajectory beyond the pivot.
                val t = turn.turnToFullFraction(p)
                here = lerp(source, target, t)
                opacity = labelOpacity(t)
            }
        }
        incomingBounds != null && incomingFraction != null -> {
            here = lerp(incomingBounds.translate(listOffset), target, incomingFraction)
            opacity = labelOpacity(incomingFraction)
        }
        else -> {
            // An ordinary full → mini, including returns with a real list cover, stays opaque.
            here = lerp(miniText, target, p)
            opacity = 1f
        }
    }
    val scale = (here.height / fullTitleHeight).coerceIn(.25f, 1.2f)
    return PlayerTitlePlacement(here.left, here.top, here.width, scale, opacity)
}
