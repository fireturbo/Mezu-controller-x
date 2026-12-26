package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ConnectionState
import com.example.data.PeripheralType
import com.example.data.PlayStationSettings
import com.example.ui.components.AnalogStickControl
import com.example.ui.components.MonoText
import com.example.ui.theme.PsCircle
import com.example.ui.theme.PsCross
import com.example.ui.theme.PsSquare
import com.example.ui.theme.PsTriangle
import com.example.usb.GyroMotionEngine

/**
 * Full-screen landscape DualSense / DualShock 4 controller with authentic symmetric layout:
 * - Upper-left: 4-way D-Pad   |   Upper-right: Triangle / Circle / Cross / Square
 * - Lower-inner: L3 & R3 symmetric analog sticks
 * - Center: CREATE / Touchpad (with glowing Lightbar side strips) / OPTIONS / PS button
 * - Top edges: Analog L2/R2 triggers stacked above L1/R1 bumpers
 */
private const val GYRO_OWNER_PS = "playstation_screen"

@Composable
fun PlayStationScreen(
    settings: PlayStationSettings,
    connectionState: ConnectionState,
    gyroEngine: GyroMotionEngine,
    onSendPlayStation: (
        buttonsMask: Int,
        dpadHat: Int,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        l2: Float,
        r2: Float,
        gyroX: Float,
        gyroY: Float,
        touchActive: Boolean,
        touchX: Float,
        touchY: Float,
    ) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkinChanged: ((String) -> Unit)? = null,
    onGyroChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lightbarColor = remember(settings.lightbarHex) {
        runCatching { Color(android.graphics.Color.parseColor(settings.lightbarHex)) }
            .getOrDefault(PeripheralType.PLAYSTATION.accent)
    }

    // Lock to sensor landscape so users can hold the phone sideways in either direction
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = previous
        }
    }

    var buttonsMask by remember { mutableIntStateOf(0) }
    var dpadHat by remember { mutableIntStateOf(8) } // 8 = neutral
    var lx by remember { mutableFloatStateOf(0f) }
    var ly by remember { mutableFloatStateOf(0f) }
    var rx by remember { mutableFloatStateOf(0f) }
    var ry by remember { mutableFloatStateOf(0f) }
    var l2 by remember { mutableFloatStateOf(0f) }
    var r2 by remember { mutableFloatStateOf(0f) }
    var gyroX by remember { mutableFloatStateOf(0f) }
    var gyroY by remember { mutableFloatStateOf(0f) }
    var touchActive by remember { mutableStateOf(false) }
    var touchX by remember { mutableFloatStateOf(0.5f) }
    var touchY by remember { mutableFloatStateOf(0.5f) }
    var gyroEnabled by remember { mutableStateOf(settings.gyroAimEnabled) }
    var useWhiteSkin by remember(settings.visualSkin) { mutableStateOf(settings.visualSkin == "DualSense الأبيض") }

    LaunchedEffect(settings.gyroAimEnabled) {
        gyroEnabled = settings.gyroAimEnabled
        if (!settings.gyroAimEnabled) {
            gyroEngine.stop(GYRO_OWNER_PS)
            gyroX = 0f
            gyroY = 0f
        }
    }

    fun toggleSkin() {
        val next = !useWhiteSkin
        useWhiteSkin = next
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSkinChanged?.invoke(if (next) "DualSense الأبيض" else "الاحترافي")
    }

    fun dispatch() {
        val effLy = if (settings.invertY) -ly else ly
        val effRy = if (settings.invertY) -ry else ry
        onSendPlayStation(buttonsMask, dpadHat, lx, effLy, rx, effRy, l2, r2, gyroX, gyroY, touchActive, touchX, touchY)
    }

    fun toggleGyro() {
        if (!gyroEngine.isAvailable) return
        val next = !gyroEnabled
        gyroEnabled = next
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!next) {
            gyroEngine.stop(GYRO_OWNER_PS)
            gyroX = 0f
            gyroY = 0f
            dispatch()
        }
        onGyroChanged?.invoke(next)
    }

    val currentDispatch by rememberUpdatedState(::dispatch)

    fun setBit(bit: Int, down: Boolean) {
        if (down) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        buttonsMask = if (down) buttonsMask or bit else buttonsMask and bit.inv()
        dispatch()
    }

    fun setDpad(hat: Int, down: Boolean) {
        if (down) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        dpadHat = if (down) hat else 8
        dispatch()
    }

    DisposableEffect(gyroEnabled, gyroEngine) {
        if (gyroEnabled && gyroEngine.isAvailable) {
            gyroEngine.start(GYRO_OWNER_PS) { x, y, _ ->
                gyroX = x
                gyroY = y
                currentDispatch()
            }
        } else {
            gyroEngine.stop(GYRO_OWNER_PS)
            gyroX = 0f
            gyroY = 0f
        }
        onDispose {
            gyroEngine.stop(GYRO_OWNER_PS)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (useWhiteSkin) {
            DualSenseWhiteSkin(
                lightbarColor = lightbarColor,
                lightbarBrightness = settings.lightbarBrightness,
                deadzone = settings.innerDeadzone,
                connectionState = connectionState,
                buttonsMask = buttonsMask,
                dpadHat = dpadHat,
                lx = lx,
                ly = ly,
                rx = rx,
                ry = ry,
                l2 = l2,
                r2 = r2,
                touchActive = touchActive,
                touchX = touchX,
                touchY = touchY,
                gyroEnabled = gyroEnabled,
                onToggleGyro = ::toggleGyro,
                onSetBit = ::setBit,
                onSetDpad = ::setDpad,
                onMoveLeftStick = { x, y -> lx = x; ly = y; dispatch() },
                onMoveRightStick = { x, y -> rx = x; ry = y; dispatch() },
                onSetL2 = { value -> l2 = (value * settings.triggerSensitivity).coerceIn(0f, 1f); dispatch() },
                onSetR2 = { value -> r2 = (value * settings.triggerSensitivity).coerceIn(0f, 1f); dispatch() },
                onTouchPad = { active, x, y ->
                    touchActive = active
                    touchX = x
                    touchY = y
                    dispatch()
                },
                onSwitchSkin = ::toggleSkin,
                onBack = {
                    gyroEngine.stop(GYRO_OWNER_PS)
                    onBack()
                },
                onOpenSettings = {
                    gyroEngine.stop(GYRO_OWNER_PS)
                    onOpenSettings()
                },
                modifier = modifier,
            )
            return@CompositionLocalProvider
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0A0E16), Color(0xFF121A28), Color(0xFF090C12))
                    )
                ),
        ) {
            val compactH = maxHeight < 390.dp
            val stickSize: Dp = if (compactH) 104.dp else 124.dp
            val dpadSize: Dp = if (compactH) 42.dp else 48.dp
            val faceSize: Dp = if (compactH) 44.dp else 50.dp

            // Subtle DualSense ergonomic body silhouette behind controls
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val outline = Path().apply {
                    moveTo(w * 0.14f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.16f)
                    quadraticTo(w * 0.98f, h * 0.25f, w * 0.96f, h * 0.86f)
                    quadraticTo(w * 0.90f, h * 0.98f, w * 0.78f, h * 0.88f)
                    lineTo(w * 0.68f, h * 0.78f)
                    lineTo(w * 0.32f, h * 0.78f)
                    lineTo(w * 0.22f, h * 0.88f)
                    quadraticTo(w * 0.10f, h * 0.98f, w * 0.04f, h * 0.86f)
                    quadraticTo(w * 0.02f, h * 0.25f, w * 0.14f, h * 0.16f)
                    close()
                }
                drawPath(outline, color = Color(0xFF151E2E).copy(alpha = 0.62f))
                drawPath(outline, color = lightbarColor.copy(alpha = 0.22f), style = Stroke(width = 3f))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                // Slim Top Shoulder & Utility Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Left Shoulder Pair: L2 + L1
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AnalogTriggerPad(
                            label = "L2",
                            value = l2,
                            accent = lightbarColor,
                            modifier = Modifier.weight(1.25f).height(48.dp).testTag("ps_l2_slider"),
                            onValue = { l2 = (it * settings.triggerSensitivity).coerceIn(0f, 1f); dispatch() },
                        )
                        HoldShoulderButton(
                            label = "L1",
                            active = (buttonsMask and (1 shl 4)) != 0,
                            accent = lightbarColor,
                            modifier = Modifier.weight(0.95f).height(48.dp).testTag("ps_l1"),
                            onChange = { setBit(1 shl 4, it) },
                        )
                    }

                    // Minimal Center Utility Strip
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF0E1420).copy(alpha = 0.88f))
                            .border(1.dp, lightbarColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { gyroEngine.stop(GYRO_OWNER_PS); onBack() }, modifier = Modifier.testTag("header_back_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        MonoText(
                            text = "${settings.usbProfile.uppercase()} • ${connectionState.labelAr}",
                            color = lightbarColor,
                        )
                        if (gyroEngine.isAvailable) {
                            IconButton(onClick = ::toggleGyro, modifier = Modifier.testTag("ps_gyro_toggle")) {
                                Icon(
                                    Icons.Rounded.ScreenRotation,
                                    contentDescription = if (gyroEnabled) "إيقاف الجيروسكوب" else "تشغيل الجيروسكوب",
                                    tint = if (gyroEnabled) lightbarColor else Color(0xFF64748B),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        IconButton(onClick = ::toggleSkin, modifier = Modifier.testTag("ps_switch_skin_button")) {
                            Icon(Icons.Rounded.Palette, contentDescription = "تغيير شكل الذراع إلى DualSense الأبيض", tint = lightbarColor, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { gyroEngine.stop(GYRO_OWNER_PS); onOpenSettings() }, modifier = Modifier.testTag("open_device_settings_button")) {
                            Icon(Icons.Rounded.Tune, contentDescription = "إعدادات", tint = lightbarColor, modifier = Modifier.size(18.dp))
                        }
                    }

                    // Right Shoulder Pair: R1 + R2
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HoldShoulderButton(
                            label = "R1",
                            active = (buttonsMask and (1 shl 5)) != 0,
                            accent = lightbarColor,
                            modifier = Modifier.weight(0.95f).height(48.dp).testTag("ps_r1"),
                            onChange = { setBit(1 shl 5, it) },
                        )
                        AnalogTriggerPad(
                            label = "R2",
                            value = r2,
                            accent = lightbarColor,
                            modifier = Modifier.weight(1.25f).height(48.dp).testTag("ps_r2_slider"),
                            onValue = { r2 = (it * settings.triggerSensitivity).coerceIn(0f, 1f); dispatch() },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Main DualSense Landscape Body
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // LEFT WING: D-Pad (upper-left) + L3 Analog Stick (lower-inner)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        // Authentic DualSense D-Pad at upper-left
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 8.dp, top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            HoldDPadCap("▲", dpadHat == 0, lightbarColor, dpadSize) { setDpad(0, it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                HoldDPadCap("◄", dpadHat == 6, lightbarColor, dpadSize) { setDpad(6, it) }
                                Box(modifier = Modifier.size(dpadSize * 0.65f))
                                HoldDPadCap("►", dpadHat == 2, lightbarColor, dpadSize) { setDpad(2, it) }
                            }
                            HoldDPadCap("▼", dpadHat == 4, lightbarColor, dpadSize) { setDpad(4, it) }
                        }

                        // Symmetric L3 Stick at bottom-inner + L3 click button
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 6.dp, bottom = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            AnalogStickControl(
                                label = "L3",
                                accent = lightbarColor,
                                deadzone = settings.innerDeadzone,
                                size = stickSize,
                                onMove = { x, y -> lx = x; ly = y; dispatch() },
                            )
                            SmallHoldPill("L3 CLK", (buttonsMask and (1 shl 10)) != 0, lightbarColor, "ps_l3_clk") { setBit(1 shl 10, it) }
                        }
                    }

                    // CENTER CONSOLE: CREATE + Touchpad with Lightbar + OPTIONS + PS Button
                    Column(
                        modifier = Modifier
                            .width(230.dp)
                            .fillMaxHeight()
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            SmallHoldPill("CREATE", (buttonsMask and (1 shl 8)) != 0, lightbarColor, "ps_create") { setBit(1 shl 8, it) }
                            SmallHoldPill("OPT", (buttonsMask and (1 shl 9)) != 0, lightbarColor, "ps_options") { setBit(1 shl 9, it) }
                        }

                        // DualSense Touchpad with Side Lightbar Strips
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (compactH) 88.dp else 112.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0E1522))
                                .border(
                                    width = if (touchActive) 2.dp else 1.dp,
                                    color = if (touchActive) lightbarColor else Color(0xFF2B3A52),
                                    shape = RoundedCornerShape(18.dp),
                                )
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { touchActive = true },
                                        onDragEnd = { touchActive = false; dispatch() },
                                        onDragCancel = { touchActive = false; dispatch() },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            touchX = (change.position.x / size.width).coerceIn(0f, 1f)
                                            touchY = (change.position.y / size.height).coerceIn(0f, 1f)
                                            dispatch()
                                        },
                                    )
                                }
                                .testTag("ps_touchpad"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val glow = lightbarColor.copy(alpha = settings.lightbarBrightness)
                                drawRoundRect(
                                    color = glow,
                                    topLeft = Offset(0f, 8f),
                                    size = Size(6f, size.height - 16f),
                                    cornerRadius = CornerRadius(4f, 4f),
                                )
                                drawRoundRect(
                                    color = glow,
                                    topLeft = Offset(size.width - 6f, 8f),
                                    size = Size(6f, size.height - 16f),
                                    cornerRadius = CornerRadius(4f, 4f),
                                )
                                if (touchActive) {
                                    drawCircle(
                                        color = glow.copy(alpha = 0.35f),
                                        radius = 28f,
                                        center = Offset(touchX * size.width, touchY * size.height),
                                    )
                                    drawCircle(color = glow, radius = 7f, center = Offset(touchX * size.width, touchY * size.height))
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                MonoText("TOUCHPAD", color = lightbarColor.copy(alpha = 0.7f))
                                if (touchActive) {
                                    MonoText("${(touchX * 100).toInt()}%, ${(touchY * 100).toInt()}%", color = Color.White)
                                }
                            }
                        }

                        // PS Home Button + Telemetry line
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(bottom = 8.dp),
                        ) {
                            val psActive = (buttonsMask and (1 shl 12)) != 0
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(if (psActive) lightbarColor.copy(alpha = 0.3f) else Color(0xFF151E2E))
                                    .border(2.dp, lightbarColor, CircleShape)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onPress = {
                                                setBit(1 shl 12, true)
                                                tryAwaitRelease()
                                                setBit(1 shl 12, false)
                                            }
                                        )
                                    }
                                    .testTag("ps_home_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("PS", fontWeight = FontWeight.Bold, color = lightbarColor, fontSize = 15.sp)
                            }
                            MonoText(
                                text = "G %.1f,%.1f • ${settings.pollingRateHz}Hz".format(gyroX, gyroY),
                                color = Color(0xFF64748B),
                            )
                        }
                    }

                    // RIGHT WING: Face Symbols Diamond (upper-right) + R3 Analog Stick (lower-inner)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 8.dp, top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            HoldPsSymbol("△", PsTriangle, (buttonsMask and (1 shl 3)) != 0, faceSize, "ps_triangle") { setBit(1 shl 3, it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                HoldPsSymbol("□", PsSquare, (buttonsMask and (1 shl 2)) != 0, faceSize, "ps_square") { setBit(1 shl 2, it) }
                                Box(modifier = Modifier.size(faceSize * 0.65f))
                                HoldPsSymbol("○", PsCircle, (buttonsMask and (1 shl 1)) != 0, faceSize, "ps_circle") { setBit(1 shl 1, it) }
                            }
                            HoldPsSymbol("✕", PsCross, (buttonsMask and (1 shl 0)) != 0, faceSize, "ps_cross") { setBit(1 shl 0, it) }
                        }

                        // Symmetric R3 Stick at bottom-inner + R3 click button
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 6.dp, bottom = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            AnalogStickControl(
                                label = "R3",
                                accent = lightbarColor,
                                deadzone = settings.innerDeadzone,
                                size = stickSize,
                                onMove = { x, y -> rx = x; ry = y; dispatch() },
                            )
                            SmallHoldPill("R3 CLK", (buttonsMask and (1 shl 11)) != 0, lightbarColor, "ps_r3_clk") { setBit(1 shl 11, it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HoldShoulderButton(
    label: String,
    active: Boolean,
    accent: Color,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) accent.copy(alpha = 0.35f) else Color(0xFF1A2436),
        modifier = modifier
            .border(1.5.dp, if (active) accent else accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    }
                )
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        }
    }
}

@Composable
internal fun AnalogTriggerPad(
    label: String,
    value: Float,
    accent: Color,
    onValue: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF141C2B))
            .border(1.5.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        onValue((offset.x / size.width).coerceIn(0.25f, 1f))
                        tryAwaitRelease()
                        onValue(0f)
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { onValue(0f) },
                    onDragCancel = { onValue(0f) },
                    onDrag = { change, _ ->
                        change.consume()
                        onValue((change.position.x / size.width).coerceIn(0f, 1f))
                    },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(value.coerceIn(0f, 1f))
                .background(accent.copy(alpha = 0.42f)),
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun HoldDPadCap(
    symbol: String,
    active: Boolean,
    accent: Color,
    sizeDp: Dp,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) accent.copy(alpha = 0.36f) else Color(0xFF182233))
            .border(1.2.dp, if (active) accent else Color(0xFF334155), RoundedCornerShape(11.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    }
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, fontSize = 17.sp, color = if (active) Color.White else accent)
    }
}

@Composable
private fun HoldPsSymbol(
    symbol: String,
    color: Color,
    active: Boolean,
    sizeDp: Dp,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(if (active) color.copy(alpha = 0.38f) else color.copy(alpha = 0.12f))
            .border(2.dp, color, CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    }
                )
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun SmallHoldPill(
    label: String,
    active: Boolean,
    accent: Color,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .width(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.32f) else Color(0xFF182233))
            .border(1.dp, if (active) accent else Color(0xFF334155), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    }
                )
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(label, color = if (active) Color.White else Color(0xFFCBD5E1))
    }
}
