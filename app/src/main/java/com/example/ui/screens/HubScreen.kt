package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PeripheralType
import com.example.data.TransportMode
import com.example.ui.components.HardwareActionTile
import com.example.ui.components.MetricBadge
import com.example.ui.components.MonoText
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalDesignTokens
import com.example.viewmodel.UsbHubUiState

@Composable
fun HubScreen(
    state: UsbHubUiState,
    isWideScreen: Boolean,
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
    onGlassAccentChanged: (Color) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = LocalDesignTokens.current
    if (tokens.isGlass) {
        GlassDialHub(
            state = state,
            onOpenPeripheral = onOpenPeripheral,
            onOpenSettings = onOpenSettings,
            onSelectTransport = onSelectTransport,
            onRefresh = onRefresh,
            onOpenAppearance = onOpenAppearance,
            onOpenUpdates = onOpenUpdates,
            onOpenDownloads = onOpenDownloads,
            onOpenAboutDeveloper = onOpenAboutDeveloper,
            hasUnseenUpdate = hasUnseenUpdate,
            onOpenSetup = onOpenSetup,
            onAccentChanged = onGlassAccentChanged,
            modifier = modifier,
        )
        return
    }

    val gridGap = (tokens.spacingUnitDp * 0.85f).coerceIn(8f, 20f).dp
    val cardRadius = tokens.cornerRadiusDp.dp
    val heroShape = RoundedCornerShape((tokens.cornerRadiusDp * 1.25f).coerceIn(0f, 24f).dp)
    val borderWidth = tokens.borderWidthDp.dp
    val shadow = tokens.shadowElevationDp.dp

    LazyVerticalGrid(
        columns = GridCells.Fixed(if (isWideScreen) 3 else 2),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = tokens.spacingUnitDp.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(gridGap),
        verticalArrangement = Arrangement.spacedBy(gridGap),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(heroShape)
                    .then(
                        if (borderWidth > 0.dp) {
                            Modifier.border(borderWidth, MaterialTheme.colorScheme.outlineVariant, heroShape)
                        } else Modifier
                    )
                    .clickable(onClick = onOpenSetup)
                    .testTag("hero_usb_banner"),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_usb_hub_hero_1797920311049),
                    contentDescription = "هاتف متصل بكابل USB بحاسوب مكتبي",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF0B0E14).copy(alpha = 0.25f),
                                    Color(0xFF0B0E14).copy(alpha = 0.88f),
                                )
                            )
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(state = state.connectionState)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (hasUnseenUpdate) {
                                Surface(
                                    onClick = onOpenUpdates,
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondary,
                                    border = BorderStroke(1.5.dp, Color(0xFF0B0E14)),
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
                                    modifier = Modifier.testTag("hub_updates_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdate,
                                        contentDescription = "التحقق من التحديثات",
                                        tint = Color.White,
                                    )
                                }
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("hub_refresh_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "تحديث حالة USB",
                                    tint = Color.White,
                                )
                            }
                            IconButton(
                                onClick = onOpenAppearance,
                                modifier = Modifier.testTag("hub_appearance_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "المظهر والتخصيص",
                                    tint = Color.White,
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Mezu Controller X",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                        )
                        Text(
                            text = "تحكم مباشر عبر كابل واحد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFD8DFE6),
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            val modeShape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(0f, 18f).dp)
            Surface(
                shape = RoundedCornerShape(cardRadius),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = shadow,
                border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(tokens.spacingUnitDp.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "حالة الاتصال",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = if (state.hardware.isUsbCablePlugged) "متصل" else "غير متصل",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (state.hardware.isUsbCablePlugged) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TransportMode.entries.forEach { mode ->
                            val selected = state.transportMode == mode
                            Surface(
                                shape = modeShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.25.dp else borderWidth.coerceAtMost(1.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(modeShape)
                                    .clickable { onSelectTransport(mode) }
                                    .testTag("transport_${mode.name.lowercase()}"),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = mode.labelAr,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricBadge(
                            label = "الطاقة",
                            value = "${state.hardware.batteryLevelPct}%",
                            accent = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        MetricBadge(
                            label = "حالة الاتصال",
                            value = if (state.connectionState.name == "CONNECTED" || state.connectionState.name == "ROOT_ACTIVE") "متصل" else "جاهز",
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(
                onClick = onOpenDownloads,
                shape = RoundedCornerShape(cardRadius),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = shadow,
                border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hub_downloads_card"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "التحميلات",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "التحميلات",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "تحميل الفيديو والصوت MP3 بجودات متعددة",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "الأجهزة الطرفية",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "7 أجهزة",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 7 Peripheral Tiles
        items(PeripheralType.entries, key = { it.id }) { type ->
            val summary = state.settingsFor(type).summaryBadge()
            HardwareActionTile(
                title = type.titleAr,
                subtitle = type.subtitleAr,
                accent = type.accent,
                badge = summary,
                onClick = { onOpenPeripheral(type) },
                onSettingsClick = { onOpenSettings(type) },
                testTag = "peripheral_card_${type.id.lowercase()}",
            ) {
                Icon(
                    imageVector = type.icon,
                    contentDescription = type.titleAr,
                    tint = type.accent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(
                onClick = onOpenAboutDeveloper,
                shape = RoundedCornerShape(cardRadius),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = shadow,
                border = if (borderWidth > 0.dp) BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hub_about_developer_card"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = "عن المطور",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "عن المطور",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Mezo Tek • حسابات التواصل والدعم",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
