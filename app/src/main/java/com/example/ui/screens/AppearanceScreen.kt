package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.components.MonoText
import com.example.ui.theme.AppThemePreset
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.LocalDesignTokens
import com.example.ui.theme.colorToHex
import com.example.ui.theme.parseHexColor
import kotlin.math.roundToInt

private enum class CustomizationTab(val labelAr: String, val icon: ImageVector) {
    SHAPES("الأشكال", Icons.Rounded.RoundedCorner),
    SIZES("الأحجام", Icons.Rounded.FormatSize),
    COLORS("الألوان", Icons.Rounded.Palette),
    EFFECTS("التأثيرات", Icons.Rounded.Layers),
}

private val PrimarySwatchHexes = listOf(
    "#2D5F6E",
    "#6EA8B8",
    "#4FA8B8",
    "#83A578",
    "#D68863",
    "#7A8EB8",
    "#A67C94",
    "#9E8C64",
)

private val SecondarySwatchHexes = listOf(
    "#4F6F64",
    "#7BA891",
    "#70B8A0",
    "#B8936C",
    "#C98B9A",
    "#8EA0B2",
    "#9A8EB5",
    "#6F989E",
)

@Composable
fun AppearanceScreen(
    appearance: AppearanceSettings,
    onSelectPreset: (AppThemePreset) -> Unit,
    onUpdateAppearance: (AppearanceSettings) -> Unit,
    onResetToThemeDefaults: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    val radius = tokens.cornerRadiusDp.dp
    val pad = tokens.spacingUnitDp.dp
    val border = tokens.borderWidthDp.dp
    val elevation = tokens.shadowElevationDp.dp
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "المظهر والتخصيص",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "تغييرات حية تُحفظ تلقائياً",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onResetToThemeDefaults,
                    modifier = Modifier.testTag("appearance_reset_top"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "إعادة ضبط الثيم",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(pad.coerceAtLeast(10.dp)),
        ) {
            // Live Preview Card
            item {
                LiveAppearancePreview(
                    presetName = appearance.preset.labelAr,
                    cornerRadius = radius,
                    padding = pad,
                    borderWidth = border,
                    shadowElevation = elevation,
                )
            }

            // 5 Theme Presets Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "القوالب الجاهزة",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${AppThemePreset.entries.size} ثيمات",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(AppThemePreset.entries, key = { it.id }) { preset ->
                            ThemePresetCard(
                                preset = preset,
                                selected = appearance.themeId == preset.id,
                                onClick = { onSelectPreset(preset) },
                            )
                        }
                    }
                }
            }

            // 4-Tab Segmented Switcher
            item {
                val tabShape = RoundedCornerShape(radius.coerceIn(6.dp, 18.dp))
                Surface(
                    shape = tabShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CustomizationTab.entries.forEachIndexed { index, tab ->
                            val isSelected = selectedTab == index
                            val bgColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                animationSpec = tween(220),
                                label = "tab_bg_$index",
                            )
                            val fgColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(220),
                                label = "tab_fg_$index",
                            )
                            val pillShape = RoundedCornerShape((radius * 0.75f).coerceIn(4.dp, 14.dp))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(pillShape)
                                    .background(bgColor)
                                    .clickable { selectedTab = index }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("appearance_tab_${tab.name.lowercase()}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        tint = fgColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = tab.labelAr,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = fgColor,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active Tab Controls
            item {
                val cardShape = RoundedCornerShape(radius)
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = elevation,
                    border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(pad),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (CustomizationTab.entries[selectedTab]) {
                            CustomizationTab.SHAPES -> {
                                TokenSliderControl(
                                    label = "نصف قطر الزوايا",
                                    valueText = "${appearance.cornerRadiusDp.roundToInt()} dp",
                                    value = appearance.cornerRadiusDp,
                                    range = 0f..24f,
                                    steps = 23,
                                    testTag = "slider_corner_radius",
                                    onValueChange = {
                                        onUpdateAppearance(appearance.copy(cornerRadiusDp = it))
                                    },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(
                                        "حاد" to 2f,
                                        "متوازن" to 12f,
                                        "ناعم" to 20f,
                                    ).forEach { (label, presetRadius) ->
                                        val isActive = kotlin.math.abs(appearance.cornerRadiusDp - presetRadius) < 1f
                                        Surface(
                                            shape = RoundedCornerShape(presetRadius.dp),
                                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(presetRadius.dp))
                                                .clickable {
                                                    onUpdateAppearance(appearance.copy(cornerRadiusDp = presetRadius))
                                                },
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(vertical = 10.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            CustomizationTab.SIZES -> {
                                TokenSliderControl(
                                    label = "حجم الخط الأساسي",
                                    valueText = "${(appearance.fontScale * 100f).roundToInt()}%",
                                    value = appearance.fontScale,
                                    range = 0.85f..1.20f,
                                    steps = 6,
                                    testTag = "slider_font_scale",
                                    onValueChange = {
                                        onUpdateAppearance(appearance.copy(fontScale = it))
                                    },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                TokenSliderControl(
                                    label = "المسافات والحشوة الداخلية",
                                    valueText = "${appearance.spacingUnitDp.roundToInt()} dp",
                                    value = appearance.spacingUnitDp,
                                    range = 8f..24f,
                                    steps = 15,
                                    testTag = "slider_spacing",
                                    onValueChange = {
                                        onUpdateAppearance(appearance.copy(spacingUnitDp = it))
                                    },
                                )
                            }

                            CustomizationTab.COLORS -> {
                                ColorEditorSection(
                                    title = "اللون الأساسي",
                                    defaultColor = appearance.preset.primary,
                                    overrideHex = appearance.primaryOverrideHex,
                                    swatches = PrimarySwatchHexes,
                                    testTagPrefix = "primary",
                                    onSelectHex = { hex ->
                                        onUpdateAppearance(appearance.copy(primaryOverrideHex = hex))
                                    },
                                    onReset = {
                                        onUpdateAppearance(appearance.copy(primaryOverrideHex = null))
                                    },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                ColorEditorSection(
                                    title = "اللون الثانوي",
                                    defaultColor = appearance.preset.secondary,
                                    overrideHex = appearance.secondaryOverrideHex,
                                    swatches = SecondarySwatchHexes,
                                    testTagPrefix = "secondary",
                                    onSelectHex = { hex ->
                                        onUpdateAppearance(appearance.copy(secondaryOverrideHex = hex))
                                    },
                                    onReset = {
                                        onUpdateAppearance(appearance.copy(secondaryOverrideHex = null))
                                    },
                                )
                            }

                            CustomizationTab.EFFECTS -> {
                                TokenSliderControl(
                                    label = "كثافة الظل والارتفاع",
                                    valueText = "${appearance.shadowElevationDp.roundToInt()} dp",
                                    value = appearance.shadowElevationDp,
                                    range = 0f..12f,
                                    steps = 11,
                                    testTag = "slider_shadow",
                                    onValueChange = {
                                        onUpdateAppearance(appearance.copy(shadowElevationDp = it))
                                    },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                TokenSliderControl(
                                    label = "سمك الحدود",
                                    valueText = String.format("%.1f dp", appearance.borderWidthDp),
                                    value = appearance.borderWidthDp,
                                    range = 0f..2.5f,
                                    steps = 9,
                                    testTag = "slider_border_width",
                                    onValueChange = {
                                        onUpdateAppearance(appearance.copy(borderWidthDp = it))
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Reset All Button
            item {
                OutlinedButton(
                    onClick = onResetToThemeDefaults,
                    shape = RoundedCornerShape(radius),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("appearance_reset_all"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "إعادة التعيين للافتراضي",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun LiveAppearancePreview(
    presetName: String,
    cornerRadius: androidx.compose.ui.unit.Dp,
    padding: androidx.compose.ui.unit.Dp,
    borderWidth: androidx.compose.ui.unit.Dp,
    shadowElevation: androidx.compose.ui.unit.Dp,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = shadowElevation,
        border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_live_preview"),
    ) {
        Column(
            modifier = Modifier.padding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "معاينة مباشرة",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "الثيم النشط: $presetName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "متصل",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape((cornerRadius * 0.7f).coerceAtLeast(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "إجراء أساسي",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape((cornerRadius * 0.7f).coerceAtLeast(2.dp)),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.outline) else null,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "عنصر ثانوي",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePresetCard(
    preset: AppThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(220),
        label = "preset_border_${preset.id}",
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = preset.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        modifier = Modifier
            .width(126.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("theme_preset_${preset.id}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(preset.primary),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(preset.secondary),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(preset.background)
                            .border(0.75.dp, preset.outline, CircleShape),
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(preset.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "مُفعّل",
                            tint = preset.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
            Column {
                Text(
                    text = preset.labelAr,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = preset.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = preset.subtitleAr,
                    style = MaterialTheme.typography.labelSmall,
                    color = preset.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TokenSliderControl(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    testTag: String,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            MonoText(
                text = valueText,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun ColorEditorSection(
    title: String,
    defaultColor: Color,
    overrideHex: String?,
    swatches: List<String>,
    testTagPrefix: String,
    onSelectHex: (String) -> Unit,
    onReset: () -> Unit,
) {
    val activeColor = parseHexColor(overrideHex, defaultColor)
    val activeHex = overrideHex?.uppercase() ?: colorToHex(defaultColor)
    var hexInput by remember(activeHex) { mutableStateOf(activeHex) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(activeColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            TextButton(
                onClick = onReset,
                enabled = overrideHex != null,
                modifier = Modifier.testTag("reset_${testTagPrefix}_color"),
            ) {
                Text(text = "إعادة تعيين")
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(swatches, key = { it }) { hex ->
                val swatchColor = parseHexColor(hex, defaultColor)
                val isSelected = activeHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onSelectHex(hex) }
                        .testTag("swatch_${testTagPrefix}_${hex.removePrefix("#")}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "لون محدد",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().take(7)
                        hexInput = cleaned
                        val normalized = if (cleaned.startsWith("#")) cleaned else "#$cleaned"
                        if (Regex("^#[0-9A-F]{6}$").matches(normalized)) {
                            onSelectHex(normalized)
                        }
                    },
                    label = { Text("HEX") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hex_input_$testTagPrefix"),
                )
            }
            MonoText(
                text = if (overrideHex == null) "تلقائي" else "مخصص",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
