package com.takahashirinta.ncrust.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.playlist.PlaylistNotice
import com.takahashirinta.ncrust.playlist.PlaylistNoticeKind
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.PlaylistStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class NoticeContent(
    val text: String,
    val busy: Boolean,
    val serial: Long = 0,
    val openId: Long? = null,
)

/** 已确认的结果在提示条上停留的时长；进行中的任务不计时，直到结果出来。 */
private const val NOTICE_HOLD_MS = 2600L

/**
 * 播放列表写入的悬浮毛玻璃轻提示条，叠在迷你播放卡与导航栏之上。
 * 进出场用单一进度在 graphicsLayer 中位移 + 淡入，零重组。
 */
@Composable
fun PlaylistNoticeHost(
    onOpen: (Long) -> Unit,
    onDeleted: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val notice by PlaylistManager.notice.collectAsState()
    val task by PlaylistManager.state.collectAsState()
    val batch by PlaylistManager.batch.collectAsState()
    val p = LocalStrings.current.playlists
    val motion = LocalMotion.current

    LaunchedEffect(notice?.serial) {
        val current = notice ?: return@LaunchedEffect
        if (current.kind == PlaylistNoticeKind.DELETED) current.playlistId?.let(onDeleted)
        delay(NOTICE_HOLD_MS)
        PlaylistManager.dismissNotice(current.serial)
    }

    val content = when {
        batch.running -> NoticeContent(p.batchProgress(batch.done, batch.total), busy = true)
        task.working -> NoticeContent(p.working, busy = true)
        else -> notice?.let {
            NoticeContent(
                text = noticeText(it, p),
                busy = false,
                serial = it.serial,
                openId = it.playlistId.takeIf { _ ->
                    it.kind == PlaylistNoticeKind.CREATED || it.kind == PlaylistNoticeKind.ADDED
                },
            )
        }
    }
    var retained by remember { mutableStateOf<NoticeContent?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(content != null) {
        if (content != null) {
            progress.animateTo(1f, motion.tween(MotionTransition.PanelEnter))
        } else {
            progress.animateTo(0f, motion.tween(MotionTransition.PanelExit))
            retained = null
        }
    }
    SideEffect { if (content != null) retained = content }
    val shown = content ?: retained ?: return

    val openId = shown.openId
    PlaylistNoticeBar(
        text = shown.text,
        busy = shown.busy,
        progress = { progress.value },
        actionLabel = p.view.takeIf { openId != null },
        onAction = {
            PlaylistManager.dismissNotice(shown.serial)
            openId?.let(onOpen)
        },
        onDismiss = { PlaylistManager.dismissNotice(shown.serial) },
        modifier = modifier,
    )
}

/** 提示条本体（无状态）：悬浮圆角毛玻璃胶囊，[progress] 只在 graphicsLayer 中读取。 */
@Composable
fun PlaylistNoticeBar(
    text: String,
    busy: Boolean,
    progress: () -> Float,
    actionLabel: String?,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalPageBackdrop.current
    val glassShape = remember { GlassShape(NcrustRadius.Card) }
    val material = GlassNavigationBarDefaults.material()
    val stroke = GlassNavigationBarDefaults.stroke()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Xs),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val t = progress()
                    translationY = size.height * (1f - t)
                    alpha = t
                }
                .glassPanel(
                    backdrop = backdrop,
                    shape = glassShape,
                    style = GlassDefaults.Style,
                    material = material,
                    stroke = stroke,
                    shadow = GlassShadows.Float,
                    shading = false,
                    fallback = Modifier
                        .clip(RoundedCornerShape(NcrustRadius.Card))
                        .background(colors.surfaceContainerHigh),
                )
                .clickable(enabled = !busy, role = Role.Button, onClick = onDismiss)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .heightIn(min = NcrustSize.MinTouchTarget)
                .padding(start = NcrustSpacing.Lg, end = NcrustSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) {
                CircularProgressIndicator(size = 16.dp, strokeWidth = 2.dp)
                Spacer(Modifier.width(NcrustSpacing.Md))
            }
            Text(
                text = text,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = NcrustSpacing.Md),
            )
            if (actionLabel != null) {
                TextButton(
                    text = actionLabel,
                    onClick = onAction,
                    cornerRadius = NcrustRadius.Xs,
                    minWidth = 0.dp,
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(NcrustSpacing.Md),
                    colors = ButtonDefaults.textButtonColors(
                        color = Color.Transparent,
                        textColor = colors.primary,
                    ),
                    textStyle = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                )
            } else {
                Spacer(Modifier.width(NcrustSpacing.Md))
            }
        }
    }
}

private fun noticeText(notice: PlaylistNotice, p: PlaylistStrings): String = when (notice.kind) {
    PlaylistNoticeKind.ADDED -> p.noticeAdded(notice.name)
    PlaylistNoticeKind.REMOVED -> p.noticeRemoved(notice.count)
    PlaylistNoticeKind.REORDERED -> p.noticeReordered
    PlaylistNoticeKind.CREATED -> p.noticeCreated(notice.name)
    PlaylistNoticeKind.SAVED -> p.noticeSaved
    PlaylistNoticeKind.DELETED -> p.noticeDeleted(maxOf(1, notice.count))
    PlaylistNoticeKind.SUBSCRIBED -> p.noticeSubscribed(notice.name)
    PlaylistNoticeKind.UNSUBSCRIBED -> p.noticeUnsubscribed(notice.name)
}
