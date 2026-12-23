package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.data.MacroItemEntity
import com.example.data.PeripheralType
import com.example.data.XboxSettings
import com.example.ui.components.AnalogStickControl
import com.example.ui.components.MonoText
import com.example.ui.theme.XboxA
import com.example.ui.theme.XboxB
import com.example.ui.theme.XboxX
import com.example.ui.theme.XboxY

/**
 * Full-screen landscape Xbox Series/One controller with authentic asymmetric layout:
 * - Upper-left: Left Analog Stick (LS)   |   Upper-right: Colored Y / X / B / A diamond
 * - Lower-inner left: D-Pad              |   Lower-inner right: Right Analog Stick (RS)
 * - Center: Xbox Guide Button, VIEW / SHARE / MENU, and optional P1–P4 rear paddles
 * - Top edges: Analog LT/RT triggers paired with LB/RB bumpers
 */
@Composable
fun XboxScreen(
    settings: XboxSettings,
    connectionState: ConnectionState,
    paddles: List<MacroItemEntity>,
    onSendXbox: (
        buttonsMask: Int,
        dpadHat: Int,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        lt: Float,
        rt: Float,
    ) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkinChanged: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val accent = PeripheralType.XBOX.accent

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
    var dpadHat by remember { mutableIntStateOf(8) }
    var lx by remember { mutableFloatStateOf(0f) }
    var ly by remember { mutableFloatStateOf(0f) }
    var rx by remember { mutableFloatStateOf(0f) }
    var ry by remember { mutableFloatStateOf(0f) }
    var lt by remember { mutableFloatStateOf(0f) }
    var rt by remember { mutableFloatStateOf(0f) }
    var useWhiteSkin by remember(settings.visualSkin) { mutableStateOf(settings.visualSkin == "Xbox الأبيض") }

    fun toggleSkin() {
        val next = !useWhiteSkin
        useWhiteSkin = next
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSkinChanged?.invoke(if (next) "Xbox الأبيض" else "الاحترافي")
    }

    fun dispatch() {
        val effLt = if (settings.hairTriggerEnabled && lt > 0.2f) 1f else lt
        val effRt = if (settings.hairTriggerEnabled && rt > 0.2f) 1f else rt
        val effLy = if (settings.invertY) -ly else ly
        val effRy = if (settings.invertY) -ry else ry
        onSendXbox(buttonsMask, dpadHat, lx, effLy, rx, effRy, effLt, effRt)
    }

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

    fun buttonNameToBit(name: String): Int = when (name.uppercase()) {
        "A" -> 1 shl 0
        "B" -> 1 shl 1
        "X" -> 1 shl 2
        "Y" -> 1 shl 3
        "LB" -> 1 shl 4
        "RB" -> 1 shl 5
        else -> 1 shl 0
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (useWhiteSkin) {
            XboxWhiteSkin(
                accent = accent,
                leftDeadzone = settings.leftDeadzone,
                rightDeadzone = settings.rightDeadzone,
                connectionState = connectionState,
                buttonsMask = buttonsMask,
                dpadHat = dpadHat,
                lx = lx,
                ly = ly,
                rx = rx,
                ry = ry,
                lt = lt,
                rt = rt,
                onSetBit = ::setBit,
                onSetDpad = ::setDpad,
                onMoveLeftStick = { x, y -> lx = x; ly = y; dispatch() },
                onMoveRightStick = { x, y -> rx = x; ry = y; dispatch() },
                onSetLt = { lt = it; dispatch() },
                onSetRt = { rt = it; dispatch() },
                onSwitchSkin = ::toggleSkin,
                onBack = onBack,
                onOpenSettings = onOpenSettings,
                modifier = modifier,
            )
            return@CompositionLocalProvider
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0A0F0D), Color(0xFF101B16), Color(0xFF080C0A))
                    )
                ),
        ) {
            val compactH = maxHeight < 390.dp
            val stickSize: Dp = if (compactH) 108.dp else 128.dp
            val dpadSize: Dp = if (compactH) 42.dp else 46.dp
            val faceSize: Dp = if (compactH) 46.dp else 52.dp

            // Subtle authentic Xbox Series body silhouette
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val outline = Path().apply {
                    moveTo(w * 0.16f, h * 0.16f)
                    lineTo(w * 0.84f, h * 0.16f)
                    quadraticTo(w * 0.97f, h * 0.24f, w * 0.95f, h * 0.86f)
                    quadraticTo(w * 0.88f, h * 0.99f, w * 0.76f, h * 0.86f)
                    lineTo(w * 0.65f, h * 0.76f)
                    lineTo(w * 0.35f, h * 0.76f)
                    lineTo(w * 0.24f, h * 0.86f)
                    quadraticTo(w * 0.12f, h * 0.99f, w * 0.05f, h * 0.86f)
                    quadraticTo(w * 0.03f, h * 0.24f, w * 0.16f, h * 0.16f)
                    close()
                }
                drawPath(outline, color = Color(0xFF13201A).copy(alpha = 0.65f))
                drawPath(outline, color = accent.copy(alpha = 0.24f), style = Stroke(width = 3f))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                // Top Shoulder Triggers & Compact Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AnalogTriggerPad(
                            label = "LT",
                            value = lt,
                            accent = accent,
                            modifier = Modifier.weight(1.25f).height(48.dp).testTag("xbox_lt_slider"),
                            onValue = { lt = it; dispatch() },
                        )
                        HoldShoulderButton(
                            label = "LB",
                            active = (buttonsMask and (1 shl 4)) != 0,
                            accent = accent,
                            modifier = Modifier.weight(0.95f).height(48.dp).testTag("xbox_lb"),
                            onChange = { setBit(1 shl 4, it) },
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF0C1410).copy(alpha = 0.9f))
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("header_back_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        MonoText(
                            text = "${settings.usbProfile.uppercase()} • ${connectionState.labelAr}",
                            color = accent,
                        )
                        IconButton(onClick = ::toggleSkin, modifier = Modifier.testTag("xbox_switch_skin_button")) {
                            Icon(Icons.Rounded.Palette, contentDescription = "تبديل التصميم", tint = accent, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_device_settings_button")) {
                            Icon(Icons.Rounded.Tune, contentDescription = "إعدادات", tint = accent, modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HoldShoulderButton(
                            label = "RB",
                            active = (buttonsMask and (1 shl 5)) != 0,
                            accent = accent,
                            modifier = Modifier.weight(0.95f).height(48.dp).testTag("xbox_rb"),
                            onChange = { setBit(1 shl 5, it) },
                        )
                        AnalogTriggerPad(
                            label = "RT",
                            value = rt,
                            accent = accent,
                            modifier = Modifier.weight(1.25f).height(48.dp).testTag("xbox_rt_slider"),
                            onValue = { rt = it; dispatch() },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Authentic Asymmetric Xbox Layout Body
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // LEFT WING (Offset!): LS Analog Stick UPPER-LEFT + D-Pad LOWER-INNER
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 10.dp, top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            AnalogStickControl(
                                label = "LS",
                                accent = accent,
                                deadzone = settings.leftDeadzone,
                                size = stickSize,
                                onMove = { x, y -> lx = x; ly = y; dispatch() },
                            )
                            PaddleHoldChip("LS", "CLK", accent, "xbox_ls_clk") { setBit(1 shl 8, it) }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 6.dp, bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            HoldDPadCap("▲", dpadHat == 0, accent, dpadSize) { setDpad(0, it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                HoldDPadCap("◄", dpadHat == 6, accent, dpadSize) { setDpad(6, it) }
                                Box(modifier = Modifier.size(dpadSize * 0.65f))
                                HoldDPadCap("►", dpadHat == 2, accent, dpadSize) { setDpad(2, it) }
                            }
                            HoldDPadCap("▼", dpadHat == 4, accent, dpadSize) { setDpad(4, it) }
                        }
                    }

                    // CENTER CONSOLE: Xbox Guide + VIEW / SHARE / MENU + P1–P4 Paddles
                    Column(
                        modifier = Modifier
                            .width(210.dp)
                            .fillMaxHeight()
                            .padding(horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        val guideActive = (buttonsMask and (1 shl 10)) != 0
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(if (guideActive) accent.copy(alpha = 0.35f) else Color(0xFF14211B))
                                .border(2.5.dp, accent, CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            setBit(1 shl 10, true)
                                            tryAwaitRelease()
                                            setBit(1 shl 10, false)
                                        }
                                    )
                                }
                                .testTag("xbox_guide_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("X", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = accent)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            XboxCenterHoldBtn("VIEW", (buttonsMask and (1 shl 6)) != 0, accent, "xbox_view") { setBit(1 shl 6, it) }
                            XboxCenterHoldBtn("MENU", (buttonsMask and (1 shl 7)) != 0, accent, "xbox_menu") { setBit(1 shl 7, it) }
                        }

                        if (settings.paddlesEnabled) {
                            val list = if (paddles.size >= 4) paddles.take(4).map { it.label to it.combo } else listOf(
                                "P1" to "A", "P2" to "B", "P3" to "X", "P4" to "Y",
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    list.take(2).forEachIndexed { i, (lbl, target) ->
                                        PaddleHoldChip(lbl, target, accent, "xbox_paddle_$i") {
                                            setBit(buttonNameToBit(target), it)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    list.drop(2).take(2).forEachIndexed { i, (lbl, target) ->
                                        PaddleHoldChip(lbl, target, accent, "xbox_paddle_${i + 2}") {
                                            setBit(buttonNameToBit(target), it)
                                        }
                                    }
                                }
                            }
                        }

                        MonoText(
                            text = "${if (settings.hairTriggerEnabled) "HAIR" else "ANALOG"} • ${settings.pollingRateHz}Hz",
                            color = Color(0xFF6B8A7A),
                        )
                    }

                    // RIGHT WING (Offset!): Colored ABXY Diamond UPPER-RIGHT + RS Stick LOWER-INNER
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 10.dp, top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            HoldXboxFace("Y", XboxY, (buttonsMask and (1 shl 3)) != 0, faceSize, "xbox_y") { setBit(1 shl 3, it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                HoldXboxFace("X", XboxX, (buttonsMask and (1 shl 2)) != 0, faceSize, "xbox_x") { setBit(1 shl 2, it) }
                                Box(modifier = Modifier.size(faceSize * 0.65f))
                                HoldXboxFace("B", XboxB, (buttonsMask and (1 shl 1)) != 0, faceSize, "xbox_b") { setBit(1 shl 1, it) }
                            }
                            HoldXboxFace("A", XboxA, (buttonsMask and (1 shl 0)) != 0, faceSize, "xbox_a") { setBit(1 shl 0, it) }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 6.dp, bottom = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            AnalogStickControl(
                                label = "RS",
                                accent = accent,
                                deadzone = settings.rightDeadzone,
                                size = stickSize,
                                onMove = { x, y -> rx = x; ry = y; dispatch() },
                            )
                            PaddleHoldChip("RS", "CLK", accent, "xbox_rs_clk") { setBit(1 shl 9, it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldXboxFace(
    label: String,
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
            .background(if (active) color.copy(alpha = 0.42f) else color.copy(alpha = 0.14f))
            .border(2.2.dp, color, CircleShape)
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
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun XboxCenterHoldBtn(
    label: String,
    active: Boolean,
    accent: Color,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .width(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.3f) else Color(0xFF16221C))
            .border(1.dp, if (active) accent else Color(0xFF2F453B), RoundedCornerShape(12.dp))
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

@Composable
private fun PaddleHoldChip(
    label: String,
    target: String,
    accent: Color,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .width(86.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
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
        MonoText("$label→$target", color = accent)
    }
}
