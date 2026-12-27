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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import com.example.data.ConnectionState
import com.example.ui.components.MonoText
import com.example.ui.theme.XboxA
import com.example.ui.theme.XboxB
import com.example.ui.theme.XboxX
import com.example.ui.theme.XboxY
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Full-screen Jetpack Compose vector replica of the user's matte-white Xbox controller SVG
 * (viewBox 0 0 1000 900) with real multi-touch hitboxes mapped precisely to every control:
 * LT/LB, RT/RB bumpers, asymmetric LS/RS sticks (drag + double-tap click), cross D-Pad (4-way),
 * VIEW / MENU center buttons, and matte-charcoal Y / X / B / A face buttons.
 */
@Composable
fun XboxWhiteSkin(
    accent: Color,
    leftDeadzone: Float,
    rightDeadzone: Float,
    connectionState: ConnectionState,
    buttonsMask: Int,
    dpadHat: Int,
    lx: Float,
    ly: Float,
    rx: Float,
    ry: Float,
    lt: Float,
    rt: Float,
    onSetBit: (Int, Boolean) -> Unit,
    onSetDpad: (Int, Boolean) -> Unit,
    onMoveLeftStick: (Float, Float) -> Unit,
    onMoveRightStick: (Float, Float) -> Unit,
    onSetLt: (Float) -> Unit,
    onSetRt: (Float) -> Unit,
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
                    listOf(Color(0xFFF6F7FA), Color(0xFFEAEEF3), Color(0xFFDDE2EA))
                )
            ),
    ) {
        val availWpx = with(density) { maxWidth.toPx() }
        val availHpx = with(density) { maxHeight.toPx() }

        // Tight bounding box of the matte-white Xbox body inside the 1000×900 SVG viewBox
        // (grips span x≈128..872, bumpers to bottom grip tips span y≈290..748).
        val contentMinX = 128f
        val contentW = 744f
        val contentMinY = 290f
        val contentH = 458f

        val isLandscapeOrSquare = availWpx >= availHpx
        val scaleX = availWpx / contentW
        val scaleY = if (isLandscapeOrSquare) {
            availHpx / contentH
        } else {
            minOf(availHpx / contentH, scaleX * 1.25f)
        }
        val originX = -contentMinX * scaleX
        val originY = if (isLandscapeOrSquare) {
            -contentMinY * scaleY
        } else {
            (availHpx - contentH * scaleY) / 2f - contentMinY * scaleY
        }
        // Uniform scale so sticks, D-Pad, and ABXY buttons stay perfectly round & thumb-friendly.
        val controlScale = minOf(scaleY * 1.12f, availWpx / 680f)

        fun sx(v: Float) = originX + v * scaleX
        fun sy(v: Float) = originY + v * scaleY
        fun sxd(v: Float) = with(density) { (v * scaleX).toDp() }
        fun syd(v: Float) = with(density) { (v * scaleY).toDp() }

        val leftStickX = lx * 16f
        val leftStickY = ly * 16f
        val rightStickX = rx * 16f
        val rightStickY = ry * 16f

        // 1) Render exact matte-white Xbox SVG artwork
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 1a) Edge-to-edge body shell, bumpers, inner grip shading & arch shadow
            withTransform({
                translate(left = originX, top = originY)
                scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
            }) {
                // Soft drop shadow beneath controller body
                drawOval(
                    color = Color.Black.copy(alpha = 0.16f),
                    topLeft = Offset(155f, 706f),
                    size = Size(690f, 52f),
                )

                // Left & Right top bumpers (LB/LT, RB/RT)
                drawXboxBumper(
                    isLeft = true,
                    active = (buttonsMask and (1 shl 4)) != 0,
                    triggerFill = lt,
                    accent = accent,
                )
                drawXboxBumper(
                    isLeft = false,
                    active = (buttonsMask and (1 shl 5)) != 0,
                    triggerFill = rt,
                    accent = accent,
                )

                // Main matte-white Xbox shell body
                val body = Path().apply {
                    moveTo(230f, 325f)
                    cubicTo(280f, 318f, 360f, 320f, 500f, 320f)
                    cubicTo(640f, 320f, 720f, 318f, 770f, 325f)
                    cubicTo(805f, 330f, 830f, 385f, 850f, 470f)
                    cubicTo(870f, 555f, 878f, 665f, 858f, 720f)
                    cubicTo(842f, 752f, 802f, 750f, 778f, 715f)
                    cubicTo(752f, 675f, 738f, 630f, 720f, 585f)
                    cubicTo(660f, 568f, 560f, 560f, 500f, 560f)
                    cubicTo(440f, 560f, 340f, 568f, 280f, 585f)
                    cubicTo(262f, 630f, 248f, 675f, 222f, 715f)
                    cubicTo(198f, 750f, 158f, 752f, 142f, 720f)
                    cubicTo(122f, 665f, 130f, 555f, 150f, 470f)
                    cubicTo(170f, 385f, 195f, 330f, 230f, 325f)
                    close()
                }
                drawPath(
                    body,
                    brush = Brush.linearGradient(
                        0f to Color(0xFFF7F8FA),
                        0.18f to Color(0xFFEDEFF2),
                        0.55f to Color(0xFFE0E3E8),
                        0.85f to Color(0xFFC9CDD4),
                        1f to Color(0xFFB2B7BF),
                        start = Offset(240f, 320f),
                        end = Offset(340f, 750f),
                    ),
                )
                drawPath(body, color = Color(0xFFB8BDC5), style = Stroke(width = 1.4f))

                // Inner left grip shadow
                val leftGripShade = Path().apply {
                    moveTo(280f, 585f)
                    cubicTo(262f, 630f, 248f, 675f, 222f, 715f)
                    cubicTo(212f, 732f, 198f, 744f, 188f, 746f)
                    cubicTo(214f, 718f, 234f, 660f, 254f, 590f)
                    close()
                }
                drawPath(
                    leftGripShade,
                    brush = Brush.horizontalGradient(
                        0f to Color(0xFF8E949D),
                        0.45f to Color(0xFFC7CBD2),
                        1f to Color(0xFFE2E5EA),
                        startX = 188f,
                        endX = 280f,
                    ),
                    alpha = 0.6f,
                )

                // Inner right grip shadow
                val rightGripShade = Path().apply {
                    moveTo(720f, 585f)
                    cubicTo(738f, 630f, 752f, 675f, 778f, 715f)
                    cubicTo(788f, 732f, 802f, 744f, 812f, 746f)
                    cubicTo(786f, 718f, 766f, 660f, 746f, 590f)
                    close()
                }
                drawPath(
                    rightGripShade,
                    brush = Brush.horizontalGradient(
                        0f to Color(0xFFE2E5EA),
                        0.55f to Color(0xFFC7CBD2),
                        1f to Color(0xFF8E949D),
                        startX = 720f,
                        endX = 812f,
                    ),
                    alpha = 0.6f,
                )

                // Subtle top edge highlight
                val topHighlight = Path().apply {
                    moveTo(240f, 330f)
                    cubicTo(335f, 323f, 665f, 323f, 760f, 330f)
                }
                drawPath(
                    topHighlight,
                    color = Color.White.copy(alpha = 0.75f),
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round),
                )

                // Bottom central arch shadow above open space
                val archShade = Path().apply {
                    moveTo(280f, 585f)
                    cubicTo(340f, 568f, 440f, 560f, 500f, 560f)
                    cubicTo(560f, 560f, 660f, 568f, 720f, 585f)
                    cubicTo(710f, 594f, 655f, 576f, 500f, 576f)
                    cubicTo(345f, 576f, 290f, 594f, 280f, 585f)
                    close()
                }
                drawPath(archShade, color = Color(0xFF8F959E).copy(alpha = 0.55f))
            }

            // 1b) Undistorted circular & precision controls anchored to exact SVG positions

            // Left Analog Stick (LS) at (302, 420)
            drawXboxThumbStick(
                cx = sx(302f),
                cy = sy(420f),
                s = controlScale,
                offsetX = leftStickX,
                offsetY = leftStickY,
                clickActive = (buttonsMask and (1 shl 8)) != 0,
                accent = accent,
            )

            // Cross D-Pad at (408, 496)
            drawXboxDPad(
                cx = sx(408f),
                cy = sy(496f),
                s = controlScale,
                dpadHat = dpadHat,
                accent = accent,
            )

            // Center VIEW (467, 410) & MENU (555, 410) pill buttons
            drawXboxCenterPill(
                cx = sx(467f),
                cy = sy(410f),
                s = controlScale,
                active = (buttonsMask and (1 shl 6)) != 0,
                accent = accent,
            )
            drawXboxCenterPill(
                cx = sx(555f),
                cy = sy(410f),
                s = controlScale,
                active = (buttonsMask and (1 shl 7)) != 0,
                accent = accent,
            )

            // Right Analog Stick (RS) at (598, 504)
            drawXboxThumbStick(
                cx = sx(598f),
                cy = sy(504f),
                s = controlScale,
                offsetX = rightStickX,
                offsetY = rightStickY,
                clickActive = (buttonsMask and (1 shl 9)) != 0,
                accent = accent,
            )

            // Matte-charcoal Face Buttons Y (706, 378), X (660, 430), B (752, 430), A (706, 480)
            drawXboxFaceButton(sx(706f), sy(378f), controlScale, (buttonsMask and (1 shl 3)) != 0, XboxY)
            drawXboxFaceButton(sx(660f), sy(430f), controlScale, (buttonsMask and (1 shl 2)) != 0, XboxX)
            drawXboxFaceButton(sx(752f), sy(430f), controlScale, (buttonsMask and (1 shl 1)) != 0, XboxB)
            drawXboxFaceButton(sx(706f), sy(480f), controlScale, (buttonsMask and (1 shl 0)) != 0, XboxA)
        }

        // 2) Interactive Multi-Touch Hitboxes Mapped Pixel-for-Pixel to SVG Artwork

        // Left Shoulder LT (analog top strip) / LB (bumper)
        XboxHoldBox(sx(196f), sy(290f).coerceAtLeast(0f), sxd(144f), syd(28f), "xbox_lt_slider") {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onSetLt(1f)
                            tryAwaitRelease()
                            onSetLt(0f)
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onSetLt(0f) },
                            onDragCancel = { onSetLt(0f) },
                            onDrag = { change, _ ->
                                change.consume()
                                onSetLt((change.position.x / size.width).coerceIn(0f, 1f))
                            },
                        )
                    }
            )
        }
        XboxHoldBox(sx(196f), sy(318f), sxd(144f), syd(28f), "xbox_lb") {
            XboxPressReleaseSurface { onSetBit(1 shl 4, it) }
        }

        // Right Shoulder RT (analog top strip) / RB (bumper)
        XboxHoldBox(sx(660f), sy(290f).coerceAtLeast(0f), sxd(144f), syd(28f), "xbox_rt_slider") {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onSetRt(1f)
                            tryAwaitRelease()
                            onSetRt(0f)
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { onSetRt(0f) },
                            onDragCancel = { onSetRt(0f) },
                            onDrag = { change, _ ->
                                change.consume()
                                onSetRt((change.position.x / size.width).coerceIn(0f, 1f))
                            },
                        )
                    }
            )
        }
        XboxHoldBox(sx(660f), sy(318f), sxd(144f), syd(28f), "xbox_rb") {
            XboxPressReleaseSurface { onSetBit(1 shl 5, it) }
        }

        // Center VIEW / MENU buttons
        XboxCenteredHitBox(sx(467f), sy(410f), 50f * controlScale, 48f * controlScale, "xbox_view") {
            XboxPressReleaseSurface { onSetBit(1 shl 6, it) }
        }
        XboxCenteredHitBox(sx(555f), sy(410f), 50f * controlScale, 48f * controlScale, "xbox_menu") {
            XboxPressReleaseSurface { onSetBit(1 shl 7, it) }
        }

        // D-Pad 4-way cross hitboxes (center sx(408), sy(496))
        val dpadCx = sx(408f)
        val dpadCy = sy(496f)
        val dpadOff = 38f * controlScale
        val dpadHit = 48f * controlScale
        XboxCenteredHitBox(dpadCx, dpadCy - dpadOff, dpadHit, dpadHit, "xbox_dpad_up") {
            XboxPressReleaseSurface { onSetDpad(0, it) }
        }
        XboxCenteredHitBox(dpadCx, dpadCy + dpadOff, dpadHit, dpadHit, "xbox_dpad_down") {
            XboxPressReleaseSurface { onSetDpad(4, it) }
        }
        XboxCenteredHitBox(dpadCx - dpadOff, dpadCy, dpadHit, dpadHit, "xbox_dpad_left") {
            XboxPressReleaseSurface { onSetDpad(6, it) }
        }
        XboxCenteredHitBox(dpadCx + dpadOff, dpadCy, dpadHit, dpadHit, "xbox_dpad_right") {
            XboxPressReleaseSurface { onSetDpad(2, it) }
        }

        // Face Buttons Y / X / B / A
        val faceHit = 52f * controlScale
        XboxCenteredHitBox(sx(706f), sy(378f), faceHit, faceHit, "xbox_y") {
            XboxPressReleaseSurface { onSetBit(1 shl 3, it) }
        }
        XboxCenteredHitBox(sx(660f), sy(430f), faceHit, faceHit, "xbox_x") {
            XboxPressReleaseSurface { onSetBit(1 shl 2, it) }
        }
        XboxCenteredHitBox(sx(752f), sy(430f), faceHit, faceHit, "xbox_b") {
            XboxPressReleaseSurface { onSetBit(1 shl 1, it) }
        }
        XboxCenteredHitBox(sx(706f), sy(480f), faceHit, faceHit, "xbox_a") {
            XboxPressReleaseSurface { onSetBit(1 shl 0, it) }
        }

        // Asymmetric Left Analog Stick (LS) — center (302, 420), drag + double-tap click
        XboxStickHitbox(
            centerX = sx(302f),
            centerY = sy(420f),
            radiusPx = 60f * controlScale,
            deadzone = leftDeadzone,
            tag = "xbox_left_stick_white",
            onMove = onMoveLeftStick,
            onClick = { down -> onSetBit(1 shl 8, down) },
        )

        // Asymmetric Right Analog Stick (RS) — center (598, 504), drag + double-tap click
        XboxStickHitbox(
            centerX = sx(598f),
            centerY = sy(504f),
            radiusPx = 60f * controlScale,
            deadzone = rightDeadzone,
            tag = "xbox_right_stick_white",
            onMove = onMoveRightStick,
            onClick = { down -> onSetBit(1 shl 9, down) },
        )

        // 3) Subtle Floating Corner Controls (kept safely clear of cutouts & gesture bars)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF14181D).copy(alpha = 0.86f))
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("header_back_button")) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "رجوع",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = connectionState.labelAr,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                modifier = Modifier.padding(horizontal = 6.dp),
                maxLines = 1,
            )
            IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_device_settings_button")) {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = "إعدادات",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(8.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF14181D).copy(alpha = 0.86f))
                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                .pointerInput(Unit) { detectTapGestures(onTap = { onSwitchSkin() }) }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("xbox_switch_skin_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text("التصميم الداكن", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        // Open bottom arch utility row: LS Click, Xbox Guide (X), RS Click
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            XboxCornerPill("LS", (buttonsMask and (1 shl 8)) != 0, accent, "xbox_ls_clk") {
                onSetBit(1 shl 8, it)
            }
            val guideActive = (buttonsMask and (1 shl 10)) != 0
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (guideActive) accent else Color(0xFF14181D).copy(alpha = 0.82f))
                    .border(2.dp, accent, CircleShape)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onSetBit(1 shl 10, true)
                            tryAwaitRelease()
                            onSetBit(1 shl 10, false)
                        })
                    }
                    .testTag("xbox_guide_button"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "X",
                    color = if (guideActive) Color(0xFF0A120E) else accent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            XboxCornerPill("RS", (buttonsMask and (1 shl 9)) != 0, accent, "xbox_rs_clk") {
                onSetBit(1 shl 9, it)
            }
        }
    }
}

@Composable
private fun XboxCornerPill(
    label: String,
    active: Boolean,
    accent: Color,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .width(68.dp)
            .clip(RoundedCornerShape(50))
            .background(if (active) accent else Color(0xFF14181D).copy(alpha = 0.80f))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    onChange(true)
                    tryAwaitRelease()
                    onChange(false)
                })
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(label, color = if (active) Color(0xFF0A120E) else Color.White)
    }
}

private fun DrawScope.drawXboxBumper(
    isLeft: Boolean,
    active: Boolean,
    triggerFill: Float,
    accent: Color,
) {
    val bumperGrad = Brush.verticalGradient(
        0f to Color(0xFF5E6268),
        0.45f to Color(0xFF393C40),
        1f to Color(0xFF1C1E20),
        startY = 292f,
        endY = 326f,
    )
    val path = Path().apply {
        if (isLeft) {
            moveTo(232f, 326f)
            cubicTo(228f, 298f, 244f, 290f, 276f, 297f)
            cubicTo(300f, 302f, 318f, 310f, 326f, 324f)
            close()
        } else {
            moveTo(768f, 326f)
            cubicTo(772f, 298f, 756f, 290f, 724f, 297f)
            cubicTo(700f, 302f, 682f, 310f, 674f, 324f)
            close()
        }
    }
    drawPath(path, brush = bumperGrad)
    drawPath(
        path,
        color = if (active || triggerFill > 0.1f) accent else Color(0xFF181A1C),
        style = Stroke(width = if (active || triggerFill > 0.1f) 3f else 1.5f),
    )
    if (triggerFill > 0.05f || active) {
        val alpha = if (active) 0.42f else (triggerFill * 0.55f).coerceIn(0f, 0.55f)
        drawPath(path, color = accent.copy(alpha = alpha))
    }
    val gloss = Path().apply {
        if (isLeft) {
            moveTo(240f, 318f)
            cubicTo(240f, 302f, 252f, 298f, 274f, 303f)
            cubicTo(290f, 306f, 304f, 312f, 312f, 320f)
        } else {
            moveTo(760f, 318f)
            cubicTo(760f, 302f, 748f, 298f, 726f, 303f)
            cubicTo(710f, 306f, 696f, 312f, 688f, 320f)
        }
    }
    drawPath(gloss, color = Color(0xFF7B8087).copy(alpha = 0.6f), style = Stroke(width = 2f, cap = StrokeCap.Round))
}

private fun DrawScope.drawXboxThumbStick(
    cx: Float,
    cy: Float,
    s: Float,
    offsetX: Float,
    offsetY: Float,
    clickActive: Boolean,
    accent: Color,
) {
    withTransform({
        translate(left = cx, top = cy)
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
    }) {
        // Dark base skirt
        drawCircle(
            brush = Brush.linearGradient(
                0f to Color(0xFF383B40),
                0.5f to Color(0xFF1F2124),
                1f to Color(0xFF101113),
                start = Offset(-50f, -45f),
                end = Offset(50f, 55f),
            ),
            radius = 51f,
            center = Offset(0f, 5f),
        )
        if (clickActive) {
            drawCircle(accent, radius = 52f, center = Offset(0f, 5f), style = Stroke(width = 3.5f))
        }

        // Movable concave thumb cap
        val cap = Offset(offsetX, offsetY)
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF686C72),
                0.30f to Color(0xFF44474C),
                0.70f to Color(0xFF2A2C30),
                0.92f to Color(0xFF1C1E21),
                1f to Color(0xFF121315),
                center = cap + Offset(-11f, -19f),
                radius = 64f,
            ),
            radius = 47f,
            center = cap,
        )
        drawCircle(
            color = if (clickActive) accent else Color(0xFF2A2C30),
            radius = 47f,
            center = cap,
            style = Stroke(width = if (clickActive) 2.5f else 1.5f),
        )
        drawCircle(
            color = Color(0xFF202226).copy(alpha = 0.65f),
            radius = 34f,
            center = cap,
            style = Stroke(width = 4f),
        )
        rotate(degrees = -25f, pivot = cap + Offset(-14f, -20f)) {
            drawOval(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = cap + Offset(-32f, -30f),
                size = Size(36f, 20f),
            )
        }
    }
}

private fun DrawScope.drawXboxDPad(
    cx: Float,
    cy: Float,
    s: Float,
    dpadHat: Int,
    accent: Color,
) {
    withTransform({
        translate(left = cx, top = cy)
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
    }) {
        val cross = Path().apply {
            moveTo(-19f, -60f)
            cubicTo(-10f, -62f, 10f, -62f, 19f, -60f)
            lineTo(19f, -19f)
            lineTo(60f, -19f)
            cubicTo(62f, -10f, 62f, 10f, 60f, 19f)
            lineTo(19f, 19f)
            lineTo(19f, 60f)
            cubicTo(10f, 62f, -10f, 62f, -19f, 60f)
            lineTo(-19f, 19f)
            lineTo(-60f, 19f)
            cubicTo(-62f, 10f, -62f, -10f, -60f, -19f)
            lineTo(-19f, -19f)
            close()
        }
        drawPath(
            cross,
            brush = Brush.linearGradient(
                0f to Color(0xFF565A60),
                0.45f to Color(0xFF383B3F),
                1f to Color(0xFF1E2023),
                start = Offset(-45f, -50f),
                end = Offset(45f, 50f),
            ),
        )
        drawPath(cross, color = Color(0xFF1B1D20), style = Stroke(width = 2f, join = StrokeJoin.Round))

        // Inner bevel highlights matching SVG
        val bevelColor = Color(0xFF6A6F76).copy(alpha = 0.45f)
        val bevelStyle = Stroke(width = 1.5f)
        drawPath(Path().apply { moveTo(-15f, -56f); lineTo(15f, -56f); lineTo(15f, -15f); lineTo(56f, -15f) }, bevelColor, style = bevelStyle)
        drawPath(Path().apply { moveTo(-15f, -56f); lineTo(-15f, -15f); lineTo(-56f, -15f) }, bevelColor, style = bevelStyle)
        drawPath(Path().apply { moveTo(15f, 56f); lineTo(15f, 15f); lineTo(56f, 15f) }, bevelColor, style = bevelStyle)
        drawPath(Path().apply { moveTo(-15f, 56f); lineTo(-15f, 15f); lineTo(-56f, 15f) }, bevelColor, style = bevelStyle)

        // Subtle green press feedback on active arm
        val armColor = accent.copy(alpha = 0.55f)
        when (dpadHat) {
            0 -> drawRoundRect(armColor, topLeft = Offset(-16f, -57f), size = Size(32f, 38f), cornerRadius = CornerRadius(4f, 4f))
            4 -> drawRoundRect(armColor, topLeft = Offset(-16f, 19f), size = Size(32f, 38f), cornerRadius = CornerRadius(4f, 4f))
            6 -> drawRoundRect(armColor, topLeft = Offset(-57f, -16f), size = Size(38f, 32f), cornerRadius = CornerRadius(4f, 4f))
            2 -> drawRoundRect(armColor, topLeft = Offset(19f, -16f), size = Size(38f, 32f), cornerRadius = CornerRadius(4f, 4f))
        }
    }
}

private fun DrawScope.drawXboxCenterPill(
    cx: Float,
    cy: Float,
    s: Float,
    active: Boolean,
    accent: Color,
) {
    withTransform({
        translate(left = cx, top = cy)
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
    }) {
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to Color(0xFF5C6066),
                0.45f to Color(0xFF3A3D42),
                0.85f to Color(0xFF24262A),
                1f to Color(0xFF18191C),
                start = Offset(-10f, -10f),
                end = Offset(10f, 10f),
            ),
            topLeft = Offset(-19f, -10f),
            size = Size(38f, 20f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        if (active) {
            drawRoundRect(
                color = accent.copy(alpha = 0.45f),
                topLeft = Offset(-19f, -10f),
                size = Size(38f, 20f),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
        drawRoundRect(
            color = if (active) accent else Color(0xFF1B1D20),
            topLeft = Offset(-19f, -10f),
            size = Size(38f, 20f),
            cornerRadius = CornerRadius(6f, 6f),
            style = Stroke(width = if (active) 2f else 1.5f),
        )
        drawLine(
            color = Color(0xFF8A8F96).copy(alpha = 0.5f),
            start = Offset(-13f, -6f),
            end = Offset(11f, -6f),
            strokeWidth = 1.2f,
        )
    }
}

private fun DrawScope.drawXboxFaceButton(
    cx: Float,
    cy: Float,
    s: Float,
    active: Boolean,
    activeColor: Color,
) {
    withTransform({
        translate(left = cx, top = cy)
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = Brush.linearGradient(
                0f to Color(0xFF5C6066),
                0.45f to Color(0xFF3A3D42),
                0.85f to Color(0xFF24262A),
                1f to Color(0xFF18191C),
                start = Offset(-14f, -18f),
                end = Offset(14f, 18f),
            ),
            radius = 25f,
            center = Offset.Zero,
        )
        if (active) {
            drawCircle(activeColor.copy(alpha = 0.42f), radius = 25f, center = Offset.Zero)
        }
        drawCircle(
            color = if (active) activeColor else Color(0xFF181A1C),
            radius = 25f,
            center = Offset.Zero,
            style = Stroke(width = if (active) 3f else 1.5f),
        )
        rotate(degrees = -20f, pivot = Offset(-6f, -8f)) {
            drawOval(
                color = Color.White.copy(alpha = 0.12f),
                topLeft = Offset(-16f, -13f),
                size = Size(20f, 10f),
            )
        }
    }
}

@Composable
private fun XboxHoldBox(
    xPx: Float,
    yPx: Float,
    widthDp: Dp,
    heightDp: Dp,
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
private fun XboxCenteredHitBox(
    cxPx: Float,
    cyPx: Float,
    widthPx: Float,
    heightPx: Float,
    tag: String,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .offset { IntOffset((cxPx - widthPx / 2f).roundToInt(), (cyPx - heightPx / 2f).roundToInt()) }
            .width(with(density) { widthPx.toDp() })
            .height(with(density) { heightPx.toDp() })
            .testTag(tag),
    ) {
        content()
    }
}

@Composable
private fun XboxPressReleaseSurface(onChange: (Boolean) -> Unit) {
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
private fun XboxStickHitbox(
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
