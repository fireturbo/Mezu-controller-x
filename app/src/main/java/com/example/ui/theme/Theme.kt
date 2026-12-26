package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private fun contrastingContent(bg: Color): Color =
    if (bg.luminance() > 0.42f) Color(0xFF14171A) else Color(0xFFF6F7F8)

@Composable
private fun animatedScheme(settings: AppearanceSettings): ColorScheme {
    val preset = settings.preset
    val spec = remember { tween<Color>(durationMillis = 280) }
    val rawPrimary = parseHexColor(settings.primaryOverrideHex, preset.primary)
    val rawSecondary = parseHexColor(settings.secondaryOverrideHex, preset.secondary)

    val primary by animateColorAsState(rawPrimary, spec, label = "theme_primary")
    val secondary by animateColorAsState(rawSecondary, spec, label = "theme_secondary")
    val background by animateColorAsState(preset.background, spec, label = "theme_bg")
    val surface by animateColorAsState(preset.surface, spec, label = "theme_surface")
    val surfaceAlt by animateColorAsState(preset.surfaceAlt, spec, label = "theme_surface_alt")
    val surfaceHigh by animateColorAsState(preset.surfaceHigh, spec, label = "theme_surface_high")
    val outline by animateColorAsState(preset.outline, spec, label = "theme_outline")
    val outlineVariant by animateColorAsState(preset.outlineVariant, spec, label = "theme_outline_var")
    val onBg by animateColorAsState(preset.textPrimary, spec, label = "theme_on_bg")
    val onVar by animateColorAsState(preset.textSecondary, spec, label = "theme_on_var")
    val error by animateColorAsState(preset.error, spec, label = "theme_error")

    val primaryContainer = primary.copy(alpha = if (preset.isDark) 0.20f else 0.14f)
    val secondaryContainer = secondary.copy(alpha = if (preset.isDark) 0.20f else 0.14f)
    val onPrimary = contrastingContent(rawPrimary)
    val onSecondary = contrastingContent(rawSecondary)

    return if (preset.isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = primary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = secondary,
            tertiary = preset.tertiary,
            onTertiary = contrastingContent(preset.tertiary),
            background = background,
            onBackground = onBg,
            surface = surface,
            onSurface = onBg,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = onVar,
            surfaceContainerLowest = background,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceAlt,
            surfaceContainerHigh = surfaceHigh,
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = primary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = secondary,
            tertiary = preset.tertiary,
            onTertiary = contrastingContent(preset.tertiary),
            background = background,
            onBackground = onBg,
            surface = surface,
            onSurface = onBg,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = onVar,
            surfaceContainerLowest = surface,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceAlt,
            surfaceContainerHigh = surfaceHigh,
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
            onError = Color.White,
        )
    }
}

@Composable
fun UsbHubTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val colorScheme = animatedScheme(appearance)
    val radius = appearance.cornerRadiusDp.coerceIn(0f, 24f)
    val shapes = remember(radius) {
        Shapes(
            small = RoundedCornerShape((radius * 0.6f).dp),
            medium = RoundedCornerShape(radius.dp),
            large = RoundedCornerShape((radius * 1.25f).coerceAtMost(28f).dp),
            extraLarge = RoundedCornerShape((radius * 1.5f).coerceAtMost(32f).dp),
        )
    }
    val typography = remember(appearance.fontScale) { buildAppTypography(appearance.fontScale) }
    val tokens = remember(
        appearance.cornerRadiusDp,
        appearance.fontScale,
        appearance.spacingUnitDp,
        appearance.shadowElevationDp,
        appearance.borderWidthDp,
        appearance.preset.isGlass,
    ) {
        DesignTokens(
            cornerRadiusDp = appearance.cornerRadiusDp,
            fontScale = appearance.fontScale,
            spacingUnitDp = appearance.spacingUnitDp,
            shadowElevationDp = appearance.shadowElevationDp,
            borderWidthDp = appearance.borderWidthDp,
            isGlass = appearance.preset.isGlass,
        )
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalDesignTokens provides tokens,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}
