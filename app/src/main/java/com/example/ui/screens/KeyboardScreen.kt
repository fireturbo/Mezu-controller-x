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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.ConnectionState
import com.example.data.KeyboardSettings
import com.example.data.MacroItemEntity
import com.example.data.PeripheralType
import com.example.ui.components.MonoText
import com.example.ui.components.PeripheralHeaderBar
import com.example.usb.HidProtocol

@Composable
fun KeyboardScreen(
    settings: KeyboardSettings,
    connectionState: ConnectionState,
    macros: List<MacroItemEntity>,
    onSendKey: (modifiers: Int, keyName: String, pressed: Boolean) -> Unit,
    onSendCombo: (String) -> Unit,
    onSendText: (String) -> Unit,
    onAddMacro: (label: String, combo: String) -> Unit,
    onDeleteMacro: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val accent = PeripheralType.KEYBOARD.accent
    var activeModifiers by remember { mutableIntStateOf(0) }
    var textBuffer by remember { mutableStateOf("") }
    var isArabicLayer by remember(settings.layout) { mutableStateOf(settings.layout == "AR") }
    var showAddMacro by remember { mutableStateOf(false) }

    fun tapKey(name: String) {
        if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSendKey(activeModifiers, name, true)
        onSendKey(0, name, false)
        if (!settings.stickyModifiers) activeModifiers = 0
    }

    fun toggleMod(bit: Int) {
        if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        activeModifiers = activeModifiers xor bit
    }

    val rowsEn = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "="),
        listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "[", "]"),
        listOf("A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "'"),
        listOf("Z", "X", "C", "V", "B", "N", "M", ",", ".", "/"),
    )

    val rowsAr = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "="),
        listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"),
        listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
        listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"),
    )

    Column(modifier = modifier.fillMaxSize()) {
        PeripheralHeaderBar(
            title = "لوحة مفاتيح USB",
            accent = accent,
            connectionState = connectionState,
            telemetryText = "${if (isArabicLayer) "AR" else "EN"} • ${settings.repeatRateHz} cps",
            onBack = onBack,
            onOpenSettings = onOpenSettings,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Direct Text Sender
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = textBuffer,
                    onValueChange = { textBuffer = it },
                    placeholder = { Text("اكتب أو الصق نصاً لإرساله فوراً عبر USB...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("keyboard_text_input"),
                )
                Button(
                    onClick = {
                        onSendText(textBuffer)
                        textBuffer = ""
                    },
                    enabled = textBuffer.isNotBlank(),
                    modifier = Modifier.height(52.dp).testTag("keyboard_send_text_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال النص")
                }
            }

            // Macros & Shortcuts Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = isArabicLayer,
                    onClick = { isArabicLayer = !isArabicLayer },
                    label = { Text(if (isArabicLayer) "عربي" else "EN") },
                    modifier = Modifier.testTag("keyboard_lang_toggle"),
                )
                macros.forEach { macro ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSendCombo(macro.combo)
                            }
                            .testTag("macro_chip_${macro.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(macro.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                MonoText(macro.combo, color = accent)
                            }
                            IconButton(
                                onClick = { onDeleteMacro(macro.id) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "حذف ${macro.label}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { showAddMacro = true },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .testTag("keyboard_add_macro_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "إضافة ماكرو", tint = accent)
                }
            }

            // Function Row + Media Keys
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (settings.showFunctionRow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        listOf("ESC", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", "DEL").forEach { key ->
                            KeyCap(label = key, accent = accent, widthDp = 48, onClick = { tapKey(key) })
                        }
                    }
                }

                if (settings.showMediaKeys) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("MUTE" to "كتم", "VOL-" to "خفض", "VOL+" to "رفع", "PLAY" to "تشغيل", "HOME" to "Home", "END" to "End").forEach { (code, lbl) ->
                            KeyCap(
                                label = lbl,
                                accent = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                                onClick = { tapKey(code) },
                            )
                        }
                    }
                }

                // Main Key Rows
                val activeRows = if (isArabicLayer) rowsAr else rowsEn
                val keyHeight = (46 * settings.keyScale).toInt().coerceIn(42, 58)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            row.forEach { key ->
                                KeyCap(
                                    label = key,
                                    accent = accent,
                                    heightDp = keyHeight,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (isArabicLayer) onSendText(key) else tapKey(key)
                                    },
                                )
                            }
                        }
                    }

                    // Bottom Modifier & Space Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        ModifierKey("CTRL", (activeModifiers and HidProtocol.MOD_CTRL) != 0, accent, Modifier.weight(1f)) { toggleMod(HidProtocol.MOD_CTRL) }
                        ModifierKey("SHIFT", (activeModifiers and HidProtocol.MOD_SHIFT) != 0, accent, Modifier.weight(1f)) { toggleMod(HidProtocol.MOD_SHIFT) }
                        ModifierKey("ALT", (activeModifiers and HidProtocol.MOD_ALT) != 0, accent, Modifier.weight(0.9f)) { toggleMod(HidProtocol.MOD_ALT) }
                        ModifierKey("WIN", (activeModifiers and HidProtocol.MOD_META) != 0, accent, Modifier.weight(0.9f)) { toggleMod(HidProtocol.MOD_META) }
                        KeyCap("SPACE", accent, heightDp = 48, modifier = Modifier.weight(2.2f)) { tapKey("SPACE") }
                        KeyCap("BKSP", MaterialTheme.colorScheme.error, heightDp = 48, modifier = Modifier.weight(1.1f)) { tapKey("BACKSPACE") }
                        KeyCap("ENTER", MaterialTheme.colorScheme.secondary, heightDp = 48, modifier = Modifier.weight(1.2f)) { tapKey("ENTER") }
                    }

                    // Arrows & Navigation Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KeyCap("TAB", accent, heightDp = 46, modifier = Modifier.weight(1f)) { tapKey("TAB") }
                        KeyCap("PGUP", accent, heightDp = 46, modifier = Modifier.weight(1f)) { tapKey("PGUP") }
                        KeyCap("PGDN", accent, heightDp = 46, modifier = Modifier.weight(1f)) { tapKey("PGDN") }
                        KeyCap("←", accent, heightDp = 46, modifier = Modifier.weight(0.9f)) { tapKey("LEFT") }
                        KeyCap("↓", accent, heightDp = 46, modifier = Modifier.weight(0.9f)) { tapKey("DOWN") }
                        KeyCap("↑", accent, heightDp = 46, modifier = Modifier.weight(0.9f)) { tapKey("UP") }
                        KeyCap("→", accent, heightDp = 46, modifier = Modifier.weight(0.9f)) { tapKey("RIGHT") }
                    }

                    if (settings.showNumpad) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(
                                listOf("7", "8", "9", "/"),
                                listOf("4", "5", "6", "*"),
                                listOf("1", "2", "3", "-"),
                                listOf("0", ".", "=", "+"),
                            ).forEach { r ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    r.forEach { k ->
                                        KeyCap(k, accent, heightDp = 46, modifier = Modifier.weight(1f)) {
                                            if (k == "*" || k == "+") onSendText(k) else tapKey(k)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddMacro) {
        var label by remember { mutableStateOf("") }
        var combo by remember { mutableStateOf("CTRL+") }
        AlertDialog(
            onDismissRequest = { showAddMacro = false },
            title = { Text("إضافة اختصار ماكرو") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("اسم الاختصار") }, singleLine = true)
                    OutlinedTextField(value = combo, onValueChange = { combo = it }, label = { Text("الأزرار (مثال: CTRL+ALT+DEL)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddMacro(label, combo)
                    showAddMacro = false
                }) { Text("إضافة") }
            },
            dismissButton = {
                TextButton(onClick = { showAddMacro = false }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
private fun KeyCap(
    label: String,
    accent: Color,
    widthDp: Int? = null,
    heightDp: Int = 46,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val sizedModifier = if (widthDp != null) modifier.width(widthDp.dp) else modifier
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = sizedModifier
            .height(heightDp.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ModifierKey(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) accent.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .height(48.dp)
            .border(1.5.dp, if (active) accent else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            MonoText(
                text = label,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
