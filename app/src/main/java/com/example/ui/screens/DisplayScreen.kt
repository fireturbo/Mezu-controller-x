package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.ConnectionState
import com.example.data.DisplaySettings
import com.example.data.PeripheralType
import com.example.ui.components.MetricBadge
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar
import kotlin.math.abs

// Touch protocol action codes (matched in pc_companion/devices.py)
private const val TOUCH_LEFT_DOWN = 0
private const val TOUCH_LEFT_UP = 1
private const val TOUCH_MOVE = 2
private const val TOUCH_RIGHT_CLICK = 3
private const val TOUCH_DOUBLE_CLICK = 4
private const val TOUCH_SCROLL_V = 5

/**
 * Maps a raw touch position inside the viewport Box to normalized [0..1] coordinates
 * on the actual PC frame image, accounting for ContentScale.Fit letterboxing or ContentScale.Crop.
 */
private fun mapTouchToFrame(
    offset: Offset,
    container: IntSize,
    frameW: Int,
    frameH: Int,
    fillScreen: Boolean,
): Pair<Float, Float>? {
    if (container.width <= 0 || container.height <= 0) return null
    if (frameW <= 0 || frameH <= 0) {
        return (offset.x / container.width).coerceIn(0f, 1f) to
            (offset.y / container.height).coerceIn(0f, 1f)
    }
    val cw = container.width.toFloat()
    val ch = container.height.toFloat()
    val fw = frameW.toFloat()
    val fh = frameH.toFloat()
    val scale = if (fillScreen) maxOf(cw / fw, ch / fh) else minOf(cw / fw, ch / fh)
    val drawnW = fw * scale
    val drawnH = fh * scale
    val left = (cw - drawnW) / 2f
    val top = (ch - drawnH) / 2f
    val nx = (offset.x - left) / drawnW
    val ny = (offset.y - top) / drawnH
    if (!fillScreen && (nx < 0f || nx > 1f || ny < 0f || ny > 1f)) {
        return null // Tapped inside black letterbox margin
    }
    return nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
}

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
    onSyncConfig: (DisplaySettings?) -> Unit,
    onUpdateSettings: ((DisplaySettings) -> Unit)? = null,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = PeripheralType.DISPLAY.accent
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activity = context as? Activity

    var isFullscreen by remember { mutableStateOf(false) }
    var showHudInFullscreen by remember { mutableStateOf(true) }
    var orientationMode by remember(settings.orientation) { mutableStateOf(settings.orientation) }
    var displayMode by remember(settings.displayMode) { mutableStateOf(settings.displayMode) }
    var fillScreen by remember(settings.fillScreen) { mutableStateOf(settings.fillScreen) }
    var touchEnabled by remember { mutableStateOf(true) }
    var lastTouchLabel by remember { mutableStateOf("جاهز") }

    // Exit fullscreen cleanly on system Back before leaving the screen
    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    // Honor keep-screen-on preference while viewing external display
    DisposableEffect(settings.keepScreenOn, isFullscreen) {
        val window = activity?.window
        if (settings.keepScreenOn || isFullscreen) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // True immersive fullscreen (hides system status + navigation bars)
    DisposableEffect(isFullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isFullscreen) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Apply requested Portrait / Landscape / Auto orientation and restore when leaving
    DisposableEffect(orientationMode) {
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = when (orientationMode) {
            "طولي" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "عرضي" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        onDispose {
            activity?.requestedOrientation = previous
        }
    }

    fun persistAndSync(next: DisplaySettings, syncToPc: Boolean = false) {
        onUpdateSettings?.invoke(next)
        if (syncToPc) onSyncConfig(next)
    }

    fun cycleOrientation() {
        val nextMode = when (orientationMode) {
            "تلقائي" -> "عرضي"
            "عرضي" -> "طولي"
            else -> "تلقائي"
        }
        orientationMode = nextMode
        persistAndSync(settings.copy(orientation = nextMode))
    }

    fun toggleDisplayMode() {
        val nextMode = if (displayMode == "إضافية") "انعكاس" else "إضافية"
        displayMode = nextMode
        persistAndSync(settings.copy(displayMode = nextMode), syncToPc = true)
    }

    fun toggleFillScreen() {
        val nextFill = !fillScreen
        fillScreen = nextFill
        persistAndSync(settings.copy(fillScreen = nextFill))
    }

    val currentFrame by rememberUpdatedState(frameBitmap)
    val currentFill by rememberUpdatedState(fillScreen)
    val currentTouchEnabled by rememberUpdatedState(touchEnabled)
    val currentSendTouch by rememberUpdatedState(onSendTouch)

    val viewportModifier = Modifier
        .fillMaxSize()
        .pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            var lastTapTime = 0L
            var lastTapPos = Offset.Zero
            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                if (!currentTouchEnabled) return@awaitEachGesture

                val startPos = firstDown.position
                val downTime = System.currentTimeMillis()
                var moved = false
                var longPressed = false
                var isScrolling = false
                var prevScrollY = startPos.y
                var sentDown = false
                var lastNorm: Pair<Float, Float>? = null

                fun normFor(pos: Offset): Pair<Float, Float>? {
                    val bmp = currentFrame
                    return mapTouchToFrame(pos, size, bmp?.width ?: 0, bmp?.height ?: 0, currentFill)
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            break
                        }

                        // Two-finger vertical drag -> Scroll wheel
                        if (pressed.size >= 2) {
                            val avgY = (pressed[0].position.y + pressed[1].position.y) / 2f
                            if (!isScrolling) {
                                isScrolling = true
                                prevScrollY = avgY
                                if (sentDown) {
                                    lastNorm?.let { currentSendTouch(TOUCH_LEFT_UP, it.first, it.second) }
                                    sentDown = false
                                }
                            } else {
                                val dy = avgY - prevScrollY
                                if (abs(dy) > 10f) {
                                    val delta = (dy / 16f).coerceIn(-45f, 45f)
                                    val encodedY = ((5000f + delta * 100f) / 10000f).coerceIn(0f, 1f)
                                    currentSendTouch(TOUCH_SCROLL_V, 0.5f, encodedY)
                                    prevScrollY = avgY
                                }
                            }
                            pressed.forEach { it.consume() }
                            continue
                        }

                        val change = pressed.first()
                        val dist = (change.position - startPos).getDistance()
                        val elapsed = System.currentTimeMillis() - downTime

                        if (!moved && !isScrolling && dist > touchSlop) {
                            moved = true
                            val n = normFor(startPos)
                            if (n != null) {
                                lastNorm = n
                                currentSendTouch(TOUCH_LEFT_DOWN, n.first, n.second)
                                sentDown = true
                            }
                        }

                        if (!moved && !isScrolling && !longPressed && elapsed >= 550L) {
                            longPressed = true
                            val n = normFor(startPos)
                            if (n != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                lastTouchLabel = "ضغطة يمين"
                                currentSendTouch(TOUCH_RIGHT_CLICK, n.first, n.second)
                            }
                        }

                        if (moved && !isScrolling) {
                            val n = normFor(change.position)
                            if (n != null) {
                                lastNorm = n
                                lastTouchLabel = "سحب"
                                currentSendTouch(TOUCH_MOVE, n.first, n.second)
                            }
                            change.consume()
                        }
                    }

                    // Pointer released
                    if (isScrolling) {
                        lastTouchLabel = "تمرير"
                    } else if (sentDown) {
                        val n = lastNorm ?: (0f to 0f)
                        currentSendTouch(TOUCH_LEFT_UP, n.first, n.second)
                    } else if (!moved && !longPressed) {
                        val n = normFor(startPos)
                        if (n != null) {
                            val now = System.currentTimeMillis()
                            val isDoubleTap = (now - lastTapTime) < 320L && (startPos - lastTapPos).getDistance() < 64f
                            if (isDoubleTap) {
                                lastTapTime = 0L
                                lastTouchLabel = "نقرتان"
                                currentSendTouch(TOUCH_DOUBLE_CLICK, n.first, n.second)
                            } else {
                                lastTapTime = now
                                lastTapPos = startPos
                                lastTouchLabel = "لمسة"
                                currentSendTouch(TOUCH_LEFT_DOWN, n.first, n.second)
                                currentSendTouch(TOUCH_LEFT_UP, n.first, n.second)
                            }
                        }
                    }
                } finally {
                    if (sentDown) {
                        val n = lastNorm ?: (0f to 0f)
                        currentSendTouch(TOUCH_LEFT_UP, n.first, n.second)
                    }
                }
            }
        }

    val orientationIcon = when (orientationMode) {
        "طولي" -> Icons.Rounded.ScreenLockPortrait
        "عرضي" -> Icons.Rounded.StayCurrentLandscape
        else -> Icons.Rounded.ScreenRotation
    }

    if (isFullscreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            Box(
                modifier = viewportModifier.testTag("display_viewport"),
                contentAlignment = Alignment.Center,
            ) {
                DisplayViewportContent(
                    frameBitmap = frameBitmap,
                    serverRunning = serverRunning,
                    accent = accent,
                    port = settings.port,
                    fillScreen = fillScreen,
                )
            }

            // Minimal floating corner toggle to show/hide controls bar
            AnimatedVisibility(
                visible = showHudInFullscreen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xCC0B0E14),
                    modifier = Modifier.border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { isFullscreen = false },
                            modifier = Modifier.testTag("display_exit_fullscreen"),
                        ) {
                            Icon(Icons.Rounded.FullscreenExit, contentDescription = "خروج من ملء الشاشة", tint = Color.White)
                        }
                        IconButton(
                            onClick = ::cycleOrientation,
                            modifier = Modifier.testTag("display_rotate_button"),
                        ) {
                            Icon(orientationIcon, contentDescription = "الاتجاه: $orientationMode", tint = accent)
                        }
                        IconButton(
                            onClick = ::toggleFillScreen,
                            modifier = Modifier.testTag("display_scale_button"),
                        ) {
                            Icon(
                                if (fillScreen) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio,
                                contentDescription = if (fillScreen) "احتواء كامل" else "ملء الشاشة بالكامل",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { touchEnabled = !touchEnabled },
                            modifier = Modifier.testTag("display_touch_toggle"),
                        ) {
                            Icon(
                                Icons.Rounded.TouchApp,
                                contentDescription = if (touchEnabled) "إيقاف اللمس" else "تفعيل اللمس",
                                tint = if (touchEnabled) accent else Color(0xFF64748B),
                            )
                        }
                        IconButton(
                            onClick = ::toggleDisplayMode,
                            modifier = Modifier.testTag("display_mode_toggle"),
                        ) {
                            Icon(
                                Icons.Rounded.DesktopWindows,
                                contentDescription = "الوضع: $displayMode",
                                tint = if (displayMode == "إضافية") Color(0xFF10E88A) else Color.White,
                            )
                        }
                        IconButton(
                            onClick = { showHudInFullscreen = false },
                            modifier = Modifier.testTag("display_hide_hud"),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = "إخفاء الشريط", tint = Color(0xFF9AA8BF))
                        }
                    }
                }
            }

            if (!showHudInFullscreen) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x990B0E14),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                ) {
                    IconButton(
                        onClick = { showHudInFullscreen = true },
                        modifier = Modifier.testTag("display_show_hud"),
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = "إظهار عناصر التحكم", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "شاشة خارجية عبر USB",
            accent = accent,
            connectionState = connectionState,
            onBack = onBack,
            onOpenSettings = onOpenSettings,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Quick control strip: Fullscreen, Orientation, Mirror/Extended, Fill/Fit, Touch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = false,
                    onClick = {
                        isFullscreen = true
                        showHudInFullscreen = true
                    },
                    label = { Text("ملء الشاشة") },
                    leadingIcon = { Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("display_fullscreen_button"),
                )
                FilterChip(
                    selected = orientationMode != "تلقائي",
                    onClick = ::cycleOrientation,
                    label = { Text(orientationMode) },
                    leadingIcon = { Icon(orientationIcon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("display_orientation_chip"),
                )
                FilterChip(
                    selected = displayMode == "إضافية",
                    onClick = ::toggleDisplayMode,
                    label = { Text(if (displayMode == "إضافية") "شاشة إضافية" else "انعكاس") },
                    leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("display_mode_chip"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = touchEnabled,
                    onClick = { touchEnabled = !touchEnabled },
                    label = { Text(if (touchEnabled) "التاتش مفعّل" else "عرض فقط") },
                    leadingIcon = { Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("display_touch_chip"),
                )
                FilterChip(
                    selected = fillScreen,
                    onClick = ::toggleFillScreen,
                    label = { Text(if (fillScreen) "ملء الشاشة" else "احتواء كامل") },
                    leadingIcon = {
                        Icon(
                            if (fillScreen) Icons.Rounded.FitScreen else Icons.Rounded.AspectRatio,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier.testTag("display_scale_chip"),
                )
            }

            // Monitor Viewport with accurate Touch-to-PC Passthrough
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
                    .then(viewportModifier)
                    .testTag("display_viewport"),
                contentAlignment = Alignment.Center,
            ) {
                DisplayViewportContent(
                    frameBitmap = frameBitmap,
                    serverRunning = serverRunning,
                    accent = accent,
                    port = settings.port,
                    fillScreen = fillScreen,
                )
            }

            // Metrics Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBadge(
                    "الحالة",
                    when {
                        liveFps > 0 -> "يعرض الآن"
                        serverRunning -> "بانتظار البث"
                        else -> "متوقف"
                    },
                    accent,
                    Modifier.weight(1f),
                )
                MetricBadge("آخر تفاعل", lastTouchLabel, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricBadge(
                    "الوضع",
                    if (displayMode == "إضافية") "شاشة إضافية" else "انعكاس",
                    MaterialTheme.colorScheme.secondary,
                    Modifier.weight(1f),
                )
            }

            // Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    onClick = { onSyncConfig(settings.copy(displayMode = displayMode)) },
                    modifier = Modifier.height(52.dp).testTag("display_sync_config"),
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null)
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("مزامنة")
                }

                OutlinedButton(
                    onClick = {
                        onSendTouch(TOUCH_LEFT_DOWN, 0.5f, 0.5f)
                        onSendTouch(TOUCH_LEFT_UP, 0.5f, 0.5f)
                        lastTouchLabel = "اختبار لمس"
                    },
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (displayMode == "إضافية") "شاشة إضافية:" else "إيماءات:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (displayMode == "إضافية") "وضع الشاشة الإضافية مفعّل"
                        else "نقرة / مطوّلة يمين / إصبعان تمرير",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun DisplayViewportContent(
    frameBitmap: Bitmap?,
    serverRunning: Boolean,
    accent: Color,
    port: Int,
    fillScreen: Boolean,
) {
    if (frameBitmap != null) {
        Image(
            bitmap = frameBitmap.asImageBitmap(),
            contentDescription = "بث شاشة الكمبيوتر عبر USB",
            modifier = Modifier.fillMaxSize(),
            contentScale = if (fillScreen) ContentScale.Crop else ContentScale.Fit,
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
                text = "اضغط «تشغيل المستقبل» ثم شغّل بث الشاشة على الكمبيوتر. يدعم العرض الكامل، الوضع الطولي والعرضي، واللمس الكامل (نقر، سحب، ضغطة مطوّلة يمين، وتمرير بإصبعين).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
