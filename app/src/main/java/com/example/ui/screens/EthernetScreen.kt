package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ConnectionState
import com.example.data.EthernetSettings
import com.example.data.PeripheralType
import com.example.ui.components.MetricBadge
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar
import com.example.ui.components.SparklineChart
import com.example.usb.EthernetMonitor
import com.example.usb.EthernetTelemetry

@Composable
fun EthernetScreen(
    settings: EthernetSettings,
    telemetry: EthernetTelemetry,
    connectionState: ConnectionState,
    onRunPing: (String) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accent = PeripheralType.ETHERNET.accent
    var pingHost by remember(telemetry.lastPingHost) { mutableStateOf(telemetry.lastPingHost) }

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "كابل إيثرنت USB (${settings.protocol})",
            accent = accent,
            connectionState = connectionState,
            telemetryText = "${settings.protocol} • MTU ${settings.mtu} • ${settings.ipMode}",
            onBack = onBack,
            onOpenSettings = onOpenSettings,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Native USB Tethering Action Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.SettingsEthernet, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (telemetry.usbInterfaces.isNotEmpty()) {
                                    "تم اكتشاف واجهة إيثرنت USB فعالة"
                                } else {
                                    "تفعيل ربط كابل الإيثرنت (USB Tethering)"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "يقوم أندرويد بتعريف الهاتف أمام الكمبيوتر كبطاقة شبكة حقيقية (${settings.protocol}/RNDIS) فور تفعيل تقييد USB.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { EthernetMonitor.openTetheringSettings(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF002112)),
                            modifier = Modifier.weight(1f).height(50.dp).testTag("ethernet_open_tethering"),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("فتح تقييد USB")
                        }
                        OutlinedButton(
                            onClick = { EthernetMonitor.openUsbPreferences(context) },
                            modifier = Modifier.height(50.dp),
                        ) {
                            Text("تفضيلات USB")
                        }
                    }
                }
            }

            // Live Throughput Sparkline Chart
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("معدل التدفق المباشر", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        MonoText(
                            text = "↓ %.1f kbps  ↑ %.1f kbps".format(telemetry.rxKbps, telemetry.txKbps),
                            color = accent,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SparklineChart(
                        rxData = telemetry.rxHistory,
                        txData = telemetry.txHistory,
                        rxColor = accent,
                        txColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(12.dp))
                            .padding(6.dp),
                    )
                }
            }

            // Summary Badges
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricBadge("التنزيل", formatBytes(telemetry.totalRxBytes), accent, Modifier.weight(1f))
                MetricBadge("الرفع", formatBytes(telemetry.totalTxBytes), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricBadge(
                    "Ping",
                    telemetry.lastPingMs?.let { "${it} ms" } ?: "--",
                    MaterialTheme.colorScheme.tertiary,
                    Modifier.weight(1f),
                )
            }

            // Ping Reachability Tester
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = pingHost,
                    onValueChange = { pingHost = it },
                    label = { Text("اختبار الوصول (IP / Host)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("ethernet_ping_input"),
                )
                Button(
                    onClick = { onRunPing(pingHost) },
                    modifier = Modifier.height(52.dp).testTag("ethernet_ping_button"),
                ) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = "فحص Ping")
                }
            }

            // Real Network Interfaces List
            Text(
                text = "واجهات الشبكة المكتشفة (${telemetry.allActiveInterfaces.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (telemetry.allActiveInterfaces.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "لم تُكتشف واجهات شبكة فعالة حالياً. وصّل كابل USB وفعّل تقييد USB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                telemetry.allActiveInterfaces.forEach { iface ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (iface.isUsbLike) accent else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(14.dp),
                            ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MonoText(
                                    text = "${iface.name}${if (iface.isUsbLike) "  [USB]" else ""}",
                                    color = if (iface.isUsbLike) accent else MaterialTheme.colorScheme.onSurface,
                                )
                                MonoText(text = "MTU ${iface.mtu}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (iface.ipv4 != null) MonoText("IPv4: ${iface.ipv4}", color = MaterialTheme.colorScheme.primary)
                            if (iface.ipv6 != null) MonoText("IPv6: ${iface.ipv6}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Target IP / DNS Preset Reference Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ملف الشبكة المحفوظ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    MonoText("MODE: ${settings.ipMode}  •  IP: ${settings.staticIp}", color = accent)
                    MonoText("GW: ${settings.gateway}  •  DNS: ${settings.dnsPrimary}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}
