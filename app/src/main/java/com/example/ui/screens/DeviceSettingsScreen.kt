package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DeviceProfileEntity
import com.example.data.DisplaySettings
import com.example.data.EthernetSettings
import com.example.data.KeyboardSettings
import com.example.data.MouseSettings
import com.example.data.PeripheralSettings
import com.example.data.PeripheralType
import com.example.data.PlayStationSettings
import com.example.data.WebcamSettings
import com.example.data.XboxSettings
import com.example.ui.components.MonoText
import com.example.viewmodel.UsbHubUiState
import kotlin.math.roundToInt

@Composable
fun DeviceSettingsScreen(
    type: PeripheralType,
    state: UsbHubUiState,
    onSave: (PeripheralSettings, newProfileName: String?) -> Unit,
    onActivateProfile: (Int) -> Unit,
    onDeleteProfile: (Int) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = type.accent
    val profiles = state.profilesFor(type)
    val activeProfile = state.activeProfileFor(type)

    var draftMouse by remember(state.mouseSettings, activeProfile?.id) { mutableStateOf(state.mouseSettings) }
    var draftKeyboard by remember(state.keyboardSettings, activeProfile?.id) { mutableStateOf(state.keyboardSettings) }
    var draftPs by remember(state.playStationSettings, activeProfile?.id) { mutableStateOf(state.playStationSettings) }
    var draftXbox by remember(state.xboxSettings, activeProfile?.id) { mutableStateOf(state.xboxSettings) }
    var draftDisplay by remember(state.displaySettings, activeProfile?.id) { mutableStateOf(state.displaySettings) }
    var draftWebcam by remember(state.webcamSettings, activeProfile?.id) { mutableStateOf(state.webcamSettings) }
    var draftEthernet by remember(state.ethernetSettings, activeProfile?.id) { mutableStateOf(state.ethernetSettings) }
    var showNewPresetDialog by remember { mutableStateOf(false) }

    fun currentDraft(): PeripheralSettings = when (type) {
        PeripheralType.MOUSE -> draftMouse
        PeripheralType.KEYBOARD -> draftKeyboard
        PeripheralType.PLAYSTATION -> draftPs
        PeripheralType.XBOX -> draftXbox
        PeripheralType.DISPLAY -> draftDisplay
        PeripheralType.WEBCAM -> draftWebcam
        PeripheralType.ETHERNET -> draftEthernet
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("إعدادات ${type.titleAr}", style = MaterialTheme.typography.titleMedium)
                    Text(type.subtitleAr, style = MaterialTheme.typography.bodySmall, color = accent, maxLines = 1)
                }
                IconButton(onClick = onReset, modifier = Modifier.testTag("settings_reset_button")) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "استعادة الافتراضي", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Presets Strip
            SettingsGroupCard(title = "ملفات الإعدادات المحفوظة (Presets)", accent = accent) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    profiles.forEach { profile: DeviceProfileEntity ->
                        FilterChip(
                            selected = profile.isActive,
                            onClick = { onActivateProfile(profile.id) },
                            label = { Text(profile.profileName) },
                            trailingIcon = if (profiles.size > 1) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "حذف ${profile.profileName}",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onDeleteProfile(profile.id) },
                                    )
                                }
                            } else null,
                        )
                    }
                    OutlinedButton(onClick = { showNewPresetDialog = true }, modifier = Modifier.testTag("settings_add_preset")) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("ملف جديد")
                    }
                }
            }

            // Device-Specific Controls
            when (type) {
                PeripheralType.MOUSE -> MouseSettingsForm(draftMouse, accent) { draftMouse = it }
                PeripheralType.KEYBOARD -> KeyboardSettingsForm(draftKeyboard, accent) { draftKeyboard = it }
                PeripheralType.PLAYSTATION -> PlayStationSettingsForm(draftPs, accent) { draftPs = it }
                PeripheralType.XBOX -> XboxSettingsForm(draftXbox, accent) { draftXbox = it }
                PeripheralType.DISPLAY -> DisplaySettingsForm(draftDisplay, accent) { draftDisplay = it }
                PeripheralType.WEBCAM -> WebcamSettingsForm(draftWebcam, accent) { draftWebcam = it }
                PeripheralType.ETHERNET -> EthernetSettingsForm(draftEthernet, accent) { draftEthernet = it }
            }
        }

        // Sticky Save Footer
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onSave(currentDraft(), null)
                    onBack()
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF071019)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(52.dp)
                    .testTag("settings_save_button"),
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("حفظ وتطبيق إعدادات ${type.titleAr}", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showNewPresetDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewPresetDialog = false },
            title = { Text("حفظ كملف إعدادات جديد") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الملف (مثال: ألعاب FPS)") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) onSave(currentDraft(), name)
                    showNewPresetDialog = false
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showNewPresetDialog = false }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
private fun MouseSettingsForm(s: MouseSettings, accent: Color, onChange: (MouseSettings) -> Unit) {
    SettingsGroupCard("الحساسية والأداء", accent) {
        SliderRow("دقة المؤشر (DPI)", "${s.dpi} DPI", s.dpi.toFloat(), 400f..6400f, accent) {
            onChange(s.copy(dpi = (it / 100f).roundToInt() * 100))
        }
        SliderRow("تسارع المؤشر", "%.1fx".format(s.acceleration), s.acceleration, 0.5f..3.0f, accent) {
            onChange(s.copy(acceleration = it))
        }
        SliderRow("سرعة التمرير", "%.1fx".format(s.scrollSpeed), s.scrollSpeed, 0.5f..4.0f, accent) {
            onChange(s.copy(scrollSpeed = it))
        }
        ChoiceChipsRow("معدل الاستطلاع (Polling)", listOf("125", "250", "500", "1000"), s.pollingRateHz.toString(), accent) {
            onChange(s.copy(pollingRateHz = it.toInt()))
        }
    }
    SettingsGroupCard("الإيماءات والجيروسكوب", accent) {
        ToggleRow("النقر باللمس (Tap to Click)", s.tapToClick, accent) { onChange(s.copy(tapToClick = it)) }
        ToggleRow("تمرير طبيعي (Natural Scroll)", s.naturalScroll, accent) { onChange(s.copy(naturalScroll = it)) }
        ToggleRow("تبديل الأزرار لليد اليسرى", s.leftHandedSwap, accent) { onChange(s.copy(leftHandedSwap = it)) }
        ToggleRow("اهتزاز لمسي عند النقر", s.hapticFeedback, accent) { onChange(s.copy(hapticFeedback = it)) }
        ToggleRow("تفعيل الفأرة الهوائية تلقائياً", s.gyroAirMouse, accent) { onChange(s.copy(gyroAirMouse = it)) }
        SliderRow("حساسية الجيروسكوب", "%.1fx".format(s.gyroSensitivity), s.gyroSensitivity, 0.4f..3.5f, accent) {
            onChange(s.copy(gyroSensitivity = it))
        }
    }
}

@Composable
private fun KeyboardSettingsForm(s: KeyboardSettings, accent: Color, onChange: (KeyboardSettings) -> Unit) {
    SettingsGroupCard("التخطيط والاستجابة", accent) {
        ChoiceChipsRow("التخطيط الافتراضي", listOf("EN/AR", "EN", "AR"), s.layout, accent) { onChange(s.copy(layout = it)) }
        SliderRow("تأخير التكرار", "${s.repeatDelayMs} ms", s.repeatDelayMs.toFloat(), 150f..800f, accent) {
            onChange(s.copy(repeatDelayMs = it.roundToInt()))
        }
        SliderRow("سرعة التكرار", "${s.repeatRateHz} cps", s.repeatRateHz.toFloat(), 10f..60f, accent) {
            onChange(s.copy(repeatRateHz = it.roundToInt()))
        }
        SliderRow("حجم الأزرار", "${(s.keyScale * 100).roundToInt()}%", s.keyScale, 0.85f..1.25f, accent) {
            onChange(s.copy(keyScale = it))
        }
    }
    SettingsGroupCard("الأقسام والمزايا", accent) {
        ToggleRow("تثبيت مفاتيح Ctrl/Alt/Shift", s.stickyModifiers, accent) { onChange(s.copy(stickyModifiers = it)) }
        ToggleRow("إظهار صف F1–F12", s.showFunctionRow, accent) { onChange(s.copy(showFunctionRow = it)) }
        ToggleRow("إظهار أزرار الوسائط", s.showMediaKeys, accent) { onChange(s.copy(showMediaKeys = it)) }
        ToggleRow("إظهار لوحة الأرقام (Numpad)", s.showNumpad, accent) { onChange(s.copy(showNumpad = it)) }
        ToggleRow("مزامنة مؤشرات Caps/Num Lock", s.syncLockLeds, accent) { onChange(s.copy(syncLockLeds = it)) }
        ToggleRow("اهتزاز لمسي عند الضغط", s.hapticFeedback, accent) { onChange(s.copy(hapticFeedback = it)) }
    }
}

@Composable
private fun PlayStationSettingsForm(s: PlayStationSettings, accent: Color, onChange: (PlayStationSettings) -> Unit) {
    SettingsGroupCard("التعريف والعصي التناظرية", accent) {
        ChoiceChipsRow("شكل الذراع", listOf("الاحترافي", "DualSense الأبيض"), s.visualSkin, accent) { onChange(s.copy(visualSkin = it)) }
        ChoiceChipsRow("بروتوكول USB", listOf("DualSense", "DualShock 4"), s.usbProfile, accent) { onChange(s.copy(usbProfile = it)) }
        ChoiceChipsRow("منحنى الاستجابة", listOf("خطي", "أسي", "دقيق"), s.responseCurve, accent) { onChange(s.copy(responseCurve = it)) }
        SliderRow("المنطقة الميتة الداخلية", "${(s.innerDeadzone * 100).roundToInt()}%", s.innerDeadzone, 0f..0.35f, accent) {
            onChange(s.copy(innerDeadzone = it))
        }
        SliderRow("المنطقة الميتة الخارجية", "${(s.outerDeadzone * 100).roundToInt()}%", s.outerDeadzone, 0.65f..1.0f, accent) {
            onChange(s.copy(outerDeadzone = it))
        }
        SliderRow("حساسية زنادات L2/R2", "%.1fx".format(s.triggerSensitivity), s.triggerSensitivity, 0.5f..2.0f, accent) {
            onChange(s.copy(triggerSensitivity = it))
        }
        ChoiceChipsRow("معدل الاستطلاع", listOf("250", "500", "1000"), s.pollingRateHz.toString(), accent) {
            onChange(s.copy(pollingRateHz = it.toInt()))
        }
    }
    SettingsGroupCard("الجيروسكوب وشريط Lightbar", accent) {
        ToggleRow("تصويب الحركة (Gyro Aiming)", s.gyroAimEnabled, accent) { onChange(s.copy(gyroAimEnabled = it)) }
        ToggleRow("عكس محور Y", s.invertY, accent) { onChange(s.copy(invertY = it)) }
        SliderRow("شدة الاهتزاز", "${(s.rumbleIntensity * 100).roundToInt()}%", s.rumbleIntensity, 0f..1f, accent) {
            onChange(s.copy(rumbleIntensity = it))
        }
        SliderRow("سطوع Lightbar", "${(s.lightbarBrightness * 100).roundToInt()}%", s.lightbarBrightness, 0f..1f, accent) {
            onChange(s.copy(lightbarBrightness = it))
        }
        Text("لون Lightbar", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("#2B7FFF", "#00D4FF", "#10E88A", "#F43F5E", "#A78BFA", "#FFB020").forEach { hex ->
                val c = Color(android.graphics.Color.parseColor(hex))
                val selected = s.lightbarHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                        .clickable { onChange(s.copy(lightbarHex = hex)) },
                )
            }
        }
    }
}

@Composable
private fun XboxSettingsForm(s: XboxSettings, accent: Color, onChange: (XboxSettings) -> Unit) {
    SettingsGroupCard("تعريف XInput والعصي", accent) {
        ChoiceChipsRow("شكل الذراع", listOf("الاحترافي", "Xbox الأبيض"), s.visualSkin, accent) { onChange(s.copy(visualSkin = it)) }
        ChoiceChipsRow("طراز الذراع", listOf("Xbox Series", "Xbox One", "Xbox 360"), s.usbProfile, accent) { onChange(s.copy(usbProfile = it)) }
        SliderRow("المنطقة الميتة LS", "${(s.leftDeadzone * 100).roundToInt()}%", s.leftDeadzone, 0f..0.35f, accent) {
            onChange(s.copy(leftDeadzone = it))
        }
        SliderRow("المنطقة الميتة RS", "${(s.rightDeadzone * 100).roundToInt()}%", s.rightDeadzone, 0f..0.35f, accent) {
            onChange(s.copy(rightDeadzone = it))
        }
        SliderRow("مضاد المنطقة الميتة", "${(s.antiDeadzone * 100).roundToInt()}%", s.antiDeadzone, 0f..0.25f, accent) {
            onChange(s.copy(antiDeadzone = it))
        }
        ChoiceChipsRow("معدل الاستطلاع", listOf("250", "500", "1000"), s.pollingRateHz.toString(), accent) {
            onChange(s.copy(pollingRateHz = it.toInt()))
        }
    }
    SettingsGroupCard("الزنادات والمجاديف وTurbo", accent) {
        ToggleRow("وضع Hair-Trigger السريع لـ LT/RT", s.hairTriggerEnabled, accent) { onChange(s.copy(hairTriggerEnabled = it)) }
        ToggleRow("إظهار المجاديف الخلفية P1–P4", s.paddlesEnabled, accent) { onChange(s.copy(paddlesEnabled = it)) }
        ToggleRow("تفعيل وضع Turbo للنقر المتكرر", s.turboEnabled, accent) { onChange(s.copy(turboEnabled = it)) }
        SliderRow("سرعة Turbo", "${s.turboRateHz} Hz", s.turboRateHz.toFloat(), 4f..30f, accent) {
            onChange(s.copy(turboRateHz = it.roundToInt()))
        }
        SliderRow("شدة الاهتزاز", "${(s.vibrationIntensity * 100).roundToInt()}%", s.vibrationIntensity, 0f..1f, accent) {
            onChange(s.copy(vibrationIntensity = it))
        }
        ToggleRow("عكس محور Y", s.invertY, accent) { onChange(s.copy(invertY = it)) }
    }
}

@Composable
private fun DisplaySettingsForm(s: DisplaySettings, accent: Color, onChange: (DisplaySettings) -> Unit) {
    SettingsGroupCard("جودة البث والشاشة", accent) {
        ChoiceChipsRow("الدقة المستهدفة", listOf("720p", "1080p", "1440p"), s.resolution, accent) { onChange(s.copy(resolution = it)) }
        ChoiceChipsRow("معدل التحديث", listOf("30", "60", "90", "120"), s.targetFps.toString(), accent) { onChange(s.copy(targetFps = it.toInt())) }
        ChoiceChipsRow("الترميز", listOf("MJPEG", "H.264", "H.265"), s.codec, accent) { onChange(s.copy(codec = it)) }
        SliderRow("معدل البت (Bitrate)", "${s.bitrateMbps} Mbps", s.bitrateMbps.toFloat(), 4f..60f, accent) {
            onChange(s.copy(bitrateMbps = it.roundToInt()))
        }
    }
    SettingsGroupCard("التحكم باللمس والمنفذ", accent) {
        ChoiceChipsRow("نمط اللمس", listOf("مباشر", "لوحة لمس"), s.touchMode, accent) { onChange(s.copy(touchMode = it)) }
        ToggleRow("إبقاء الشاشة مضاءة دائماً", s.keepScreenOn, accent) { onChange(s.copy(keepScreenOn = it)) }
        ToggleRow("عرض شريط الأداء (HUD)", s.showTelemetryOverlay, accent) { onChange(s.copy(showTelemetryOverlay = it)) }
        ToggleRow("تمرير الصوت عبر USB", s.forwardAudio, accent) { onChange(s.copy(forwardAudio = it)) }
        OutlinedTextField(
            value = s.port.toString(),
            onValueChange = { v -> v.toIntOrNull()?.let { onChange(s.copy(port = it.coerceIn(1024, 65535))) } },
            label = { Text("منفذ استقبال الشاشة (TCP)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WebcamSettingsForm(s: WebcamSettings, accent: Color, onChange: (WebcamSettings) -> Unit) {
    SettingsGroupCard("إعدادات الصورة والعدسة", accent) {
        ChoiceChipsRow("الدقة", listOf("480p", "720p", "1080p", "4K"), s.resolution, accent) { onChange(s.copy(resolution = it)) }
        ChoiceChipsRow("الإطارات (FPS)", listOf("24", "30", "60"), s.targetFps.toString(), accent) { onChange(s.copy(targetFps = it.toInt())) }
        SliderRow("جودة ضغط MJPEG", "${s.jpegQuality}%", s.jpegQuality.toFloat(), 30f..95f, accent) {
            onChange(s.copy(jpegQuality = it.roundToInt()))
        }
        ToggleRow("العدسة الأمامية افتراضياً", s.useFrontCamera, accent) { onChange(s.copy(useFrontCamera = it)) }
        ToggleRow("انعكاس أفقي (Mirror)", s.mirrorHorizontal, accent) { onChange(s.copy(mirrorHorizontal = it)) }
        ToggleRow("قلب رأسي (Flip)", s.flipVertical, accent) { onChange(s.copy(flipVertical = it)) }
        ToggleRow("إظهار شبكة التأطير", s.showGrid, accent) { onChange(s.copy(showGrid = it)) }
        ToggleRow("تركيز تلقائي مستمر", s.autofocusContinuous, accent) { onChange(s.copy(autofocusContinuous = it)) }
        ToggleRow("تمرير صوت الميكروفون", s.forwardMicAudio, accent) { onChange(s.copy(forwardMicAudio = it)) }
    }
}

@Composable
private fun EthernetSettingsForm(s: EthernetSettings, accent: Color, onChange: (EthernetSettings) -> Unit) {
    SettingsGroupCard("بروتوكول الشبكة وMTU", accent) {
        ChoiceChipsRow("بروتوكول USB", listOf("NCM", "RNDIS", "ECM"), s.protocol, accent) { onChange(s.copy(protocol = it)) }
        ChoiceChipsRow("وضع IP", listOf("DHCP", "Static"), s.ipMode, accent) { onChange(s.copy(ipMode = it)) }
        SliderRow("حجم الحزمة (MTU)", "${s.mtu}", s.mtu.toFloat(), 1280f..1500f, accent) {
            onChange(s.copy(mtu = it.roundToInt()))
        }
        ToggleRow("إبقاء خدمة الربط نشطة في الخلفية", s.keepAliveService, accent) { onChange(s.copy(keepAliveService = it)) }
        ToggleRow("تنبيه تلقائي لتفعيل USB Tethering", s.autoPromptTethering, accent) { onChange(s.copy(autoPromptTethering = it)) }
    }
    SettingsGroupCard("العناوين المرجعية (Static Preset)", accent) {
        OutlinedTextField(value = s.staticIp, onValueChange = { onChange(s.copy(staticIp = it)) }, label = { Text("IPv4 الثابت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = s.gateway, onValueChange = { onChange(s.copy(gateway = it)) }, label = { Text("البوابة (Gateway)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = s.dnsPrimary, onValueChange = { onChange(s.copy(dnsPrimary = it)) }, label = { Text("خادم DNS") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accent))
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            }
            content()
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            MonoText(valueText, color = accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceChipsRow(
    label: String,
    options: List<String>,
    selected: String,
    accent: Color,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
                    label = { Text(opt) },
                )
            }
        }
    }
}
