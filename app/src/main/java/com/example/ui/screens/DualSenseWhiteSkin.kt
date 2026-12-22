package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ConnectionState
import com.example.ui.components.MonoText
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Exact Jetpack Compose vector replica of the user's 800×560 White/Black PS5 DualSense SVG
 * with real multi-touch interactive hitboxes mapped directly to every single control:
 * L1/L2, R1/R2, Create, Options, Touchpad, Speaker/Mute(Gyro), PS, D-Pad (4-way),
 * Face symbols (△ ○ ✕ □), and symmetric L3/R3 analog sticks (with press-click).
 */
@Composable
fun DualSenseWhiteSkin(
    lightbarColor: Color,
    lightbarBrightness: Float,
    deadzone: Float,
    connectionState: ConnectionState,
    buttonsMask: Int,
    dpadHat: Int,
    lx: Float,
    ly: Float,
    rx: Float,
    ry: Float,
    l2: Float,
    r2: Float,
    touchActive: Boolean,
    touchX: Float,
    touchY: Float,
    gyroEnabled: Boolean,
    onToggleGyro: () -> Unit,
    onSetBit: (Int, Boolean) -> Unit,
    onSetDpad: (Int, Boolean) -> Unit,
    onMoveLeftStick: (Float, Float) -> Unit,
    onMoveRightStick: (Float, Float) -> Unit,
    onSetL2: (Float) -> Unit,
    onSetR2: (Float) -> Unit,
    onTouchPad: (active: Boolean, x: Float, y: Float) -> Unit,
    onSwitchSkin: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFF3F6FA), Color(0xFFE7ECF4))
                )
            ),
    ) {
        val availWpx = with(density) { maxWidth.toPx() }
        val availHpx = with(density) { maxHeight.toPx() }
        // Uniform scale fitting the 800×560 SVG cleanly with tight edges so controller is large in landscape
        val scaleFactor = minOf(availWpx / 700f, availHpx / 485f)
        val drawW = 800f * scaleFactor
        val drawH = 560f * scaleFactor
        val originX = (availWpx - drawW) / 2f
        val originY = (availHpx - drawH) / 2f - 4f * scaleFactor

        fun sx(v: Float) = originX + v * scaleFactor
        fun sy(v: Float) = originY + v * scaleFactor
        fun sd(v: Float) = with(density) { (v * scaleFactor).toDp() }

        // Track live knob displacement for rendering smooth thumb cap offset
        val leftStickX = lx * 14f
        val leftStickY = ly * 14f
        val rightStickX = rx * 14f
        val rightStickY = ry * 14f

        // 1) Render exact White DualSense SVG artwork via Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            withTransform({
                translate(left = originX, top = originY)
                scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero)
            }) {
                // Soft ground shadow (ellipse cx=400 cy=482 rx=225 ry=18)
                drawOval(
                    color = Color.Black.copy(alpha = 0.14f),
                    topLeft = Offset(175f, 464f),
                    size = Size(450f, 36f),
                )

                // Left & right halves (exact mirrored SVG symmetry about x=400)
                drawDualSenseHalf(
                    lightbarColor = lightbarColor,
                    lightbarBrightness = lightbarBrightness,
                    triggerFill = l2,
                    bumperActive = (buttonsMask and (1 shl 4)) != 0,
                    stickOffsetX = leftStickX,
                    stickOffsetY = leftStickY,
                    stickClickActive = (buttonsMask and (1 shl 10)) != 0,
                )
                withTransform({
                    translate(left = 800f, top = 0f)
                    scale(scaleX = -1f, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    drawDualSenseHalf(
                        lightbarColor = lightbarColor,
                        lightbarBrightness = lightbarBrightness,
                        triggerFill = r2,
                        bumperActive = (buttonsMask and (1 shl 5)) != 0,
                        stickOffsetX = -rightStickX,
                        stickOffsetY = rightStickY,
                        stickClickActive = (buttonsMask and (1 shl 11)) != 0,
                    )
                }

                // ====== Center Touchpad ======
                val touchpad = Path().apply {
                    moveTo(298f, 84f)
                    cubicTo(342f, 80f, 458f, 80f, 502f, 84f)
                    cubicTo(512f, 85f, 516f, 94f, 514f, 108f)
                    lineTo(506f, 182f)
                    cubicTo(504f, 196f, 492f, 204f, 476f, 204f)
                    lineTo(324f, 204f)
                    cubicTo(308f, 204f, 296f, 196f, 294f, 182f)
                    lineTo(286f, 108f)
                    cubicTo(284f, 94f, 288f, 85f, 298f, 84f)
                    close()
                }
                drawPath(
                    touchpad,
                    brush = Brush.verticalGradient(
                        0f to Color.White,
                        0.6f to Color(0xFFF0F3F8),
                        1f to Color(0xFFDDE3EC),
                        startY = 80f,
                        endY = 204f,
                    ),
                )
                drawPath(
                    touchpad,
                    color = if (touchActive) lightbarColor else Color(0xFFC0C8D6),
                    style = Stroke(width = if (touchActive) 3f else 2f),
                )
                // Top gloss line
                val gloss = Path().apply {
                    moveTo(302f, 88f)
                    cubicTo(344f, 84f, 456f, 84f, 498f, 88f)
                }
                drawPath(gloss, color = Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.5f, cap = StrokeCap.Round))

                if (touchActive) {
                    val tx = 290f + touchX * 220f
                    val ty = 86f + touchY * 116f
                    drawCircle(lightbarColor.copy(alpha = 0.28f), radius = 16f, center = Offset(tx, ty))
                    drawCircle(lightbarColor, radius = 5f, center = Offset(tx, ty))
                }

                // ====== Speaker Grille (3×5 holes) ======
                val grilleColor = Color(0xFF3A404C).copy(alpha = 0.85f)
                for (rowY in listOf(218f, 225f, 232f)) {
                    for (colX in listOf(380f, 390f, 400f, 410f, 420f)) {
                        drawCircle(grilleColor, radius = 1.6f, center = Offset(colX, rowY))
                    }
                }

                // ====== Mute Button (amber glow when Gyro disabled/muted) ======
                val muteGlow = !gyroEnabled
                drawRoundRect(
                    color = if (muteGlow) Color(0xFFFFB020) else Color(0xFF2C313B),
                    topLeft = Offset(388f, 256f),
                    size = Size(24f, 5f),
                    cornerRadius = CornerRadius(2.5f, 2.5f),
                )
                drawRoundRect(
                    color = Color(0xFF0D0F13),
                    topLeft = Offset(388f, 256f),
                    size = Size(24f, 5f),
                    cornerRadius = CornerRadius(2.5f, 2.5f),
                    style = Stroke(width = 1f),
                )

                // ====== PS Button Bar ======
                val psActive = (buttonsMask and (1 shl 12)) != 0
                drawRoundRect(
                    color = if (psActive) lightbarColor else Color(0xFF20242C),
                    topLeft = Offset(385f, 306f),
                    size = Size(30f, 6f),
                    cornerRadius = CornerRadius(3f, 3f),
                )
                drawLine(
                    color = if (psActive) Color.White else Color(0xFF555E6E),
                    start = Offset(394f, 309f),
                    end = Offset(406f, 309f),
                    strokeWidth = 1.6f,
                    cap = StrokeCap.Round,
                )

                // ====== Create (left -12°) & Options (right +12°) ======
                drawSmallAngledPill(264f, 134f, -12f, (buttonsMask and (1 shl 8)) != 0, lightbarColor)
                drawSmallAngledPill(536f, 134f, 12f, (buttonsMask and (1 shl 9)) != 0, lightbarColor)

                // ====== Sculpted D-Pad (center 226, 206) ======
                drawDualSenseDPad(226f, 206f, dpadHat, lightbarColor)

                // ====== Face Buttons (center 574, 206) ======
                drawDualSenseFaceButtons(574f, 206f, buttonsMask, lightbarColor)
            }
        }

        // 2) Exact Interactive Multi-Touch Hitboxes Mapped to SVG Coordinates

        // Left Shoulder L2 / L1
        HoldBox(sx(180f), sy(32f), sd(106f), sd(42f), "ps_l2_slider") {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onSetL2(1f)
                            tryAwaitRelease()
                            onSetL2(0f)
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onSetL2(0f) },
                            onDragCancel = { onSetL2(0f) },
                            onDrag = { change, _ ->
                                change.consume()
                                onSetL2((change.position.x / size.width).coerceIn(0f, 1f))
                            },
                        )
                    }
            )
        }
        HoldBox(sx(180f), sy(74f), sd(106f), sd(34f), "ps_l1") {
            PressReleaseSurface(onChange = { onSetBit(1 shl 4, it) })
        }

        // Right Shoulder R2 / R1
        HoldBox(sx(514f), sy(32f), sd(106f), sd(42f), "ps_r2_slider") {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onSetR2(1f)
                            tryAwaitRelease()
                            onSetR2(0f)
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onSetR2(0f) },
                            onDragCancel = { onSetR2(0f) },
                            onDrag = { change, _ ->
                                change.consume()
                                onSetR2((change.position.x / size.width).coerceIn(0f, 1f))
                            },
                        )
                    }
            )
        }
        HoldBox(sx(514f), sy(74f), sd(106f), sd(34f), "ps_r1") {
            PressReleaseSurface(onChange = { onSetBit(1 shl 5, it) })
        }

        // Create & Options pills
        HoldBox(sx(242f), sy(110f), sd(44f), sd(48f), "ps_create") {
            PressReleaseSurface(onChange = { onSetBit(1 shl 8, it) })
        }
        HoldBox(sx(514f), sy(110f), sd(44f), sd(48f), "ps_options") {
            PressReleaseSurface(onChange = { onSetBit(1 shl 9, it) })
        }

        // Central Touchpad
        HoldBox(sx(286f), sy(82f), sd(228f), sd(122f), "ps_touchpad") {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { p ->
                                onTouchPad(true, (p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                            },
                            onDragEnd = { onTouchPad(false, 0.5f, 0.5f) },
                            onDragCancel = { onTouchPad(false, 0.5f, 0.5f) },
                            onDrag = { change, _ ->
                                change.consume()
                                onTouchPad(true, (change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                            },
                        )
                    }
            )
        }

        // Mute Button (toggles Gyro Aiming!)
        HoldBox(sx(372f), sy(242f), sd(56f), sd(32f), "ps_mute_gyro") {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures(onTap = { onToggleGyro() })
                }
            )
        }

        // PS Home Button
        HoldBox(sx(370f), sy(290f), sd(60f), sd(38f), "ps_home_button") {
            PressReleaseSurface(onChange = { onSetBit(1 shl 12, it) })
        }

        // D-Pad 4 directional hitboxes (center 226, 206)
        HoldBox(sx(206f), sy(164f), sd(40f), sd(40f), "ps_dpad_up") { PressReleaseSurface { onSetDpad(0, it) } }
        HoldBox(sx(206f), sy(208f), sd(40f), sd(40f), "ps_dpad_down") { PressReleaseSurface { onSetDpad(4, it) } }
        HoldBox(sx(182f), sy(186f), sd(40f), sd(40f), "ps_dpad_left") { PressReleaseSurface { onSetDpad(6, it) } }
        HoldBox(sx(230f), sy(186f), sd(40f), sd(40f), "ps_dpad_right") { PressReleaseSurface { onSetDpad(2, it) } }

        // Face Symbols △ ○ ✕ □ (center 574, 206)
        HoldBox(sx(554f), sy(160f), sd(40f), sd(40f), "ps_triangle") { PressReleaseSurface { onSetBit(1 shl 3, it) } }
        HoldBox(sx(580f), sy(186f), sd(40f), sd(40f), "ps_circle") { PressReleaseSurface { onSetBit(1 shl 1, it) } }
        HoldBox(sx(554f), sy(212f), sd(40f), sd(40f), "ps_cross") { PressReleaseSurface { onSetBit(1 shl 0, it) } }
        HoldBox(sx(528f), sy(186f), sd(40f), sd(40f), "ps_square") { PressReleaseSurface { onSetBit(1 shl 2, it) } }

        // Left Analog Stick (L3) — center (322, 278), drag + double-tap L3 click
        StickHitbox(
            centerX = sx(322f),
            centerY = sy(278f),
            radiusPx = 50f * scaleFactor,
            deadzone = deadzone,
            tag = "ps_left_stick_white",
            onMove = onMoveLeftStick,
            onClick = { down -> onSetBit(1 shl 10, down) },
        )

        // Right Analog Stick (R3) — center (478, 278), drag + double-tap R3 click
        StickHitbox(
            centerX = sx(478f),
            centerY = sy(278f),
            radiusPx = 50f * scaleFactor,
            deadzone = deadzone,
            tag = "ps_right_stick_white",
            onMove = onMoveRightStick,
            onClick = { down -> onSetBit(1 shl 11, down) },
        )

        // 3) Subtle Floating Top Bar Controls (Back, Status, Switch Skin, Settings)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("header_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            MonoText(connectionState.labelAr, color = lightbarColor)
            IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_device_settings_button")) {
                Icon(Icons.Rounded.Tune, contentDescription = "إعدادات", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                .border(1.dp, lightbarColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                .pointerInput(Unit) { detectTapGestures(onTap = { onSwitchSkin() }) }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("ps_switch_skin_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = lightbarColor, modifier = Modifier.size(16.dp))
            Text("التصميم الداكن", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        // Dedicated corner L3 / R3 Click Pills for effortless sprinting / melee
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .height(48.dp)
                .width(72.dp)
                .clip(RoundedCornerShape(50))
                .background(if ((buttonsMask and (1 shl 10)) != 0) lightbarColor else Color(0xFF0F172A).copy(alpha = 0.78f))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        onSetBit(1 shl 10, true); tryAwaitRelease(); onSetBit(1 shl 10, false)
                    })
                }
                .testTag("ps_l3_clk"),
            contentAlignment = Alignment.Center,
        ) {
            MonoText("L3", color = Color.White)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .height(48.dp)
                .width(72.dp)
                .clip(RoundedCornerShape(50))
                .background(if ((buttonsMask and (1 shl 11)) != 0) lightbarColor else Color(0xFF0F172A).copy(alpha = 0.78f))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        onSetBit(1 shl 11, true); tryAwaitRelease(); onSetBit(1 shl 11, false)
                    })
                }
                .testTag("ps_r3_clk"),
            contentAlignment = Alignment.Center,
        ) {
            MonoText("R3", color = Color.White)
        }
    }
}

private fun DrawScope.drawDualSenseHalf(
    lightbarColor: Color,
    lightbarBrightness: Float,
    triggerFill: Float,
    bumperActive: Boolean,
    stickOffsetX: Float,
    stickOffsetY: Float,
    stickClickActive: Boolean,
) {
    // Top black trigger/bumper
    val triggerPath = Path().apply {
        moveTo(196f, 96f)
        cubicTo(194f, 76f, 205f, 62f, 224f, 58f)
        cubicTo(245f, 54f, 264f, 61f, 270f, 78f)
        lineTo(276f, 96f)
        close()
    }
    drawPath(triggerPath, color = if (bumperActive || triggerFill > 0.1f) Color(0xFF2B3548) else Color(0xFF181B20))
    drawPath(triggerPath, color = Color(0xFF0D0F12), style = Stroke(width = 1.5f))
    if (triggerFill > 0.05f) {
        drawPath(triggerPath, color = lightbarColor.copy(alpha = (triggerFill * 0.65f).coerceIn(0f, 0.7f)))
    }
    val trigGloss = Path().apply {
        moveTo(208f, 90f)
        cubicTo(208f, 74f, 218f, 65f, 234f, 63f)
        cubicTo(248f, 61f, 258f, 68f, 262f, 82f)
    }
    drawPath(trigGloss, color = Color(0xFF454C59).copy(alpha = 0.6f), style = Stroke(width = 2f, cap = StrokeCap.Round))

    // White outer shell
    val shell = Path().apply {
        moveTo(400f, 80f)
        cubicTo(350f, 80f, 315f, 82f, 290f, 84f)
        cubicTo(254f, 86f, 224f, 98f, 206f, 124f)
        cubicTo(187f, 151f, 167f, 198f, 153f, 255f)
        cubicTo(138f, 315f, 130f, 382f, 148f, 428f)
        cubicTo(162f, 462f, 186f, 476f, 208f, 468f)
        cubicTo(228f, 460f, 248f, 418f, 274f, 374f)
        cubicTo(292f, 343f, 325f, 336f, 400f, 336f)
        close()
    }
    drawPath(
        shell,
        brush = Brush.verticalGradient(
            0f to Color.White,
            0.35f to Color(0xFFF5F7FA),
            0.75f to Color(0xFFDFE5EE),
            1f to Color(0xFFC3CBD8),
            startY = 80f,
            endY = 476f,
        ),
    )

    // Left grip subtle shading
    val gripShade = Path().apply {
        moveTo(290f, 84f)
        cubicTo(254f, 86f, 224f, 98f, 206f, 124f)
        cubicTo(187f, 151f, 167f, 198f, 153f, 255f)
        cubicTo(138f, 315f, 130f, 382f, 148f, 428f)
        cubicTo(162f, 462f, 186f, 476f, 208f, 468f)
        cubicTo(222f, 462f, 236f, 440f, 250f, 412f)
        cubicTo(185f, 385f, 178f, 295f, 200f, 205f)
        cubicTo(212f, 155f, 240f, 110f, 290f, 84f)
        close()
    }
    drawPath(
        gripShade,
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.85f),
            0.5f to Color(0xFFEEF2F7).copy(alpha = 0.15f),
            1f to Color(0xFFA6B0C0).copy(alpha = 0.45f),
            start = Offset(140f, 84f),
            end = Offset(290f, 220f),
        ),
    )

    // Glowing Blue LED Lightbar strip beside touchpad
    val ledPath = Path().apply {
        moveTo(274f, 108f)
        cubicTo(270f, 128f, 274f, 165f, 288f, 196f)
    }
    drawPath(ledPath, color = lightbarColor.copy(alpha = 0.35f * lightbarBrightness), style = Stroke(width = 11f, cap = StrokeCap.Round))
    drawPath(ledPath, color = lightbarColor.copy(alpha = 0.85f * lightbarBrightness), style = Stroke(width = 6f, cap = StrokeCap.Round))
    drawPath(ledPath, color = Color(0xFFB8E4FF).copy(alpha = lightbarBrightness), style = Stroke(width = 2.4f, cap = StrokeCap.Round))

    // Black central wraparound panel
    val blackBrush = Brush.verticalGradient(
        0f to Color(0xFF2E333D),
        0.3f to Color(0xFF1D2027),
        0.75f to Color(0xFF14161B),
        1f to Color(0xFF0B0D10),
        startY = 190f,
        endY = 470f,
    )
    val panelMain = Path().apply {
        moveTo(282f, 192f)
        cubicTo(264f, 196f, 248f, 215f, 242f, 242f)
        cubicTo(236f, 268f, 240f, 298f, 252f, 325f)
        cubicTo(264f, 352f, 286f, 348f, 305f, 342f)
        cubicTo(335f, 333f, 368f, 332f, 400f, 332f)
        lineTo(400f, 204f)
        cubicTo(362f, 203f, 320f, 198f, 282f, 192f)
        close()
    }
    val panelGrip = Path().apply {
        moveTo(248f, 318f)
        cubicTo(252f, 350f, 266f, 382f, 252f, 416f)
        cubicTo(240f, 446f, 220f, 462f, 205f, 468f)
        cubicTo(196f, 470f, 192f, 462f, 196f, 452f)
        cubicTo(204f, 428f, 224f, 392f, 232f, 356f)
        cubicTo(238f, 332f, 242f, 322f, 248f, 318f)
        close()
    }
    drawPath(panelMain, brush = blackBrush)
    drawPath(panelGrip, brush = blackBrush)

    // Analog Stick Well & Cap at (322, 278)
    val wellCenter = Offset(322f, 278f)
    drawCircle(Color(0xFF101217), radius = 43f, center = wellCenter)
    drawCircle(if (stickClickActive) lightbarColor else Color(0xFF2A2F38), radius = 43f, center = wellCenter, style = Stroke(width = if (stickClickActive) 3f else 2f))
    drawCircle(Color(0xFF0B0D10), radius = 38f, center = wellCenter)

    val capCenter = Offset(322f + stickOffsetX, 278f + stickOffsetY)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFF3F4552), Color(0xFF232730), Color(0xFF0E1014)),
            center = capCenter + Offset(-4f, -4f),
            radius = 32f,
        ),
        radius = 28f,
        center = capCenter,
    )
    drawCircle(Color(0xFF0A0C0F), radius = 28f, center = capCenter, style = Stroke(width = 1.5f))
    drawCircle(
        color = Color(0xFF4A5160).copy(alpha = 0.75f),
        radius = 24f,
        center = capCenter,
        style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f, 3.5f))),
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFF0A0B0E), Color(0xFF15181F), Color(0xFF272C36)),
            center = capCenter,
            radius = 20f,
        ),
        radius = 19f,
        center = capCenter,
    )
    if (stickClickActive) {
        drawCircle(lightbarColor.copy(alpha = 0.35f), radius = 16f, center = capCenter)
    }
}

private fun DrawScope.drawSmallAngledPill(cx: Float, cy: Float, angle: Float, active: Boolean, accent: Color) {
    withTransform({
        translate(cx, cy)
        rotate(angle, pivot = Offset.Zero)
    }) {
        drawRoundRect(
            color = if (active) accent.copy(alpha = 0.45f) else Color(0xFFF3F6FA),
            topLeft = Offset(-5f, -12f),
            size = Size(10f, 24f),
            cornerRadius = CornerRadius(5f, 5f),
        )
        drawRoundRect(
            color = if (active) accent else Color(0xFF7A8394),
            topLeft = Offset(-5f, -12f),
            size = Size(10f, 24f),
            cornerRadius = CornerRadius(5f, 5f),
            style = Stroke(width = 1.6f),
        )
        drawLine(Color(0xFF9AA3B2), Offset(0f, -5f), Offset(0f, 5f), strokeWidth = 1.5f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawDualSenseDPad(cx: Float, cy: Float, dpadHat: Int, accent: Color) {
    withTransform({ translate(cx, cy) }) {
        val upActive = dpadHat == 0
        val downActive = dpadHat == 4
        val leftActive = dpadHat == 6
        val rightActive = dpadHat == 2

        val upPath = Path().apply {
            moveTo(-11f, -12f)
            cubicTo(-11f, -19f, -6f, -22f, 0f, -30f)
            cubicTo(6f, -22f, 11f, -19f, 11f, -12f)
            cubicTo(11f, -6f, 6f, -4f, 0f, -4f)
            cubicTo(-6f, -4f, -11f, -6f, -11f, -12f)
            close()
        }
        val arrowUp = Path().apply {
            moveTo(0f, -21f); lineTo(-4f, -13f); lineTo(4f, -13f); close()
        }

        val configs = listOf(
            0f to upActive,
            180f to downActive,
            270f to leftActive,
            90f to rightActive,
        )
        configs.forEach { (deg, active) ->
            withTransform({ rotate(deg, pivot = Offset.Zero) }) {
                drawPath(
                    upPath,
                    color = if (active) accent.copy(alpha = 0.55f) else Color(0xFFF3F6FA),
                )
                drawPath(
                    upPath,
                    color = if (active) accent else Color(0xFF6C7585),
                    style = Stroke(width = 1.8f, join = StrokeJoin.Round),
                )
                drawPath(arrowUp, color = if (active) Color.White else Color(0xFF8A93A3).copy(alpha = 0.75f))
            }
        }
    }
}

private fun DrawScope.drawDualSenseFaceButtons(cx: Float, cy: Float, buttonsMask: Int, accent: Color) {
    withTransform({ translate(cx, cy) }) {
        val btnFill = Brush.verticalGradient(listOf(Color.White, Color(0xFFDFE4EC)), startY = -16f, endY = 16f)
        fun drawBtn(ox: Float, oy: Float, active: Boolean) {
            drawCircle(
                color = if (active) accent.copy(alpha = 0.45f) else Color(0xFFF2F5FA),
                radius = 15.5f,
                center = Offset(ox, oy),
            )
            if (!active) drawCircle(brush = btnFill, radius = 15f, center = Offset(ox, oy))
            drawCircle(
                color = if (active) accent else Color(0xFF6C7585),
                radius = 15.5f,
                center = Offset(ox, oy),
                style = Stroke(width = 1.8f),
            )
        }

        // Triangle (top)
        val triActive = (buttonsMask and (1 shl 3)) != 0
        drawBtn(0f, -26f, triActive)
        val tri = Path().apply { moveTo(0f, -33f); lineTo(-7f, -20f); lineTo(7f, -20f); close() }
        drawPath(tri, color = if (triActive) Color.White else Color(0xFF8A93A3), style = Stroke(width = 2f, join = StrokeJoin.Round))

        // Circle (right)
        val cirActive = (buttonsMask and (1 shl 1)) != 0
        drawBtn(26f, 0f, cirActive)
        drawCircle(if (cirActive) Color.White else Color(0xFF8A93A3), radius = 6.5f, center = Offset(26f, 0f), style = Stroke(width = 2f))

        // Cross (bottom)
        val crActive = (buttonsMask and (1 shl 0)) != 0
        drawBtn(0f, 26f, crActive)
        drawLine(if (crActive) Color.White else Color(0xFF8A93A3), Offset(-6f, 20f), Offset(6f, 32f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(if (crActive) Color.White else Color(0xFF8A93A3), Offset(6f, 20f), Offset(-6f, 32f), strokeWidth = 2f, cap = StrokeCap.Round)

        // Square (left)
        val sqActive = (buttonsMask and (1 shl 2)) != 0
        drawBtn(-26f, 0f, sqActive)
        drawRoundRect(
            color = if (sqActive) Color.White else Color(0xFF8A93A3),
            topLeft = Offset(-32.5f, -6.5f),
            size = Size(13f, 13f),
            cornerRadius = CornerRadius(1f, 1f),
            style = Stroke(width = 2f),
        )
    }
}

@Composable
private fun HoldBox(
    xPx: Float,
    yPx: Float,
    widthDp: androidx.compose.ui.unit.Dp,
    heightDp: androidx.compose.ui.unit.Dp,
    tag: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .width(widthDp)
            .height(heightDp)
            .testTag(tag),
    ) {
        content()
    }
}

@Composable
private fun PressReleaseSurface(onChange: (Boolean) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    }
                )
            }
    )
}

@Composable
private fun StickHitbox(
    centerX: Float,
    centerY: Float,
    radiusPx: Float,
    deadzone: Float,
    tag: String,
    onMove: (Float, Float) -> Unit,
    onClick: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val sizeDp = with(density) { (radiusPx * 2f).toDp() }
    var dragPos by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .offset { IntOffset((centerX - radiusPx).roundToInt(), (centerY - radiusPx).roundToInt()) }
            .size(sizeDp)
            .clip(CircleShape)
            .pointerInput(deadzone) {
                detectTapGestures(
                    onDoubleTap = {
                        scope.launch {
                            onClick(true)
                            delay(65L)
                            onClick(false)
                        }
                    }
                )
            }
            .pointerInput(deadzone) {
                val maxR = radiusPx * 0.72f
                detectDragGestures(
                    onDragStart = { dragPos = Offset.Zero },
                    onDragEnd = { dragPos = Offset.Zero; onMove(0f, 0f) },
                    onDragCancel = { dragPos = Offset.Zero; onMove(0f, 0f) },
                    onDrag = { change, amount ->
                        change.consume()
                        val next = dragPos + amount
                        val dist = hypot(next.x, next.y)
                        val clamped = if (dist > maxR) Offset(next.x / dist * maxR, next.y / dist * maxR) else next
                        dragPos = clamped
                        val nx = (clamped.x / maxR).coerceIn(-1f, 1f)
                        val ny = (clamped.y / maxR).coerceIn(-1f, 1f)
                        if (hypot(nx, ny) < deadzone) onMove(0f, 0f) else onMove(nx, ny)
                    },
                )
            }
            .testTag(tag),
    )
}
