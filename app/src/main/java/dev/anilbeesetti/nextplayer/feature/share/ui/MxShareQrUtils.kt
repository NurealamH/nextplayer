package dev.anilbeesetti.nextplayer.feature.share.ui

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.MxAmoledBlack
import dev.anilbeesetti.nextplayer.core.ui.theme.MxBlue
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.MxShareDiscoveryService
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.QrPeerInfo
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

fun generateMxShareQrBitmap(payload: String, sizePx: Int = 560): Bitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 2,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
    )
    val matrix = QRCodeWriter().encode(
        payload,
        BarcodeFormat.QR_CODE,
        sizePx,
        sizePx,
        hints,
    )
    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val offset = y * width
        for (x in 0 until width) {
            pixels[offset + x] = if (matrix.get(
                    x,
                    y,
                )
            ) {
                AndroidColor.BLACK
            } else {
                AndroidColor.WHITE
            }
        }
    }
    Bitmap.createBitmap(
        width,
        height,
        Bitmap.Config.ARGB_8888,
    ).apply {
        setPixels(
            pixels,
            0,
            width,
            0,
            0,
            width,
            height,
        )
    }
}.getOrNull()

@Composable
fun MxShareQrCardDialog(payload: String, ipAddress: String, port: Int, onDismiss: () -> Unit) {
    val bitmap = remember(payload) { generateMxShareQrBitmap(payload = payload) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MxCardSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.mx_share_qr_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = stringResource(R.string.mx_share_qr_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                    textAlign = TextAlign.Center,
                )
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.mx_share_qr_title),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (ipAddress.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MxElevatedCard,
                    ) {
                        Text(
                            text = "$ipAddress:$port",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MxBlue,
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 8.dp,
                            ),
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(text = stringResource(R.string.done))
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun MxShareQrScannerDialog(
    onScanned: (QrPeerInfo) -> Unit,
    onInvalidQr: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cameraPermission = rememberPermissionState(permission = Manifest.permission.CAMERA)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MxCardSurface,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.mx_share_scanner_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = NextIcons.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = Color.White,
                        )
                    }
                }

                if (cameraPermission.status.isGranted) {
                    CameraQrPreviewBox(
                        onScanned = onScanned,
                        onInvalidQr = onInvalidQr,
                    )
                    Text(
                        text = stringResource(R.string.mx_share_scanner_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MxMutedText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MxAmoledBlack)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.QrScanner,
                            contentDescription = null,
                            tint = MxBlue,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = stringResource(R.string.mx_share_camera_permission_needed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = { cameraPermission.launchPermissionRequest() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MxBlue,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(text = stringResource(R.string.mx_share_grant_camera_permission))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraQrPreviewBox(onScanned: (QrPeerInfo) -> Unit, onInvalidQr: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val handled = remember { AtomicBoolean(false) }
    val lastInvalidTime = remember { longArrayOf(0L) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(
        lifecycleOwner,
        previewView,
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .apply {
                        setAnalyzer(analysisExecutor) { imageProxy ->
                            try {
                                if (handled.get()) return@setAnalyzer
                                val yPlane = imageProxy.planes.firstOrNull() ?: return@setAnalyzer
                                val buffer = yPlane.buffer
                                val data = ByteArray(buffer.remaining())
                                buffer.get(data)
                                val source = PlanarYUVLuminanceSource(
                                    data,
                                    yPlane.rowStride,
                                    imageProxy.height,
                                    0,
                                    0,
                                    imageProxy.width,
                                    imageProxy.height,
                                    false,
                                )
                                val bitmap = BinaryBitmap(HybridBinarizer(source))
                                val rawText = runCatching { reader.decodeWithState(bitmap).text }
                                    .getOrNull()
                                if (!rawText.isNullOrBlank()) {
                                    val parsed = MxShareDiscoveryService.parseQrPairingPayload(
                                        raw = rawText,
                                    )
                                    if (parsed != null) {
                                        if (handled.compareAndSet(
                                                false,
                                                true,
                                            )
                                        ) {
                                            previewView.post { onScanned(parsed) }
                                        }
                                    } else {
                                        val now = System.currentTimeMillis()
                                        if (now - lastInvalidTime[0] > 2000L) {
                                            lastInvalidTime[0] = now
                                            previewView.post { onInvalidQr() }
                                        }
                                    }
                                }
                            } finally {
                                reader.reset()
                                imageProxy.close()
                            }
                        }
                    }

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis,
                )
                boundCamera = camera
            }
        }
        providerFuture.addListener(
            listener,
            ContextCompat.getMainExecutor(context),
        )

        onDispose {
            runCatching {
                if (providerFuture.isDone) {
                    providerFuture.get().unbindAll()
                }
            }
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(MxAmoledBlack),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .size(190.dp)
                .border(
                    width = 2.dp,
                    color = MxBlue,
                    shape = RoundedCornerShape(18.dp),
                ),
        )
        if (boundCamera?.cameraInfo?.hasFlashUnit() == true) {
            IconButton(
                onClick = {
                    val next = !torchEnabled
                    torchEnabled = next
                    boundCamera?.cameraControl?.enableTorch(next)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MxAmoledBlack.copy(alpha = 0.65f)),
            ) {
                Icon(
                    imageVector = if (torchEnabled) {
                        NextIcons.FlashlightOn
                    } else {
                        NextIcons.FlashlightOff
                    },
                    contentDescription = null,
                    tint = Color.White,
                )
            }
        }
    }
}
