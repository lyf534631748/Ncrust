package com.takahashirinta.ncrust.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.takahashirinta.ncrust.auth.QrPairServer
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.LocalNcrustSemanticColors
import com.takahashirinta.ncrust.ui.tokens.NcrustAlpha
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TAG = "QrLogin"

/** 扫码状态机（UI 侧）。 */
private enum class QrState { Loading, Waiting, Scanned, Expired, Failed, InvalidSession, NetworkError }

/**
 * 平板 / 大屏独占的扫码登录弹窗。
 *
 * 流程：`/eapi/login/qrcode/unikey`（eapi + PC 客户端身份 + type=3，打 interfacepc）拿到
 * unikey，本地渲染二维码，每 2 秒轮询 `client/login`：801 待扫 / 802 已扫待确认 / 803 成功。
 * 803 后用 Set-Cookie 打一次 `account/get` 校验会话有效才回调登录成功。
 * 「通用登录」退回到 WebView 官方登录页。
 */
@Composable
fun QrLoginDialog(
    onLoginSuccess: (cookie: String) -> Unit,
    onGenericLogin: () -> Unit,
    onDismiss: () -> Unit,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val backdrop = LocalOverlayBackdrop.current
    val handleDismissFinished = rememberOverlayDismissFinished(show, onDismissFinished)

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var state by remember { mutableStateOf(QrState.Loading) }
    var pollJob by remember { mutableStateOf<Job?>(null) }
    var pairServer by remember { mutableStateOf<QrPairServer?>(null) }

    fun hintFor(current: QrState): String = when (current) {
        QrState.Scanned -> strings.qrScannedHint
        QrState.Expired -> strings.qrExpiredHint
        QrState.Failed -> strings.qrLoadFailed
        QrState.InvalidSession -> strings.qrSessionInvalid
        QrState.NetworkError -> strings.qrNetworkError
        else -> strings.qrScanHint
    }

    fun refresh() {
        pollJob?.cancel()
        pairServer?.stop()
        pairServer = null
        qrBitmap = null
        state = QrState.Loading
        pollJob = scope.launch {
            val key = PlaylistApi.getLoginQrKey()
            if (key == null || key.unikey.isEmpty()) {
                state = QrState.Failed
                return@launch
            }
            // 官方 App 扫码走轮询；Ncrust 手机扫码走局域网回传，两条路谁先到用谁。
            pairServer = QrPairServer(key.unikey) { cookie -> onLoginSuccess(cookie) }.also { it.start() }
            val qrContent = key.qrurl
            qrBitmap = key.qrimg?.let { decodeQrImage(it) } ?: generateQrBitmap(qrContent)
            if (qrBitmap == null) {
                state = QrState.Failed
                return@launch
            }
            state = QrState.Waiting
            var ticks = 0
            while (ticks < 150) {
                delay(2_000)
                ticks++
                val st = runCatching { PlaylistApi.checkLoginQr(key.unikey) }.getOrNull()
                if (st == null) {
                    Log.w(TAG, "poll failed (transient), retry")
                    continue
                }
                Log.d(TAG, "poll code=${st.code} hasCookie=${st.cookie != null}")
                when (st.code) {
                    800 -> {
                        state = QrState.Expired
                        return@launch
                    }
                    802 -> state = QrState.Scanned
                    803 -> {
                        val cookie = st.cookie
                        if (cookie == null) {
                            Log.e(TAG, "803 without non-empty MUSIC_U in Set-Cookie")
                            state = QrState.Failed
                            return@launch
                        }
                        when (PlaylistApi.validateSession(cookie)) {
                            PlaylistApi.SessionCheck.Valid -> {
                                Log.d(TAG, "session validated, handing off login")
                                onLoginSuccess(cookie)
                            }
                            PlaylistApi.SessionCheck.Invalid -> {
                                Log.w(TAG, "session rejected by account/get")
                                state = QrState.InvalidSession
                            }
                            PlaylistApi.SessionCheck.Unknown -> {
                                Log.w(TAG, "session check failed (network)")
                                state = QrState.NetworkError
                            }
                        }
                        return@launch
                    }
                }
            }
            state = QrState.Expired
        }
    }

    LaunchedEffect(show) {
        if (show) refresh()
    }
    DisposableEffect(Unit) {
        onDispose {
            pollJob?.cancel()
            pairServer?.stop()
        }
    }

    val refreshable = state == QrState.Expired || state == QrState.Failed ||
        state == QrState.InvalidSession || state == QrState.NetworkError

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = strings.qrLoginTitle,
        onDismissRequest = onDismiss,
        onDismissFinished = handleDismissFinished,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Card(
                modifier = Modifier.size(224.dp),
                cornerRadius = NcrustRadius.Card,
                colors = CardDefaults.defaultColors(color = Color.White),
                showIndication = true,
                onClick = if (refreshable) ({ refresh() }) else null,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val bmp = qrBitmap
                    when {
                        bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().padding(NcrustSpacing.Sm),
                            contentScale = ContentScale.Fit,
                        )
                        state == QrState.Loading -> InfiniteProgressIndicator()
                        else -> Text(
                            text = hintFor(state),
                            color = LocalNcrustSemanticColors.current.pureBlack.copy(alpha = NcrustAlpha.Secondary),
                            style = MiuixTheme.textStyles.footnote1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(NcrustSpacing.Lg),
                        )
                    }
                }
            }

            Spacer(Modifier.height(NcrustSpacing.Md))
            Text(
                text = hintFor(state),
                color = if (state == QrState.Scanned) colors.primary else colors.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(NcrustSpacing.Xl))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NcrustSpacing.Md),
            ) {
                GlassDialogButton(
                    onClick = onDismiss,
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f),
                    pressedColor = colors.onBackground.copy(alpha = 0f),
                ) {
                    Text(text = strings.close, style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = onGenericLogin,
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f),
                    pressedColor = colors.onBackground.copy(alpha = 0f),
                ) {
                    Text(text = strings.qrGenericLogin, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** 解析 `data:image/png;base64,...` 为 Bitmap；失败返回 null。 */
private fun decodeQrImage(dataUrl: String): Bitmap? = runCatching {
    val b64 = dataUrl.substringAfter("base64,", dataUrl)
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

/** zxing 本地生成二维码位图（纯黑白，白底）。失败返回 null。 */
private fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    val matrix = com.google.zxing.qrcode.QRCodeWriter()
        .encode(content, com.google.zxing.BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(
                x,
                y,
                if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
            )
        }
    }
    bmp
}.getOrNull()
