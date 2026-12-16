package com.takahashirinta.ncrust.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.playlist.PlaylistAction
import com.takahashirinta.ncrust.playlist.PlaylistDraft
import com.takahashirinta.ncrust.playlist.PlaylistManager
import com.takahashirinta.ncrust.playlist.PlaylistOutcome
import com.takahashirinta.ncrust.playlist.PlaylistPanelMode
import com.takahashirinta.ncrust.playlist.PlaylistPanelRequest
import com.takahashirinta.ncrust.playlist.PlaylistPanelState
import com.takahashirinta.ncrust.playlist.PlaylistProblem
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.PlaylistStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.theme.contrastColorFor
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 选择器（尚未出结果的「添加到」）用底部毛玻璃面板；表单、结果与错误用整页。 */
private fun PlaylistPanelState.isPicker() =
    request?.mode == PlaylistPanelMode.ADD && result == null && problem == null

/**
 * 面板宿主：负责进出场与呈现方式，内容交给 [PlaylistManagementPanel]。
 * 进出场由单一进度驱动（graphicsLayer 位移 + 遮罩透明度），退场期间保留最后一帧。
 */
@Composable
fun PlaylistManagementOverlay(onDeleted: (Long) -> Unit = {}, onOpen: (Long) -> Unit) {
    val state by PlaylistManager.state.collectAsState()
    PlaylistPanelHost(
        state = state,
        actions = PlaylistManagementActions(
            onDraft = PlaylistManager::updateDraft,
            onPick = PlaylistManager::submitInBackground,
            onSubmit = PlaylistManager::submit,
            onCreate = PlaylistManager::createFromPicker,
            onClose = PlaylistManager::close,
            onFinish = { shown ->
                val deleted = shown.result?.takeIf {
                    shown.request?.mode == PlaylistPanelMode.DELETE && it.outcome == PlaylistOutcome.CONFIRMED
                }?.playlistId
                PlaylistManager.finish()
                deleted?.let(onDeleted)
            },
            onVerify = PlaylistManager::retryRead,
            onBackToEdit = PlaylistManager::backToEditor,
            onReload = { request -> PlaylistManager.open(request) },
            onOpen = onOpen,
        ),
    )
}

/** 面板宿主的全部回调；独立成值便于测试用合成状态驱动真实宿主。 */
class PlaylistManagementActions(
    val onDraft: ((PlaylistDraft) -> PlaylistDraft) -> Unit,
    val onPick: (Long) -> Unit,
    val onSubmit: (Long) -> Unit,
    val onCreate: () -> Unit,
    val onClose: () -> Unit,
    val onFinish: (PlaylistPanelState) -> Unit,
    val onVerify: () -> Unit,
    val onBackToEdit: () -> Unit,
    val onReload: (PlaylistPanelRequest) -> Unit,
    val onOpen: (Long) -> Unit,
)

@Composable
fun PlaylistPanelHost(state: PlaylistPanelState, actions: PlaylistManagementActions) {
    var retained by remember { mutableStateOf<PlaylistPanelState?>(null) }
    SideEffect { if (state.visible) retained = state }
    val current = if (state.visible) state else retained
    val picker = current?.isPicker() == true
    val progress = remember(picker) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val releaseMotion = rememberUpdatedState(motion)

    TrackOverlayBackdrop(active = (state.visible || retained != null) && picker)

    LaunchedEffect(state.visible, picker) {
        if (state.visible) {
            progress.animateTo(1f, motion.tween(MotionTransition.PanelEnter))
        } else {
            progress.animateTo(0f, motion.tween(MotionTransition.PanelExit))
            retained = null
        }
    }
    val shown = current ?: return
    BackHandler(enabled = state.visible, onBack = actions.onClose)

    val panel = @Composable { modifier: Modifier ->
        PlaylistManagementPanel(
            state = shown,
            onDraft = actions.onDraft,
            onSubmit = if (shown.isPicker()) actions.onPick else actions.onSubmit,
            onCreate = actions.onCreate,
            onClose = actions.onClose,
            onFinish = { actions.onFinish(shown) },
            onVerify = actions.onVerify,
            onBackToEdit = actions.onBackToEdit,
            onReload = { shown.request?.let(actions.onReload) },
            onOpen = actions.onOpen,
            modifier = modifier,
        )
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value * if (shown.isPicker()) 0.55f else 0.35f }
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = state.visible,
                ) { actions.onClose() },
        )
        if (shown.isPicker()) {
            var height by remember { mutableFloatStateOf(0f) }
            val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
            panel(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .onSizeChanged { height = it.height.toFloat() }
                    .graphicsLayer { translationY = size.height * (1f - progress.value) }
                    .pointerInput(progress) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (progress.value < 0.6f) actions.onClose()
                                    else progress.animateTo(1f, releaseMotion.value.tween(MotionTransition.PanelEnter))
                                }
                            },
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                if (height > 0f) {
                                    scope.launch {
                                        progress.snapTo((progress.value - amount / height).coerceIn(0f, 1f))
                                    }
                                }
                            },
                        )
                    },
            )
        } else {
            panel(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = size.height * 0.12f * (1f - progress.value)
                        alpha = progress.value
                    }
                    .pointerInput(Unit) {},
            )
        }
    }
}

/** 无网络的展示层：状态来自应用级协调器，便于用模拟状态验收真实 Compose 布局。 */
@Composable
fun PlaylistManagementPanel(
    state: PlaylistPanelState,
    onDraft: ((PlaylistDraft) -> PlaylistDraft) -> Unit,
    onSubmit: (Long) -> Unit,
    onCreate: () -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    onVerify: () -> Unit,
    onBackToEdit: () -> Unit,
    onReload: () -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    state.request ?: return
    if (state.isPicker()) {
        PlaylistPickerBody(state, onSubmit, onCreate, onReload, modifier)
    } else {
        PlaylistPageBody(state, onDraft, onSubmit, onClose, onFinish, onVerify, onBackToEdit, onReload, onOpen, modifier)
    }
}

@Composable
private fun PlaylistPickerBody(
    state: PlaylistPanelState,
    onSubmit: (Long) -> Unit,
    onCreate: () -> Unit,
    onReload: () -> Unit,
    modifier: Modifier,
) {
    val strings = LocalStrings.current
    val p = strings.playlists
    val colors = MiuixTheme.colorScheme
    val backdrop = LocalOverlayBackdrop.current
    val sheetShape = remember { GlassShape(NcrustRadius.Sheet) }
    val material = GlassBottomSheetDefaults.material()
    val stroke = GlassBottomSheetDefaults.stroke()

    Column(
        modifier = modifier
            .padding(horizontal = NcrustSpacing.Sm, vertical = NcrustSpacing.Sm)
            .glassPanel(
                backdrop = backdrop,
                shape = sheetShape,
                style = GlassDefaults.Style,
                material = material,
                stroke = stroke,
                shadow = GlassShadows.Float,
                shading = false,
                fallback = Modifier
                    .clip(RoundedCornerShape(NcrustRadius.Sheet))
                    .background(colors.surfaceContainer),
            )
            .navigationBarsPadding(),
    ) {
        // 顶部拖拽条视觉锚点
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = NcrustSpacing.Md),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(NcrustRadius.Pill))
                    .background(colors.onSurfaceVariantSummary.copy(alpha = 0.3f)),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = NcrustSpacing.Xl,
                    end = NcrustSpacing.Xl,
                    top = NcrustSpacing.Md,
                    bottom = NcrustSpacing.Md,
                ),
        ) {
            Text(
                text = p.add,
                color = colors.onSurface,
                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
            )
            val count = state.request?.songIds?.size ?: 0
            if (count > 0) {
                Spacer(Modifier.height(NcrustSpacing.Xxs))
                Text(
                    text = strings.trackCountSongs(count),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
        when {
            state.loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator()
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = NcrustSpacing.Md),
            ) {
                item(key = "create") {
                    PickerRow(title = p.create, subtitle = null, enabled = !state.busy, onClick = onCreate) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(NcrustRadius.Sm))
                                .background(colors.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                                contentDescription = null,
                                tint = playlistTextColor(colors.primary),
                                modifier = Modifier.size(NcrustSize.IconMd),
                            )
                        }
                    }
                }
                val owned = state.collection.items.filter { it.isOwnedBy(state.ownerId) }
                if (owned.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = strings.noPlaylists,
                            color = colors.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.body2,
                            modifier = Modifier.padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Lg),
                        )
                    }
                }
                items(owned, key = { it.id }) { playlist ->
                    val count = if (playlist.trackCount >= 0) strings.trackCount(playlist.trackCount) else p.unknown
                    PickerRow(
                        title = playlist.name,
                        subtitle = listOfNotNull(count, p.private.takeIf { playlist.privacy == 10 }).joinToString(" · "),
                        enabled = !state.busy,
                        onClick = { onSubmit(playlist.id) },
                    ) {
                        PlaylistArtwork(playlist.coverImgUrl, Modifier.size(52.dp))
                    }
                }
                if (!state.collection.complete) {
                    item(key = "incomplete") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = p.incomplete,
                                color = colors.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.footnote1,
                                modifier = Modifier.weight(1f),
                            )
                            BarTextAction(strings.retry, enabled = !state.busy, onClick = onReload)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Xs + NcrustSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(NcrustSpacing.Md + NcrustSpacing.Xxs))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun PlaylistPageBody(
    state: PlaylistPanelState,
    onDraft: ((PlaylistDraft) -> PlaylistDraft) -> Unit,
    onSubmit: (Long) -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    onVerify: () -> Unit,
    onBackToEdit: () -> Unit,
    onReload: () -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier,
) {
    val strings = LocalStrings.current
    val p = strings.playlists
    val colors = MiuixTheme.colorScheme
    val mode = state.request!!.mode
    Column(
        modifier = modifier
            .background(colors.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = NcrustSpacing.Xs, end = NcrustSpacing.Xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = strings.cancel,
                    tint = colors.onSurface,
                    modifier = Modifier.size(NcrustSize.IconSm),
                )
            }
            Text(
                text = when (mode) {
                    PlaylistPanelMode.ADD -> p.add
                    PlaylistPanelMode.CREATE -> p.create
                    PlaylistPanelMode.EDIT -> p.edit
                    PlaylistPanelMode.REMOVE -> p.remove
                    PlaylistPanelMode.DELETE -> p.delete
                    PlaylistPanelMode.REORDER -> p.sortTracks
                    PlaylistPanelMode.SUBSCRIBE -> p.subscribe
                    PlaylistPanelMode.UNSUBSCRIBE -> p.unsubscribe
                },
                color = colors.onSurface,
                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = NcrustSpacing.Sm),
            )
        }
        when {
            state.loading -> Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator()
            }
            state.result != null -> PlaylistResultBody(
                state = state,
                onFinish = onFinish,
                onVerify = onVerify,
                onBackToEdit = onBackToEdit,
                onOpen = onOpen,
                modifier = Modifier.weight(1f),
            )
            state.problem != null -> Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Sm),
            ) {
                Text(
                    text = playlistProblemText(state.problem, p),
                    color = colors.onSurface,
                    style = MiuixTheme.textStyles.body1,
                )
                Spacer(Modifier.height(NcrustSpacing.Xl))
                PlaylistButton(strings.retry, onReload)
            }
            else -> PlaylistEditorBody(state, onDraft, onSubmit, Modifier.weight(1f))
        }
    }
}

/** 只有待确认 / 部分完成 / 失败会停在这里（已确认直接收起并给轻提示）。 */
@Composable
private fun PlaylistResultBody(
    state: PlaylistPanelState,
    onFinish: () -> Unit,
    onVerify: () -> Unit,
    onBackToEdit: () -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier,
) {
    val p = LocalStrings.current.playlists
    val colors = MiuixTheme.colorScheme
    val result = state.result!!
    val mode = state.request!!.mode
    Column(
        modifier = modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Sm),
    ) {
        Text(
            text = when (result.outcome) {
                PlaylistOutcome.CONFIRMED -> p.confirmed
                PlaylistOutcome.PENDING -> if (result.playlistId == null) p.unknownCreate else p.pending
                PlaylistOutcome.PARTIAL -> if (state.request.songIds.isNotEmpty()) {
                    p.partial(result.confirmedIds.size, result.unresolvedIds.size)
                } else {
                    p.partial(
                        result.confirmedFields.count { it != PlaylistAction.CREATE },
                        3 - result.confirmedFields.count { it != PlaylistAction.CREATE },
                    )
                }
                PlaylistOutcome.FAILED -> p.failed
            },
            color = colors.onSurface,
            style = MiuixTheme.textStyles.title4.copy(fontWeight = FontWeight.SemiBold),
        )
        result.problem?.let {
            Spacer(Modifier.height(NcrustSpacing.Sm))
            Text(
                text = playlistProblemText(it, p),
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2,
            )
        }
        state.backupFile?.let {
            Spacer(Modifier.height(NcrustSpacing.Sm))
            Text(
                text = p.backup(it.absolutePath),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(NcrustSpacing.Xxl))
        val retryable = result.outcome in listOf(PlaylistOutcome.PENDING, PlaylistOutcome.PARTIAL) &&
            result.playlistId != null
        when {
            retryable -> PlaylistButton(p.verify, onVerify, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            result.outcome == PlaylistOutcome.FAILED -> PlaylistButton(
                text = p.backToEdit,
                onClick = onBackToEdit,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.busy) {
            Row(Modifier.padding(top = NcrustSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                Spacer(Modifier.width(NcrustSpacing.Md))
                Text(p.working, color = colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.body2)
            }
        }
        Spacer(Modifier.height(NcrustSpacing.Sm))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (result.playlistId != null && mode != PlaylistPanelMode.DELETE) {
                BarTextAction(p.open, enabled = !state.busy, onClick = { onOpen(result.playlistId) })
            }
            BarTextAction(
                text = if (result.outcome == PlaylistOutcome.CONFIRMED) p.done else p.stopTracking,
                enabled = !state.busy,
                onClick = onFinish,
            )
        }
    }
}

@Composable
private fun PlaylistEditorBody(
    state: PlaylistPanelState,
    onDraft: ((PlaylistDraft) -> PlaylistDraft) -> Unit,
    onSubmit: (Long) -> Unit,
    modifier: Modifier,
) {
    val p = LocalStrings.current.playlists
    val colors = MiuixTheme.colorScheme
    val mode = state.request!!.mode
    val editing = mode == PlaylistPanelMode.CREATE || mode == PlaylistPanelMode.EDIT
    val latestOnDraft by rememberUpdatedState(onDraft)

    Column(
        modifier = modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Sm),
        ) {
            if (editing) {
                val nameState = rememberTextFieldState(initialText = state.draft.name)
                LaunchedEffect(state.draft.name) {
                    if (nameState.text.toString() != state.draft.name) {
                        nameState.setTextAndPlaceCursorAtEnd(state.draft.name)
                    }
                }
                LaunchedEffect(nameState) {
                    snapshotFlow { nameState.text.toString() }.collect { value ->
                        if (value != state.draft.name && value.length <= 40) {
                            latestOnDraft { it.copy(name = value) }
                        }
                    }
                }

                val descState = rememberTextFieldState(initialText = state.draft.description)
                LaunchedEffect(state.draft.description) {
                    if (descState.text.toString() != state.draft.description) {
                        descState.setTextAndPlaceCursorAtEnd(state.draft.description)
                    }
                }
                LaunchedEffect(descState) {
                    snapshotFlow { descState.text.toString() }.collect { value ->
                        if (value != state.draft.description && value.length <= 1000) {
                            latestOnDraft { it.copy(description = value) }
                        }
                    }
                }

                PlaylistFieldLabel(p.name, "${state.draft.name.length}/40")
                Spacer(Modifier.height(NcrustSpacing.Sm))
                TextField(
                    state = nameState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = p.name },
                    enabled = !state.busy,
                    inputTransformation = InputTransformation.maxLength(40),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                Spacer(Modifier.height(NcrustSpacing.Xxl))
                PlaylistFieldLabel(p.description, "${state.draft.description.length}/1000")
                Spacer(Modifier.height(NcrustSpacing.Sm))
                TextField(
                    state = descState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = p.description },
                    enabled = !state.busy,
                    inputTransformation = InputTransformation.maxLength(1000),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
                )
                Spacer(Modifier.height(NcrustSpacing.Xxl))
                PlaylistFieldLabel(p.visibility)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NcrustRadius.Card))
                        .background(colors.surfaceContainer)
                        .padding(NcrustSpacing.Xs),
                    horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Xs),
                ) {
                    listOf(0 to p.public, 10 to p.private).forEach { (value, label) ->
                        val selected = state.draft.privacy == value
                        PlaylistButton(
                            text = label,
                            onClick = { onDraft { it.copy(privacy = value) } },
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f),
                            selected = selected,
                            containerColor = if (selected) colors.primary else Color.Transparent,
                            contentColor = if (selected) playlistTextColor(colors.primary) else colors.onSurface,
                        )
                    }
                }
            } else {
                Text(
                    text = when (mode) {
                        PlaylistPanelMode.DELETE -> p.deleteHint(state.snapshot?.info?.name.orEmpty())
                        PlaylistPanelMode.REORDER -> p.reorderHint(state.request.songIds.size)
                        PlaylistPanelMode.SUBSCRIBE, PlaylistPanelMode.UNSUBSCRIBE -> state.snapshot?.info?.name.orEmpty()
                        else -> p.removeHint(state.request.songIds.size)
                    },
                    color = colors.onSurface,
                    style = MiuixTheme.textStyles.body1,
                )
            }
        }
        val label = when (mode) {
            PlaylistPanelMode.CREATE -> p.create
            PlaylistPanelMode.EDIT -> p.save
            PlaylistPanelMode.DELETE -> p.delete
            PlaylistPanelMode.REORDER -> p.saveOrder
            PlaylistPanelMode.SUBSCRIBE -> p.subscribe
            PlaylistPanelMode.UNSUBSCRIBE -> p.unsubscribe
            else -> p.remove
        }
        val owned = state.snapshot?.info?.isOwnedBy(state.ownerId) == true
        val enabled = !state.busy && when {
            editing -> state.draft.valid
            mode == PlaylistPanelMode.REORDER -> owned && state.request.songIds.isNotEmpty()
            mode == PlaylistPanelMode.SUBSCRIBE || mode == PlaylistPanelMode.UNSUBSCRIBE -> state.snapshot != null && !owned
            else -> owned
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NcrustSpacing.Xl, vertical = NcrustSpacing.Lg),
        ) {
            PlaylistButton(label, { onSubmit(0) }, enabled = enabled, modifier = Modifier.fillMaxWidth())
            if (state.busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = NcrustSpacing.Lg),
                    size = 18.dp,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

@Composable
private fun PlaylistFieldLabel(label: String, value: String? = null) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md)) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
        if (value != null) {
            Text(
                text = value,
                color = colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
            )
        }
    }
}

fun playlistProblemText(problem: PlaylistProblem, p: PlaylistStrings): String = when (problem) {
    PlaylistProblem.LOGIN -> p.login
    PlaylistProblem.PERMISSION -> p.permission
    PlaylistProblem.RATE_LIMIT -> p.rateLimit
    PlaylistProblem.NETWORK -> p.network
    PlaylistProblem.ACCOUNT_CHANGED -> p.accountChanged
    PlaylistProblem.INVALID -> p.invalid
    PlaylistProblem.INCOMPLETE -> p.incomplete
    PlaylistProblem.REJECTED -> p.failed
}

/** 强调色可由用户任意选择，按亮度自动选择黑/白前景保障可读对比度。 */
internal fun playlistTextColor(background: Color): Color = contrastColorFor(background)

@Composable
fun PlaylistButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MiuixTheme.colorScheme.primary,
    contentColor: Color? = null,
    selected: Boolean? = null,
) {
    val latestClick by rememberUpdatedState(onClick)
    val colors = MiuixTheme.colorScheme
    val fg = contentColor ?: playlistTextColor(containerColor)
    TextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        cornerRadius = NcrustRadius.Sm,
        colors = ButtonDefaults.textButtonColors(
            color = containerColor,
            textColor = fg,
            disabledColor = colors.surfaceContainerHigh,
            disabledTextColor = colors.onSurfaceVariantSummary.copy(alpha = NcrustAlpha.Disabled),
        ),
        insideMargin = PaddingValues(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Md),
        modifier = modifier.clearAndSetSemantics {
            this.text = AnnotatedString(text)
            role = Role.Button
            selected?.let { this.selected = it }
            if (!enabled) disabled() else onClick { latestClick(); true }
        },
    )
}
