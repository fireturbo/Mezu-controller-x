package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.TransportMode
import com.example.ui.components.MonoText
import com.example.ui.components.StatusPill
import com.example.usb.EthernetMonitor
import com.example.usb.PcReceiverScript
import com.example.viewmodel.UsbHubUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UsbSetupScreen(
    state: UsbHubUiState,
    installerRunning: Boolean,
    installerDownloads: Int,
    onToggleInstaller: () -> Unit,
    onSelectTransport: (TransportMode) -> Unit,
    onRestartBridge: () -> Unit,
    onClearLogs: () -> Unit,
    onNotify: (String) -> Unit,
    onOpenUpdates: () -> Unit,
    hasUnseenUpdate: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    var selectedSection by remember { mutableIntStateOf(0) }
    val usbIp = state.ethernetTelemetry.usbInterfaces.firstOrNull { !it.ipv4.isNullOrBlank() }?.ipv4
    val installerUrl = if (usbIp != null) "http://$usbIp:28903/" else PcReceiverScript.INSTALLER_PORT_URL

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        onNotify("تم نسخ $label إلى الحافظة")
    }

    fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "مشاركة $title إلى الكمبيوتر"))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header Status Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("الربط وبرنامج الكمبيوتر", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(state.connectionState)
                }

                Text(
                    text = "تم تضمين برنامج كمبيوتر فعلي (usb_hub_pc.py) يدعم الماوس والكيبورد وذراعي Xbox/PlayStation وبث الشاشة والتحكم باللمس والكاميرا الافتراضية عبر كابل USB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRestartBridge,
                        modifier = Modifier.weight(1f).testTag("setup_restart_bridge"),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("إعادة تشغيل الجسر")
                    }
                    OutlinedButton(onClick = { EthernetMonitor.openDeveloperOptions(context) }) {
                        Icon(Icons.Rounded.DeveloperMode, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("خيارات المطور")
                    }
                }
            }
        }

        // OTA Updates Card (kmp-app-updater)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = if (hasUnseenUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(18.dp),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (hasUnseenUpdate) Icons.Rounded.NotificationsActive else Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = if (hasUnseenUpdate) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = if (hasUnseenUpdate) "يتوفر تحديث جديد الآن!" else "تحديثات التطبيق",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "الإصدار الحالي ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = onOpenUpdates,
                    modifier = Modifier.testTag("setup_open_updates_button"),
                ) {
                    Text(if (hasUnseenUpdate) "تحديث الآن" else "التحقق من التحديثات")
                }
            }
        }

        // Built-in USB Installer Portal Card (Port 28903)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = if (installerRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(18.dp),
                ),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("بوابة التثبيت التلقائي للكمبيوتر", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(
                        text = if (installerRunning) "نشط" else "متوقف",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (installerRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "بسبب أمان Windows/macOS/Linux لا يُسمح لأي هاتف بتثبيت برامج تلقائياً بصمت عبر USB؛ لذا يوفّر التطبيق هذه البوابة مباشرة من الهاتف لتحميل حزمة المثبّت (Python + ADB + تعريف ViGEmBus + اختصار سطح المكتب) بنقرة واحدة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoText(installerUrl, color = MaterialTheme.colorScheme.primary)
                    Row {
                        IconButton(onClick = { copyText("رابط بوابة التثبيت", installerUrl) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ الرابط", tint = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedButton(
                            onClick = onToggleInstaller,
                            modifier = Modifier.testTag("setup_toggle_installer"),
                        ) {
                            Text(if (installerRunning) "إيقاف" else "تشغيل")
                        }
                    }
                }
                CodeSnippetCard(
                    title = "أمر التثبيت التلقائي بسطر واحد (PowerShell على Windows)",
                    subtitle = "يسحب حزمة المثبّت مباشرة من الهاتف عبر كابل USB، يفك الضغط، ويثبّت التعريفات والبرنامج.",
                    code = PcReceiverScript.POWERSHELL_BOOTSTRAP_CMD,
                    copyTag = "setup_copy_bootstrap",
                    onCopy = { copyText("أمر التثبيت التلقائي", PcReceiverScript.POWERSHELL_BOOTSTRAP_CMD) },
                    onShare = { shareText("تثبيت Mezu Controller X", PcReceiverScript.POWERSHELL_BOOTSTRAP_CMD) },
                )
            }
        }

        // Section Chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("برنامج الكمبيوتر", "بث الشاشة", "أوامر التثبيت", "التشخيص والسجل").forEachIndexed { idx, title ->
                FilterChip(
                    selected = selectedSection == idx,
                    onClick = { selectedSection = idx },
                    label = { Text(title) },
                    modifier = Modifier.testTag("setup_tab_$idx"),
                )
            }
        }

        when (selectedSection) {
            0 -> {
                CodeSnippetCard(
                    title = "1. برنامج الكمبيوتر الكامل (usb_hub_pc.py)",
                    subtitle = "النسخة ذات الواجهة الرسومية متاحة أيضاً في مجلد pc_companion/ مع start_usb_hub.bat",
                    code = PcReceiverScript.PYTHON_RECEIVER,
                    copyTag = "setup_copy_python",
                    onCopy = { copyText("usb_hub_pc.py", PcReceiverScript.PYTHON_RECEIVER) },
                    onShare = { shareText("usb_hub_pc.py", PcReceiverScript.PYTHON_RECEIVER) },
                )
            }

            1 -> {
                CodeSnippetCard(
                    title = "بث شاشة الكمبيوتر إلى الهاتف (منفذ 28902)",
                    subtitle = "يلتقط الشاشة الحقيقية بـ mss ويضغطها JPEG ويرسلها مباشرة عبر كابل USB. يدعم تغيير الدقة وFPS من الهاتف.",
                    code = PcReceiverScript.SCREEN_STREAMER_SNIPPET,
                    copyTag = "setup_copy_stream",
                    onCopy = { copyText("كود بث الشاشة", PcReceiverScript.SCREEN_STREAMER_SNIPPET) },
                    onShare = { shareText("screen_streamer.py", PcReceiverScript.SCREEN_STREAMER_SNIPPET) },
                )
            }

            2 -> {
                CodeSnippetCard(
                    title = "1. تثبيت مكتبات الكمبيوتر (Python)",
                    subtitle = "ملاحظة: على ويندوز لتشغيل ذراعي Xbox وPS4 فعلياً ثبّت تعريف ViGEmBus.",
                    code = PcReceiverScript.PIP_INSTALL_CMD,
                    copyTag = "setup_copy_pip",
                    onCopy = { copyText("أمر pip", PcReceiverScript.PIP_INSTALL_CMD) },
                    onShare = { shareText("أمر تثبيت المكتبات", PcReceiverScript.PIP_INSTALL_CMD) },
                )
                CodeSnippetCard(
                    title = "2. فتح أنفاق USB على الكمبيوتر (ADB)",
                    subtitle = "يفتح منافذ التحكم (28900) والكاميرا (28901) وبث الشاشة (28902) ونفق جسر الملفات العكسي (28904).",
                    code = PcReceiverScript.ADB_FORWARD_CMD,
                    copyTag = "setup_copy_adb",
                    onCopy = { copyText("أمر ADB", PcReceiverScript.ADB_FORWARD_CMD) },
                    onShare = { shareText("أمر ADB", PcReceiverScript.ADB_FORWARD_CMD) },
                )
                CodeSnippetCard(
                    title = "3. تشغيل كافة الأوضاع عبر سطر الأوامر",
                    subtitle = "أو اضغط مرتين على ملف start_usb_hub.bat لفتح الواجهة الرسومية.",
                    code = PcReceiverScript.CLI_RUN_CMD,
                    copyTag = "setup_copy_cli",
                    onCopy = { copyText("أمر التشغيل", PcReceiverScript.CLI_RUN_CMD) },
                    onShare = { shareText("أمر التشغيل", PcReceiverScript.CLI_RUN_CMD) },
                )
            }

            else -> {
                // Hardware Diagnostics Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("فحص العتاد الفعلي للجهاز", style = MaterialTheme.typography.titleSmall)
                        DiagRow("اتصال كابل USB", state.hardware.isUsbCablePlugged, state.hardware.powerSourceLabel)
                        DiagRow("مستشعر الجيروسكوب", state.isGyroAvailable, if (state.isGyroAvailable) "متاح للفأرة والذراع" else "غير متوفر")
                        DiagRow("ConfigFS (روت)", state.hardware.configFsStatus.isRootReady, if (state.hardware.configFsStatus.hasSuBinary) "SU موجود" else "بدون روت")
                        DiagRow("كاميرا UVC الأصلية", EthernetMonitor.supportsNativeUvcWebcam(), "Android 14+")
                        DiagRow("واجهات شبكة USB", state.ethernetTelemetry.usbInterfaces.isNotEmpty(), "${state.ethernetTelemetry.usbInterfaces.size} مكتشفة")
                    }
                }

                // Live Session Logs
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("سجل الاتصال والعمليات (${state.logs.size})", style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = onClearLogs, modifier = Modifier.testTag("setup_clear_logs")) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = "مسح السجل", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (state.logs.isEmpty()) {
                            Text("لا توجد سجلات حالياً.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            state.logs.take(15).forEach { log ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(log.eventMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    MonoText(timeFmt.format(Date(log.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeSnippetCard(
    title: String,
    subtitle: String,
    code: String,
    copyTag: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Row {
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = "مشاركة إلى الكمبيوتر", tint = MaterialTheme.colorScheme.secondary)
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.testTag(copyTag)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(10.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun DiagRow(title: String, ok: Boolean, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        MonoText(detail, color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
