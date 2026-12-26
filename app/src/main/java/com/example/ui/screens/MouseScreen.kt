package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ConnectionState
import com.example.data.MouseSettings
import com.example.data.PeripheralType
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar
import com.example.usb.GyroMotionEngine
import kotlin.math.abs
import kotlin.math.roundToInt

private const val GYRO_OWNER_MOUSE = "mouse_screen"

@Composable
fun MouseScreen(
    settings: MouseSettings,
    connectionState: ConnectionState,
    lastPacketHex: String,
    gyroEngine: GyroMotionEngine,
    onSendMouse: (buttons: Int, dx: Int, dy: Int, wheelV: Int, wheelH: Int) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onGyroChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val accent = PeripheralType.MOUSE.accent
    var airMouseActive by remember { mutableStateOf(settings.gyroAirMouse) }
    var touchPos by remember { mutableStateOf<Offset?>(null) }
    var dragLock by remember { mutableStateOf(false) }

    LaunchedEffect(settings.gyroAirMouse) {
        airMouseActive = settings.gyroAirMouse
        if (!settings.gyroAirMouse) {
            gyroEngine.stop(GYRO_OWNER_MOUSE)
        }
    }

    val leftBit = if (settings.leftHandedSwap) 0x02 else 0x01
    val rightBit = if (settings.leftHandedSwap) 0x01 else 0x02

    val currentSettings by rememberUpdatedState(settings)
    val currentDragLock by rememberUpdatedState(dragLock)
    val currentLeftBit by rememberUpdatedState(leftBit)
    val currentSendMouse by rememberUpdatedState(onSendMouse)

    DisposableEffect(airMouseActive, gyroEngine) {
        if (airMouseActive && gyroEngine.isAvailable) {
            gyroEngine.start(GYRO_OWNER_MOUSE) { gx, _, gz ->
                val s = currentSettings
                val scale = s.gyroSensitivity * (s.dpi / 1200f) * 8f
                val dx = (-gz * scale).roundToInt()
                val dy = (-gx * scale).roundToInt()
                if (abs(dx) > 0 || abs(dy) > 0) {
                    currentSendMouse(if (currentDragLock) currentLeftBit else 0, dx, dy, 0, 0)
                }
            }
        } else {
            gyroEngine.stop(GYRO_OWNER_MOUSE)
        }
        onDispose {
            gyroEngine.stop(GYRO_OWNER_MOUSE)
        }
    }

    fun setAirMouse(enabled: Boolean) {
        airMouseActive = enabled
        if (!enabled) {
            gyroEngine.stop(GYRO_OWNER_MOUSE)
        }
        onGyroChanged?.invoke(enabled)
    }

    fun pulseClick(btn: Int) {
        if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSendMouse(btn, 0, 0, 0, 0)
        onSendMouse(0, 0, 0, 0, 0)
    }

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "فأرة USB / لوحة اللمس",
            accent = accent,
            connectionState = connectionState,
            onBack = {
                gyroEngine.stop(GYRO_OWNER_MOUSE)
                onBack()
            },
            onOpenSettings = {
                gyroEngine.stop(GYRO_OWNER_MOUSE)
                onOpenSettings()
            },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Quick control chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = airMouseActive,
                    onClick = { setAirMouse(!airMouseActive) },
                    label = { Text(if (gyroEngine.isAvailable) "فأرة هوائية (Gyro)" else "لا يوجد جيروسكوب") },
                    leadingIcon = {
                        Icon(Icons.Rounded.ScreenRotation, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    enabled = gyroEngine.isAvailable,
                    modifier = Modifier.testTag("mouse_air_toggle"),
                )
                FilterChip(
                    selected = dragLock,
                    onClick = {
                        dragLock = !dragLock
                        onSendMouse(if (dragLock) leftBit else 0, 0, 0, 0, 0)
                    },
                    label = { Text(if (dragLock) "قفل السحب نشط" else "سحب وإفلات") },
                    modifier = Modifier.testTag("mouse_drag_lock"),
                )
                if (settings.leftHandedSwap) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "تبديل الأزرار لليد اليسرى",
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Trackpad + Scroll Wheel Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.5.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                        .pointerInput(settings.tapToClick, settings.leftHandedSwap) {
                            detectTapGestures(
                                onTap = {
                                    if (settings.tapToClick) pulseClick(leftBit)
                                },
                                onDoubleTap = {
                                    pulseClick(leftBit)
                                    pulseClick(leftBit)
                                },
                                onLongPress = {
                                    pulseClick(rightBit)
                                },
                            )
                        }
                        .pointerInput(settings.dpi, settings.acceleration, dragLock) {
                            detectDragGestures(
                                onDragStart = { offset -> touchPos = offset },
                                onDragEnd = { touchPos = null },
                                onDragCancel = { touchPos = null },
                                onDrag = { change, amount ->
                                    change.consume()
                                    touchPos = change.position
                                    val mult = (settings.dpi / 1000f) * settings.acceleration
                                    val dx = (amount.x * mult).roundToInt()
                                    val dy = (amount.y * mult).roundToInt()
                                    if (dx != 0 || dy != 0) {
                                        onSendMouse(if (dragLock) leftBit else 0, dx, dy, 0, 0)
                                    }
                                },
                            )
                        }
                        .testTag("mouse_trackpad"),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 48f
                        var x = step
                        while (x < size.width) {
                            drawLine(accent.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), 1f)
                            x += step
                        }
                        var y = step
                        while (y < size.height) {
                            drawLine(accent.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y), 1f)
                            y += step
                        }
                        touchPos?.let { p ->
                            drawCircle(accent.copy(alpha = 0.25f), radius = 44f, center = p)
                            drawCircle(accent, radius = 10f, center = p)
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "اسحب لتحريك المؤشر",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "نقرة = يسار • مطوّلة = يمين • نقرتان = مزدوج",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }

                // Vertical Scroll Strip
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                        .pointerInput(settings.scrollSpeed, settings.naturalScroll) {
                            detectDragGestures { change, amount ->
                                change.consume()
                                val dir = if (settings.naturalScroll) 1f else -1f
                                val wheel = (amount.y * 0.2f * settings.scrollSpeed * dir).roundToInt()
                                if (wheel != 0) onSendMouse(0, 0, 0, wheel, 0)
                            }
                        }
                        .testTag("mouse_scroll_strip"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        repeat(7) {
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent.copy(alpha = 0.45f)),
                            )
                        }
                    }
                }
            }

            // Mouse Buttons Row (Back/Forward + L / M / R)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MouseButtonBox(
                    label = if (settings.leftHandedSwap) "يمين" else "يسار",
                    accent = accent,
                    modifier = Modifier.weight(1.4f).height(76.dp),
                    testTag = "mouse_left_button",
                    onClick = { pulseClick(leftBit) },
                )
                MouseButtonBox(
                    label = "أوسط",
                    accent = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.weight(0.75f).height(76.dp),
                    testTag = "mouse_middle_button",
                    onClick = { pulseClick(0x04) },
                )
                MouseButtonBox(
                    label = if (settings.leftHandedSwap) "يسار" else "يمين",
                    accent = accent,
                    modifier = Modifier.weight(1.4f).height(76.dp),
                    testTag = "mouse_right_button",
                    onClick = { pulseClick(rightBit) },
                )
            }

            // Back / Forward + live HID hex packet preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MouseButtonBox(
                    label = "السابق",
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(84.dp).height(48.dp),
                    testTag = "mouse_back_btn",
                    onClick = { pulseClick(0x08) },
                )
                MouseButtonBox(
                    label = "التالي",
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(84.dp).height(48.dp),
                    testTag = "mouse_forward_btn",
                    onClick = { pulseClick(0x10) },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    MonoText(
                        text = "PKT: $lastPacketHex",
                        color = accent.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MouseButtonBox(
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
