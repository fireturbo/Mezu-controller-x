package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.ConnectionState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDesignTokens
import kotlin.math.hypot

@Composable
fun MonoText(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
            modifier = modifier,
        )
    }
}

@Composable
fun StatusPill(
    state: ConnectionState,
    modifier: Modifier = Modifier,
) {
    val color by animateColorAsState(
        targetValue = when (state) {
            ConnectionState.CONNECTED, ConnectionState.ROOT_ACTIVE -> MaterialTheme.colorScheme.secondary
            ConnectionState.LISTENING -> MaterialTheme.colorScheme.primary
            ConnectionState.ERROR -> MaterialTheme.colorScheme.error
            ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "status_pill_color",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = state.labelAr,
            color = color,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
fun PeripheralHeaderBar(
    title: String,
    accent: Color,
    connectionState: ConnectionState,
    telemetryText: String = "",
    onBack: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    val border = tokens.borderWidthDp.dp
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = (tokens.shadowElevationDp * 0.4f).dp,
        border = if (border > 0.dp) BorderStroke(border.coerceAtMost(1.dp), MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("header_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "رجوع",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = connectionState.labelAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_device_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "إعدادات الجهاز",
                    tint = accent,
                )
            }
        }
    }
}

@Composable
fun AnalogStickControl(
    label: String,
    accent: Color,
    deadzone: Float = 0.08f,
    size: Dp = 132.dp,
    onMove: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainerLowest,
                        )
                    )
                )
                .border(
                    width = if (isActive) 2.dp else 1.5.dp,
                    color = if (isActive) accent else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                )
                .pointerInput(deadzone) {
                    val maxRadius = (size.toPx() / 2f) * 0.62f
                    detectDragGestures(
                        onDragStart = { isActive = true },
                        onDragEnd = {
                            isActive = false
                            knobOffset = Offset.Zero
                            onMove(0f, 0f)
                        },
                        onDragCancel = {
                            isActive = false
                            knobOffset = Offset.Zero
                            onMove(0f, 0f)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val next = knobOffset + dragAmount
                            val dist = hypot(next.x, next.y)
                            val clamped = if (dist > maxRadius) {
                                Offset(next.x / dist * maxRadius, next.y / dist * maxRadius)
                            } else next
                            knobOffset = clamped
                            val normX = (clamped.x / maxRadius).coerceIn(-1f, 1f)
                            val normY = (clamped.y / maxRadius).coerceIn(-1f, 1f)
                            val mag = hypot(normX, normY)
                            if (mag < deadzone) onMove(0f, 0f) else onMove(normX, normY)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val baseRadius = this.size.minDimension / 2f
                // Inner deadzone guide ring
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = baseRadius * deadzone.coerceIn(0.05f, 0.35f) * 0.8f,
                    center = center,
                    style = Stroke(width = 1.5f),
                )
                // Crosshair ticks
                drawLine(
                    color = accent.copy(alpha = 0.16f),
                    start = Offset(center.x, 14f),
                    end = Offset(center.x, this.size.height - 14f),
                    strokeWidth = 1f,
                )
                drawLine(
                    color = accent.copy(alpha = 0.16f),
                    start = Offset(14f, center.y),
                    end = Offset(this.size.width - 14f, center.y),
                    strokeWidth = 1f,
                )
                // Thumb cap
                val capCenter = center + knobOffset
                drawCircle(
                    color = if (isActive) accent.copy(alpha = 0.3f) else Color.Black.copy(alpha = 0.35f),
                    radius = baseRadius * 0.42f,
                    center = capCenter,
                )
                drawCircle(
                    color = if (isActive) accent else Color(0xFF334155),
                    radius = baseRadius * 0.36f,
                    center = capCenter,
                    style = Stroke(width = 3f),
                )
                drawCircle(
                    color = Color(0xFF1E293B),
                    radius = baseRadius * 0.33f,
                    center = capCenter,
                )
                drawCircle(
                    color = accent.copy(alpha = if (isActive) 0.9f else 0.45f),
                    radius = baseRadius * 0.1f,
                    center = capCenter,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        MonoText(
            text = label,
            color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SparklineChart(
    rxData: List<Float>,
    txData: List<Float>,
    rxColor: Color,
    txColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val maxVal = (rxData.maxOrNull() ?: 0f).coerceAtLeast(txData.maxOrNull() ?: 0f).coerceAtLeast(10f)
        val w = size.width
        val h = size.height
        val count = rxData.size.coerceAtLeast(2)

        // Subtle gridlines
        for (i in 1..3) {
            val y = h * i / 4f
            drawLine(
                color = Color(0xFF263042).copy(alpha = 0.7f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
        }

        fun drawSeries(values: List<Float>, color: Color) {
            if (values.size < 2) return
            val path = Path()
            val fillPath = Path()
            values.forEachIndexed { idx, v ->
                val x = w * idx / (count - 1).toFloat()
                val y = h - (v / maxVal).coerceIn(0f, 1f) * (h * 0.9f)
                if (idx == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent)),
            )
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 3f, cap = StrokeCap.Round),
            )
        }

        drawSeries(rxData, rxColor)
        drawSeries(txData, txColor)
    }
}

@Composable
fun MetricBadge(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    val shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.8f).coerceIn(0f, 20f).dp)
    val animatedAccent by animateColorAsState(accent, tween(220), label = "metric_accent")
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (tokens.borderWidthDp > 0f) BorderStroke(tokens.borderWidthDp.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = (tokens.spacingUnitDp * 0.85f).coerceIn(8f, 18f).dp,
                vertical = (tokens.spacingUnitDp * 0.65f).coerceIn(6f, 14f).dp,
            ),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = animatedAccent,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun HardwareActionTile(
    title: String,
    subtitle: String,
    accent: Color,
    badge: String,
    onClick: () -> Unit,
    onSettingsClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit,
) {
    val tokens = LocalDesignTokens.current
    val cardShape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val iconShape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(0f, 16f).dp)
    val badgeShape = RoundedCornerShape((tokens.cornerRadiusDp * 0.48f).coerceIn(0f, 12f).dp)
    val tilePad = tokens.spacingUnitDp.dp
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = tokens.shadowElevationDp.dp,
        border = if (tokens.borderWidthDp > 0f) BorderStroke(tokens.borderWidthDp.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Column(modifier = Modifier.padding(tilePad)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(iconShape)
                        .background(accent.copy(alpha = 0.12f))
                        .border(1.dp, accent.copy(alpha = 0.28f), iconShape),
                    contentAlignment = Alignment.Center,
                ) {
                    iconContent()
                }
                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier.testTag("${testTag}_settings"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "إعدادات $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .clip(badgeShape)
                    .background(accent.copy(alpha = 0.10f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    maxLines = 1,
                )
            }
        }
    }
}
