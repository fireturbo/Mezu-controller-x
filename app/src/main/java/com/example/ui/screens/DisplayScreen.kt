package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.ConnectionState
import com.example.data.DisplaySettings
import com.example.data.PeripheralType
import com.example.ui.components.MetricBadge
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar

@Composable
fun DisplayScreen(
    settings: DisplaySettings,
    connectionState: ConnectionState,
    serverRunning: Boolean,
    liveFps: Int,
    liveBitrateMbps: Float,
    liveFrameSize: String,
    frameBitmap: Bitmap?,
    onToggleReceiver: () -> Unit,
    onSendTouch: (action: Int, normX: Float, normY: Float) -> Unit,
    onSyncConfig: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = PeripheralType.DISPLAY.accent
    val context = LocalContext.current
    var lastTouchLabel by remember { mutableStateOf("--") }

    // Honor keep-screen-on preference while viewing external display
    DisposableEffect(settings.keepScreenOn) {
        val window = (context as? Activity)?.window
        if (settings.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "شاشة خارجية عبر USB",
            accent = accent,
            connectionState = connectionState,
            telemetryText = "${settings.resolution} • ${if (liveFps > 0) "$liveFps fps" else "${settings.targetFps}Hz"} • :${settings.port}",
            onBack = onBack,
            onOpenSettings = onOpenSettings,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Monitor Viewport with Touch-to-PC Passthrough
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF07090E))
                    .border(
                        width = 1.5.dp,
                        color = if (serverRunning) accent else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(20.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height).coerceIn(0f, 1f)
                            lastTouchLabel = "${(nx * 100).toInt()}%, ${(ny * 100).toInt()}%"
                            onSendTouch(0, nx, ny)
                            onSendTouch(1, nx, ny)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onSendTouch(1, 0f, 0f) },
                            onDrag = { change, _ ->
                                change.consume()
                                val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                                val ny = (change.position.y / size.height).coerceIn(0f, 1f)
                                lastTouchLabel = "${(nx * 100).toInt()}%, ${(ny * 100).toInt()}%"
                                onSendTouch(2, nx, ny)
                            },
                        )
                    }
                    .testTag("display_viewport"),
                contentAlignment = Alignment.Center,
            ) {
                if (frameBitmap != null) {
                    Image(
                        bitmap = frameBitmap.asImageBitmap(),
                        contentDescription = "بث شاشة الكمبيوتر عبر USB",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CastConnected,
                            contentDescription = null,
                            tint = if (serverRunning) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (serverRunning) "المستقبل يعمل — بانتظار بث الكمبيوتر" else "شاشة USB جاهزة للتشغيل",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "اضغط «تشغيل المستقبل» ثم وجّه تدفق إطارات JPEG بطول 4 بايت (BE) إلى المنفذ ${settings.port} عبر adb forward.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Telemetry HUD Overlay
                if (settings.showTelemetryOverlay) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MonoText(if (liveFrameSize != "--") liveFrameSize else settings.resolution, color = accent)
                        MonoText("$liveFps FPS", color = Color.White)
                        MonoText(
                            if (liveBitrateMbps > 0f) "%.1f Mbps".format(liveBitrateMbps) else "${settings.bitrateMbps} Mbps",
                            color = Color(0xFF94A3B8),
                        )
                    }
                }
            }

            // Metrics Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBadge("منفذ العرض", ":${settings.port}", accent, Modifier.weight(1f))
                MetricBadge("آخر لمسة", lastTouchLabel, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricBadge("نمط اللمس", settings.touchMode, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onToggleReceiver,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (serverRunning) MaterialTheme.colorScheme.error else accent,
                        contentColor = if (serverRunning) Color.White else Color.Black,
                    ),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("display_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (serverRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (serverRunning) "إيقاف المستقبل" else "تشغيل المستقبل")
                }

                OutlinedButton(
                    onClick = onSyncConfig,
                    modifier = Modifier.height(52.dp).testTag("display_sync_config"),
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null)
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("مزامنة")
                }

                OutlinedButton(
                    onClick = { onSendTouch(0, 0.5f, 0.5f) },
                    modifier = Modifier.height(52.dp).testTag("display_ping_touch"),
                ) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = "اختبار لمس")
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("منفذ النفق:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MonoText("adb forward tcp:${settings.port} tcp:${settings.port}", color = accent)
                }
            }
        }
    }
}
