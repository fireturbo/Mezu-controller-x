package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.PeripheralType
import com.example.data.TransportMode
import com.example.ui.components.MonoText
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalDesignTokens
import com.example.ui.theme.frostedGlass
import com.example.viewmodel.UsbHubUiState
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun GlassDialHub(
    state: UsbHubUiState,
    onOpenPeripheral: (PeripheralType) -> Unit,
    onOpenSettings: (PeripheralType) -> Unit,
    onSelectTransport: (TransportMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onOpenAboutDeveloper: () -> Unit = {},
    hasUnseenUpdate: Boolean,
    onOpenSetup: () -> Unit,
    onAccentChanged: (Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    val modes = PeripheralType.entries
    var selectedIndex by remember {
        mutableIntStateOf(modes.indexOf(state.activePeripheral).coerceAtLeast(0))
    }
    var rotation by remember { mutableFloatStateOf(-selectedIndex * (360f / modes.size)) }
    val step = 360f / modes.size
    val activeMode = modes[selectedIndex]
    val accent by animateColorAsState(activeMode.accent, tween(450), label = "glass_dial_accent")

    LaunchedEffect(activeMode) {
        onAccentChanged(activeMode.accent)
    }

    fun selectMode(index: Int) {
        if (index == selectedIndex) return
        val target = -index * step
        var delta = (target - rotation) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        rotation += delta
        selectedIndex = index
    }

    val animatedRotation by animateFloatAsState(
        targetValue = rotation,
        animationSpec = tween(720, easing = CubicBezierEasing(0.34f, 1.25f, 0.64f, 1f)),
        label = "glass_dial_rotation",
    )

    val borderWidth = tokens.borderWidthDp.dp
    val shadow = tokens.shadowElevationDp.dp.coerceAtLeast(4.dp)
    val cardRadius = tokens.cornerRadiusDp.dp.coerceAtLeast(12.dp)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = tokens.spacingUnitDp.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenSetup)
                    .testTag("hero_usb_banner"),
            ) {
                Text(
                    text = "Mezu Controller X",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(2.dp))
                StatusPill(state = state.connectionState)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (hasUnseenUpdate) {
                    Surface(
                        onClick = onOpenUpdates,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("hub_updates_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = "يتوفر تحديث جديد",
                                tint = Color(0xFF06131C),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "تحديث",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF06131C),
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = onOpenUpdates,
                        modifier = Modifier
                            .frostedGlass(CircleShape, borderWidth = borderWidth, shadowElevation = 0.dp)
                            .testTag("hub_updates_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "التحقق من التحديثات",
                            tint = Color.White,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onOpenDownloads,
                    modifier = Modifier
                        .frostedGlass(CircleShape, borderWidth = borderWidth, shadowElevation = 0.dp)
                        .testTag("hub_downloads_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "التحميلات",
                        tint = Color.White,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .frostedGlass(CircleShape, borderWidth = borderWidth, shadowElevation = 0.dp)
                        .testTag("hub_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "تحديث حالة USB",
                        tint = Color.White,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onOpenAppearance,
                    modifier = Modifier
                        .frostedGlass(CircleShape, borderWidth = borderWidth, shadowElevation = 0.dp)
                        .testTag("hub_appearance_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "المظهر والتخصيص",
                        tint = Color.White,
                    )
                }
            }
        }

        // Frosted Pill Selector
        GlassPillMenu(
            modes = modes,
            selectedIndex = selectedIndex,
            accent = accent,
            borderWidth = borderWidth,
            onSelect = ::selectMode,
        )

        // Responsive Rotating Dial
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val dialSize = maxWidth.coerceAtMost(316.dp)
            GlassRotatingDial(
                modes = modes,
                selectedIndex = selectedIndex,
                rotation = animatedRotation,
                step = step,
                accent = accent,
                activeMode = activeMode,
                dialSize = dialSize,
                borderWidth = borderWidth,
                shadowElevation = shadow,
                onSelect = ::selectMode,
            )
        }

        // Active Peripheral Frosted Detail Card
        AnimatedContent(
            targetState = activeMode,
            transitionSpec = {
                (fadeIn(tween(260)) + slideInVertically { it / 5 }) togetherWith fadeOut(tween(180))
            },
            label = "glass_detail_card",
        ) { mode ->
            val summary = state.settingsFor(mode).summaryBadge()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .frostedGlass(
                        shape = RoundedCornerShape(cardRadius),
                        tint = mode.accent,
                        borderWidth = borderWidth,
                        shadowElevation = shadow,
                    )
                    .padding(tokens.spacingUnitDp.dp.coerceAtLeast(14.dp)),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .shadow(10.dp, RoundedCornerShape(16.dp), clip = false, ambientColor = mode.accent, spotColor = mode.accent)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(mode.accent.copy(alpha = 0.34f), mode.accent.copy(alpha = 0.12f))
                                )
                            )
                            .border(
                                1.dp,
                                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.46f), mode.accent.copy(alpha = 0.4f))),
                                RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(mode.icon, contentDescription = null, tint = mode.accent, modifier = Modifier.size(28.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(mode.accent.copy(alpha = 0.18f))
                                .border(1.dp, mode.accent.copy(alpha = 0.38f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = mode.accent,
                                maxLines = 1,
                            )
                        }
                        IconButton(
                            onClick = { onOpenSettings(mode) },
                            modifier = Modifier.testTag("peripheral_card_${mode.id.lowercase()}_settings"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "إعدادات ${mode.titleAr}",
                                tint = Color.White.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = mode.titleAr,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Text(
                        text = mode.subtitleAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }

                Button(
                    onClick = { onOpenPeripheral(mode) },
                    shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(8f, 16f).dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = mode.accent,
                        contentColor = Color(0xFF06131C),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("peripheral_card_${mode.id.lowercase()}"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "فتح ${mode.titleAr}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }

        // Compact Transport Mode Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .frostedGlass(RoundedCornerShape(16.dp), borderWidth = borderWidth, shadowElevation = 0.dp)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TransportMode.entries.forEach { mode ->
                val selected = state.transportMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) accent.copy(alpha = 0.24f) else Color.Transparent
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) accent.copy(alpha = 0.55f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelectTransport(mode) }
                        .padding(vertical = 8.dp, horizontal = 6.dp)
                        .testTag("transport_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.labelAr,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .frostedGlass(RoundedCornerShape(16.dp), borderWidth = borderWidth, shadowElevation = 0.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenAboutDeveloper)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("hub_about_developer_card"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = "عن المطور",
                tint = accent,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "عن المطور",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
                Text(
                    text = "Mezo Tek • حسابات التواصل",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun GlassPillMenu(
    modes: List<PeripheralType>,
    selectedIndex: Int,
    accent: Color,
    borderWidth: androidx.compose.ui.unit.Dp,
    onSelect: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        listState.animateScrollToItem(selectedIndex)
    }

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlass(RoundedCornerShape(50), borderWidth = borderWidth, shadowElevation = 0.dp),
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(modes) { index, mode ->
            val active = index == selectedIndex
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (active) {
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.48f), mode.accent.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.03f))
                            )
                        }
                    )
                    .border(
                        1.dp,
                        if (active) mode.accent.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.14f),
                        RoundedCornerShape(50),
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = mode.icon,
                    contentDescription = null,
                    tint = mode.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = mode.titleAr.replace("ذراع ", "").replace(" USB", ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
                if (active) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassRotatingDial(
    modes: List<PeripheralType>,
    selectedIndex: Int,
    rotation: Float,
    step: Float,
    accent: Color,
    activeMode: PeripheralType,
    dialSize: androidx.compose.ui.unit.Dp,
    borderWidth: androidx.compose.ui.unit.Dp,
    shadowElevation: androidx.compose.ui.unit.Dp,
    onSelect: (Int) -> Unit,
) {
    val orbitRadiusDp = dialSize * 0.39f
    val orbitRadiusPx = with(LocalDensity.current) { orbitRadiusDp.toPx() }
    val innerRingSize = dialSize * 0.66f
    val centerDiscSize = dialSize * 0.45f

    Box(
        modifier = Modifier
            .size(dialSize)
            .frostedGlass(
                shape = CircleShape,
                tint = accent,
                borderWidth = borderWidth,
                shadowElevation = shadowElevation,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle diagonal glass highlight
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Transparent),
                        start = Offset.Zero,
                        end = Offset(520f, 520f),
                    )
                ),
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            rotate(rotation) {
                for (i in 0 until 60) {
                    val angleRad = Math.toRadians(i * 6.0)
                    val outer = size.minDimension / 2f - 14f
                    val inner = outer - if (i % 5 == 0) 15f else 7f
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 5 == 0) 0.32f else 0.18f),
                        start = Offset(
                            center.x + (outer * cos(angleRad)).toFloat(),
                            center.y + (outer * sin(angleRad)).toFloat(),
                        ),
                        end = Offset(
                            center.x + (inner * cos(angleRad)).toFloat(),
                            center.y + (inner * sin(angleRad)).toFloat(),
                        ),
                        strokeWidth = if (i % 5 == 0) 2.5f else 1.5f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(innerRingSize)
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
        )

        modes.forEachIndexed { index, mode ->
            val angleRad = Math.toRadians((-90f + index * step + rotation).toDouble())
            val active = index == selectedIndex
            val visualSize by animateDpAsState(
                targetValue = if (active) 56.dp else 46.dp,
                animationSpec = tween(320),
                label = "dial_orb_size_$index",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            (orbitRadiusPx * cos(angleRad)).roundToInt(),
                            (orbitRadiusPx * sin(angleRad)).roundToInt(),
                        )
                    }
                    .minimumInteractiveComponentSize()
                    .size(visualSize)
                    .shadow(
                        elevation = if (active) 12.dp else 4.dp,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = if (active) mode.accent else Color.Black,
                        spotColor = if (active) mode.accent else Color.Black,
                    )
                    .clip(CircleShape)
                    .background(
                        if (active) {
                            Brush.verticalGradient(listOf(mode.accent.copy(alpha = 0.45f), mode.accent.copy(alpha = 0.20f)))
                        } else {
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.16f)))
                        }
                    )
                    .border(
                        1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.52f), Color.White.copy(alpha = 0.10f))),
                        CircleShape,
                    )
                    .clickable { onSelect(index) }
                    .testTag("glass_dial_item_${mode.id.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = mode.icon,
                    contentDescription = mode.titleAr,
                    tint = if (active) Color.White else mode.accent,
                    modifier = Modifier.size(if (active) 26.dp else 22.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .size(centerDiscSize)
                .frostedGlass(CircleShape, borderWidth = 1.dp, shadowElevation = 4.dp)
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = activeMode.titleAr,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}
