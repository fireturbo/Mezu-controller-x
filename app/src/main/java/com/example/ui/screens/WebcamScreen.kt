package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ConnectionState
import com.example.data.PeripheralType
import com.example.data.WebcamSettings
import com.example.ui.components.MetricBadge
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar
import com.example.usb.EthernetMonitor
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

@Composable
fun WebcamScreen(
    settings: WebcamSettings,
    connectionState: ConnectionState,
    serverRunning: Boolean,
    viewerCount: Int,
    framesStreamed: Long,
    onToggleServer: () -> Unit,
    onPushFrame: (ByteArray) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = PeripheralType.WEBCAM.accent

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasPermission = granted },
    )

    var useFront by remember(settings.useFrontCamera) { mutableStateOf(settings.useFrontCamera) }
    var torchOn by remember { mutableStateOf(false) }
    var showGrid by remember(settings.showGrid) { mutableStateOf(settings.showGrid) }
    var privacyMute by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(0f) }
    var activeCamera by remember { mutableStateOf<Camera?>(null) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(zoomRatio, activeCamera) {
        activeCamera?.cameraControl?.setLinearZoom(zoomRatio)
    }

    LaunchedEffect(torchOn, activeCamera, useFront) {
        if (!useFront) {
            runCatching { activeCamera?.cameraControl?.enableTorch(torchOn) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "كاميرا ويب USB",
            accent = accent,
            connectionState = connectionState,
            onBack = onBack,
            onOpenSettings = onOpenSettings,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Camera Viewfinder Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF07090E))
                    .border(
                        width = 1.5.dp,
                        color = if (serverRunning && !privacyMute) accent else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(22.dp),
                    )
                    .testTag("webcam_preview_container"),
                contentAlignment = Alignment.Center,
            ) {
                if (!hasPermission) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "يلزم إذن الكاميرا لتشغيل كاميرا الويب وبث الإطارات عبر USB",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.testTag("webcam_grant_permission_button"),
                        ) {
                            Text("منح إذن الكاميرا")
                        }
                    }
                } else if (privacyMute) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.VideocamOff,
                            contentDescription = "كتم الكاميرا للخصوصية",
                            tint = accent,
                            modifier = Modifier.size(52.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("غالق الخصوصية مفعل", color = MaterialTheme.colorScheme.onSurface)
                    }
                } else {
                    val targetSize = when (settings.resolution) {
                        "480p" -> Size(640, 480)
                        "720p" -> Size(1280, 720)
                        else -> Size(1280, 720)
                    }
                    AndroidView(
                        factory = { ctx -> PreviewView(ctx) },
                        update = { previewView ->
                            val future = ProcessCameraProvider.getInstance(context)
                            future.addListener({
                                val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                                val selector = if (useFront) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setTargetResolution(targetSize)
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                var lastPushMs = 0L
                                val minIntervalMs = (1000L / settings.targetFps.coerceIn(10, 60))
                                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                    val now = System.currentTimeMillis()
                                    if (serverRunning && !privacyMute && (now - lastPushMs) >= minIntervalMs) {
                                        lastPushMs = now
                                        runCatching {
                                            val rawBmp = imageProxy.toBitmap()
                                            val mat = Matrix().apply {
                                                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
                                                if (settings.mirrorHorizontal) postScale(-1f, 1f)
                                                if (settings.flipVertical) postScale(1f, -1f)
                                            }
                                            val finalBmp = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, mat, true)
                                            val out = ByteArrayOutputStream()
                                            finalBmp.compress(Bitmap.CompressFormat.JPEG, settings.jpegQuality, out)
                                            onPushFrame(out.toByteArray())
                                            if (finalBmp !== rawBmp) finalBmp.recycle()
                                        }
                                    }
                                    imageProxy.close()
                                }
                                runCatching {
                                    provider.unbindAll()
                                    activeCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                                }
                            }, ContextCompat.getMainExecutor(context))
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (showGrid) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val colW = size.width / 3f
                            val rowH = size.height / 3f
                            for (i in 1..2) {
                                drawLine(Color.White.copy(alpha = 0.25f), Offset(colW * i, 0f), Offset(colW * i, size.height), 1.5f)
                                drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, rowH * i), Offset(size.width, rowH * i), 1.5f)
                            }
                        }
                    }

                    // Overlay Controls inside Viewfinder
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.55f)),
                    ) {
                        IconButton(onClick = { useFront = !useFront }, modifier = Modifier.testTag("webcam_switch_lens")) {
                            Icon(Icons.Rounded.Cameraswitch, contentDescription = "تبديل الكاميرا", tint = Color.White)
                        }
                        IconButton(onClick = { showGrid = !showGrid }) {
                            Icon(Icons.Rounded.GridOn, contentDescription = "الشبكة", tint = if (showGrid) accent else Color.White)
                        }
                        if (!useFront) {
                            IconButton(onClick = { torchOn = !torchOn }) {
                                Icon(
                                    imageVector = if (torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                    contentDescription = "الفلاش",
                                    tint = if (torchOn) accent else Color.White,
                                )
                            }
                        }
                    }

                    if (serverRunning) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.85f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "بث مباشر",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Zoom Slider
            if (hasPermission && !privacyMute) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("تقريب", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = zoomRatio,
                        onValueChange = { zoomRatio = it },
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f),
                    )
                    MonoText("${String.format("%.1f", 1f + zoomRatio * 4f)}x", color = accent)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val qualityLabel = when {
                    settings.jpegQuality >= 80 -> "عالية"
                    settings.jpegQuality >= 55 -> "متوسطة"
                    else -> "خفيفة"
                }
                MetricBadge("الحالة", if (serverRunning) "يبث الآن" else "متوقف", accent, Modifier.weight(1f))
                MetricBadge("العدسة", if (settings.useFrontCamera) "أمامية" else "خلفية", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricBadge("الجودة", qualityLabel, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }

            // Primary Stream Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onToggleServer,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (serverRunning) MaterialTheme.colorScheme.error else accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("webcam_toggle_stream"),
                ) {
                    Icon(if (serverRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (serverRunning) "إيقاف البث" else "بدء بث USB")
                }

                OutlinedButton(
                    onClick = { privacyMute = !privacyMute },
                    modifier = Modifier.height(52.dp).testTag("webcam_privacy_toggle"),
                ) {
                    Icon(if (privacyMute) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff, contentDescription = null)
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(if (privacyMute) "إظهار" else "خصوصية")
                }
            }

            // Android 14+ Native UVC Webcam Preference Shortcut
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (EthernetMonitor.supportsNativeUvcWebcam()) {
                                "كاميرا USB الأصلية متاحة في إعدادات النظام"
                            } else {
                                "اضغط «إعداد USB» أو شغّل الكاميرا من برنامج الكمبيوتر"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    OutlinedButton(onClick = { EthernetMonitor.openUsbPreferences(context) }) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("إعداد USB")
                    }
                }
            }
        }
    }
}
