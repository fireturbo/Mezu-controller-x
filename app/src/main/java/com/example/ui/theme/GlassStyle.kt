package com.example.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reusable frosted-glass surface styling compatible with API 24+ without external blur libraries.
 */
fun Modifier.frostedGlass(
    shape: Shape,
    tint: Color = Color.White,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 10.dp,
): Modifier {
    val withShadow = if (shadowElevation > 0.dp) {
        this.shadow(shadowElevation, shape, clip = false)
    } else {
        this
    }
    val layered = withShadow
        .clip(shape)
        .background(tint.copy(alpha = 0.08f))
        .background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.14f),
                    Color.White.copy(alpha = 0.04f),
                    Color.Black.copy(alpha = 0.18f),
                )
            )
        )
    return if (borderWidth > 0.dp) {
        layered.border(
            width = borderWidth,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.44f),
                    Color.White.copy(alpha = 0.10f),
                    Color.Black.copy(alpha = 0.28f),
                )
            ),
            shape = shape,
        )
    } else {
        layered
    }
}

/**
 * Smooth radial-gradient ambient backdrop that gives frosted glass surfaces depth on all Android API levels.
 */
@Composable
fun GlassAmbientBackdrop(
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(Color(0xFF060A12))) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.08f),
                    radius = w * 0.78f,
                ),
                center = Offset(w * 0.88f, h * 0.08f),
                radius = w * 0.78f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF3B82F6).copy(alpha = 0.26f), Color.Transparent),
                    center = Offset(w * 0.08f, h * 0.46f),
                    radius = w * 0.72f,
                ),
                center = Offset(w * 0.08f, h * 0.46f),
                radius = w * 0.72f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFA78BFA).copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(w * 0.82f, h * 0.90f),
                    radius = w * 0.80f,
                ),
                center = Offset(w * 0.82f, h * 0.90f),
                radius = w * 0.80f,
            )
        }
    }
}
