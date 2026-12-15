package com.takahashirinta.ncrust.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takahashirinta.ncrust.ui.ResponsiveContent
import com.takahashirinta.ncrust.ui.components.MarkdownText
import com.takahashirinta.ncrust.ui.components.TopScrimIconButton
import com.takahashirinta.ncrust.ui.components.openUpdateInBrowser
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.i18n.formatCacheBytes
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.update.DownloadState
import com.takahashirinta.ncrust.update.FailureReason
import com.takahashirinta.ncrust.update.UpdateInfo
import com.takahashirinta.ncrust.update.UpdateService
import com.takahashirinta.ncrust.update.forTarget
import com.takahashirinta.ncrust.update.targetKey
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 更新页：版本号、发布日期、大小、release 正文，以及下载 / 安装。
 *
 * 下载本身跑在 [UpdateService] 的应用级作用域里：这一页只是观察者，
 * 退出页面不会中断下载（进度是 StateFlow，回来接着显示）。
 */
@Composable
fun UpdateScreen(
    info: UpdateInfo,
    onBack: () -> Unit,
    onLater: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val downloadState by UpdateService.download.collectAsState()
    val pageState = downloadState.forTarget(info.targetKey)
    val contentBackdrop = rememberSurfaceLayerBackdrop()

    var installAfterDownload by remember { mutableStateOf(false) }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val ready = UpdateService.readyFor(info) ?: return@rememberLauncherForActivityResult
        if (UpdateService.canInstallPackages(context)) {
            if (!UpdateService.installApk(context, ready.file)) {
                toast(strings.updateInstallLaunchFailed)
            }
        } else {
            toast(strings.updateInstallBlockedHint)
        }
    }

    fun requestInstall() {
        val ready = UpdateService.readyFor(info) ?: run {
            toast(strings.updateDownloadFailed)
            return
        }
        if (!UpdateService.canInstallPackages(context)) {
            toast(strings.updateInstallBlockedHint)
            unknownSourcesLauncher.launch(UpdateService.unknownSourcesIntent(context))
            return
        }
        if (!UpdateService.installApk(context, ready.file)) {
            toast(strings.updateInstallLaunchFailed)
        }
    }

    LaunchedEffect(pageState, installAfterDownload) {
        if (installAfterDownload && pageState is DownloadState.Ready) {
            installAfterDownload = false
            requestInstall()
        }
    }

    BackHandler { onBack() }

    val textPadding = Modifier
        .padding(horizontal = NcrustSpacing.PageHorizontal)
        .statusBarsPadding()
        .padding(top = 72.dp, bottom = NcrustSpacing.Xl)
    val contentScrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop)
        ) {
            val scrollWholePage = maxHeight < 360.dp
            if (scrollWholePage) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    UpdateContent(info, modifier = textPadding)
                    UpdateActionBar(
                        state = pageState,
                        onDownload = {
                            installAfterDownload = true
                            UpdateService.startDownload(context, info)
                        },
                        onCancel = { UpdateService.cancelDownload() },
                        onRetry = {
                            installAfterDownload = true
                            UpdateService.startDownload(context, info)
                        },
                        onInstall = { requestInstall() },
                        onBrowser = { openUpdateInBrowser(context, info.releasePageUrl ?: info.assetUrl) },
                        onLater = onLater
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    ResponsiveContent(
                        maxWidth = 720.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        UpdateContent(
                            info,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(contentScrollState)
                                .then(textPadding)
                        )
                    }
                    UpdateActionBar(
                        state = pageState,
                        onDownload = {
                            installAfterDownload = true
                            UpdateService.startDownload(context, info)
                        },
                        onCancel = { UpdateService.cancelDownload() },
                        onRetry = {
                            installAfterDownload = true
                            UpdateService.startDownload(context, info)
                        },
                        onInstall = { requestInstall() },
                        onBrowser = { openUpdateInBrowser(context, info.releasePageUrl ?: info.assetUrl) },
                        onLater = onLater
                    )
                }
            }
        }

        TopScrimIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = strings.back,
            onClick = onBack,
            backdrop = contentBackdrop,
        )
    }
}

@Composable
private fun UpdateContent(info: UpdateInfo, modifier: Modifier) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(modifier = modifier) {
        Text(
            text = strings.updateTitle,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "v${info.version}",
            color = colors.primary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(NcrustSpacing.Lg))
        val released = releaseDateOf(info)
        if (released.isNotEmpty() || info.assetSize > 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = NcrustRadius.Card,
                insideMargin = PaddingValues(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Xs),
            ) {
                if (released.isNotEmpty()) {
                    UpdateMetaRow(strings.updateReleasedLabel, released)
                }
                if (released.isNotEmpty() && info.assetSize > 0) {
                    HorizontalDivider(color = colors.dividerLine)
                }
                if (info.assetSize > 0) {
                    UpdateMetaRow(strings.updateSizeLabel, formatCacheBytes(info.assetSize))
                }
            }
            Spacer(Modifier.height(NcrustSpacing.Lg))
        }
        SmallTitle(
            text = strings.updateNotesLabel,
            insideMargin = PaddingValues(horizontal = NcrustSpacing.Xs, vertical = NcrustSpacing.Sm),
        )
        val body = info.body?.trim().orEmpty()
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = NcrustRadius.Card,
            insideMargin = PaddingValues(NcrustSpacing.Lg),
        ) {
            if (body.isEmpty()) {
                Text(
                    text = strings.updateNoNotes,
                    color = colors.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2,
                )
            } else {
                MarkdownText(body)
            }
        }
        Spacer(Modifier.height(NcrustSpacing.Xl))
    }
}

@Composable
fun UpdatePageOverlay(onClose: () -> Unit) {
    val context = LocalContext.current
    val info = UpdateService.state.collectAsState().value.available
    LaunchedEffect(info) {
        if (info == null) onClose()
    }
    if (info == null) return
    UpdateScreen(
        info = info,
        onBack = onClose,
        onLater = {
            UpdateService.dismiss(context, info.version)
            onClose()
        }
    )
}

private fun releaseDateOf(info: UpdateInfo): String {
    val raw = info.publishedAt?.trim().orEmpty()
    return if (raw.length >= 10) raw.substring(0, 10) else raw
}

@Composable
private fun UpdateMetaRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.5f)
        )
    }
}

@Composable
private fun UpdateActionBar(
    state: DownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onInstall: () -> Unit,
    onBrowser: () -> Unit,
    onLater: () -> Unit
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer)
            .navigationBarsPadding()
            .padding(horizontal = NcrustSpacing.PageHorizontal, vertical = NcrustSpacing.Md)
    ) {
        when (state) {
            is DownloadState.Downloading -> {
                val total = state.total
                if (total > 0) {
                    val fraction = (state.downloaded.toFloat() / total).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = fraction,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(NcrustSpacing.Sm))
                    Text(
                        text = strings.updateDownloadingPercent((fraction * 100).toInt()),
                        color = colors.onSurface,
                        style = MiuixTheme.textStyles.body2,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InfiniteProgressIndicator(size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = strings.updateDownloading,
                            color = colors.onSurface,
                            style = MiuixTheme.textStyles.body2,
                        )
                    }
                }
                Spacer(Modifier.height(NcrustSpacing.Md))
                ActionButton(strings.updateCancelDownload, secondary = true, onClick = onCancel)
            }

            is DownloadState.Verifying -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InfiniteProgressIndicator(size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = strings.updateVerifying,
                        color = colors.onSurface,
                        style = MiuixTheme.textStyles.body2,
                    )
                }
                Spacer(Modifier.height(NcrustSpacing.Md))
            }

            is DownloadState.Failed -> {
                Text(
                    text = failureText(state.reason),
                    color = colors.primary,
                    style = MiuixTheme.textStyles.body2,
                    maxLines = 4
                )
                Spacer(Modifier.height(NcrustSpacing.Md))
                ActionButton(strings.retry, secondary = false, onClick = onRetry)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateOpenInBrowser, secondary = true, onClick = onBrowser)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateLater, secondary = true, onClick = onLater)
                return@Column
            }

            is DownloadState.Ready -> {
                ActionButton(strings.updateDownloadAndInstall, secondary = false, onClick = onInstall)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateOpenInBrowser, secondary = true, onClick = onBrowser)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateLater, secondary = true, onClick = onLater)
                return@Column
            }

            DownloadState.Idle -> {
                ActionButton(strings.updateDownloadAndInstall, secondary = false, onClick = onDownload)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateOpenInBrowser, secondary = true, onClick = onBrowser)
                Spacer(Modifier.height(NcrustSpacing.Sm))
                ActionButton(strings.updateLater, secondary = true, onClick = onLater)
            }
        }
    }
}

@Composable
private fun failureText(reason: FailureReason): String {
    val strings = LocalStrings.current
    return when (reason) {
        FailureReason.NETWORK -> strings.updateDownloadFailed
        FailureReason.PACKAGE_MISMATCH -> strings.updatePackageMismatch
        FailureReason.VERSION_NOT_HIGHER -> strings.updateVersionNotHigher
        FailureReason.SIGNATURE_MISMATCH -> strings.updateSignatureMismatch
        FailureReason.ARCHIVE_UNREADABLE -> strings.updateArchiveUnreadable
    }
}

@Composable
private fun ActionButton(text: String, secondary: Boolean, onClick: () -> Unit) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (secondary) {
            ButtonDefaults.textButtonColors()
        } else {
            ButtonDefaults.textButtonColorsPrimary()
        },
        cornerRadius = NcrustRadius.Md,
        insideMargin = PaddingValues(vertical = 12.dp, horizontal = NcrustSpacing.Lg),
    )
}
