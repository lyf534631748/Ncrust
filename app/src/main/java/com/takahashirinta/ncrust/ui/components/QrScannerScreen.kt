package com.takahashirinta.ncrust.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.takahashirinta.ncrust.auth.CookieManager
import com.takahashirinta.ncrust.auth.QrPair
import com.takahashirinta.ncrust.auth.QrPairClient
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.tokens.NcrustSize
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private sealed interface ScanStatus {
    data object Scanning : ScanStatus
    data object Connecting : ScanStatus
    data object Success : ScanStatus
    data class Failed(val message: String) : ScanStatus
}

/**
 * 手机端扫码授权页：相机识别平板上的登录二维码，解析 unikey 后经局域网把本机
 * cookie 回传给平板。使用 CameraX + zxing core 本地解码。
 */
@Composable
fun QrAuthorizeScreen(
    onAuthorized: () -> Unit,
    onClose: () -> Unit,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val executor = remember { Executors.newSingleThreadExecutor() }
    val handled = remember { AtomicBoolean(false) }

    var status by remember { mutableStateOf<ScanStatus>(ScanStatus.Scanning) }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { hasPermission = it }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun handleContent(content: String) {
        val unikey = QrPair.unikeyFromQrContent(content)
        val cookie = CookieManager.getCookie(context)
        when {
            unikey == null -> status = ScanStatus.Failed(strings.scanFailed)
            cookie.isNullOrBlank() -> status = ScanStatus.Failed(strings.scanNoCookie)
            else -> {
                status = ScanStatus.Connecting
                scope.launch {
                    val ok = QrPairClient.sendCookie(unikey, cookie)
                    if (ok) {
                        status = ScanStatus.Success
                        delay(900)
                        onAuthorized()
                    } else {
                        status = ScanStatus.Failed(strings.scanFailed)
                    }
                }
            }
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(hasPermission) {
        if (!hasPermission) return@LaunchedEffect
        val provider = suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching { cont.resume(future.get()) }
                    .onFailure { cont.resumeWithException(it) }
            }, ContextCompat.getMainExecutor(context))
        }
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build(),
            )
            .build()
        analysis.setAnalyzer(executor) { proxy ->
            val text = runCatching { decodeQr(proxy) }.getOrNull()
            proxy.close()
            if (text != null && handled.compareAndSet(false, true)) {
                previewView.post { handleContent(text) }
            }
        }
        try {
            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis,
            )
            awaitCancellation()
        } finally {
            runCatching { provider.unbindAll() }
        }
    }

    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (hasPermission) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    text = strings.scanPermissionNeeded,
                    color = Color.White,
                    style = MiuixTheme.textStyles.body1,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (status is ScanStatus.Scanning) {
                Text(
                    text = strings.scanPrompt,
                    color = Color.White,
                    style = MiuixTheme.textStyles.body1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 32.dp, start = 56.dp, end = 56.dp),
                )
            }

            when (val current = status) {
                ScanStatus.Connecting -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    InfiniteProgressIndicator()
                    Spacer(Modifier.height(NcrustSpacing.Md))
                    Text(
                        text = strings.scanConnecting,
                        color = Color.White,
                        style = MiuixTheme.textStyles.body1,
                    )
                }
                ScanStatus.Success -> Text(
                    text = strings.scanSuccess,
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.title4,
                    modifier = Modifier.align(Alignment.Center),
                )
                is ScanStatus.Failed -> Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = current.message,
                        color = Color.White,
                        style = MiuixTheme.textStyles.body1,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(NcrustSpacing.Lg))
                    TextButton(
                        text = strings.retry,
                        onClick = {
                            handled.set(false)
                            status = ScanStatus.Scanning
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                ScanStatus.Scanning -> Unit
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(NcrustSpacing.Md),
            ) {
                GlassIconButton(
                    onClick = onClose,
                    inheritTopBarMaterial = false,
                    backdrop = null,
                    fill = Color.Black.copy(alpha = 0.45f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                        contentDescription = strings.close,
                        tint = Color.White,
                        modifier = Modifier.size(NcrustSize.IconSm),
                    )
                }
            }
        }
    }
}

private val DECODE_HINTS = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true,
)

/** 从 CameraX 的 YUV_420_888 帧中取 Y 平面，交给 zxing 解码。 */
private fun decodeQr(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val data = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        buffer.rewind()
        buffer.get(data, 0, minOf(data.size, buffer.remaining()))
    } else {
        val row = ByteArray(rowStride)
        var offset = 0
        for (y in 0 until height) {
            val len = minOf(rowStride, buffer.remaining())
            if (len <= 0) break
            buffer.get(row, 0, len)
            for (x in 0 until width) data[offset + x] = row[x * pixelStride]
            offset += width
        }
    }
    val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
    return runCatching {
        MultiFormatReader().apply { setHints(DECODE_HINTS) }
            .decode(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrNull()
}
