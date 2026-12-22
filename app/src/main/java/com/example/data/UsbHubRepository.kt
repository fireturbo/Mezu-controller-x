package com.example.data

import kotlinx.coroutines.flow.Flow

class UsbHubRepository(private val db: UsbHubDatabase) {
    val profiles: Flow<List<DeviceProfileEntity>> = db.profileDao().observeAll()
    val macros: Flow<List<MacroItemEntity>> = db.macroDao().observeAll()
    val remaps: Flow<List<ButtonRemapEntity>> = db.remapDao().observeAll()
    val logs: Flow<List<ConnectionLogEntity>> = db.logDao().observeRecent()

    suspend fun ensureDefaultsSeeded() {
        if (db.profileDao().count() == 0) {
            val defaults = listOf(
                DeviceProfileEntity(peripheralType = PeripheralType.MOUSE.id, profileName = "الافتراضي", isActive = true, settingsJson = MouseSettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.MOUSE.id, profileName = "ألعاب FPS", isActive = false, settingsJson = MouseSettings(dpi = 800, acceleration = 1.0f, pollingRateHz = 1000).toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.KEYBOARD.id, profileName = "قياسي EN/AR", isActive = true, settingsJson = KeyboardSettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.PLAYSTATION.id, profileName = "DualSense القياسي", isActive = true, settingsJson = PlayStationSettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.PLAYSTATION.id, profileName = "تصويب دقيق", isActive = false, settingsJson = PlayStationSettings(innerDeadzone = 0.04f, responseCurve = "أسي", gyroAimEnabled = true, lightbarHex = "#00D4FF").toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.XBOX.id, profileName = "Xbox Series", isActive = true, settingsJson = XboxSettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.XBOX.id, profileName = "سباق / Hair-Trigger", isActive = false, settingsJson = XboxSettings(hairTriggerEnabled = true, leftDeadzone = 0.04f, paddlesEnabled = true).toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.DISPLAY.id, profileName = "1080p • 60Hz", isActive = true, settingsJson = DisplaySettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.WEBCAM.id, profileName = "كاميرا عالية الدقة", isActive = true, settingsJson = WebcamSettings().toJson()),
                DeviceProfileEntity(peripheralType = PeripheralType.ETHERNET.id, profileName = "USB NCM قياسي", isActive = true, settingsJson = EthernetSettings().toJson()),
            )
            defaults.forEach { db.profileDao().upsert(it) }
        }
        if (db.macroDao().count() == 0) {
            listOf(
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "نسخ", combo = "CTRL+C"),
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "لصق", combo = "CTRL+V"),
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "تراجع", combo = "CTRL+Z"),
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "تبديل النوافذ", combo = "ALT+TAB"),
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "سطح المكتب", combo = "META+D"),
                MacroItemEntity(peripheralType = PeripheralType.KEYBOARD.id, label = "مدير المهام", combo = "CTRL+SHIFT+ESC"),
                MacroItemEntity(peripheralType = PeripheralType.XBOX.id, label = "مجداف P1", combo = "A"),
                MacroItemEntity(peripheralType = PeripheralType.XBOX.id, label = "مجداف P2", combo = "B"),
                MacroItemEntity(peripheralType = PeripheralType.XBOX.id, label = "مجداف P3", combo = "X"),
                MacroItemEntity(peripheralType = PeripheralType.XBOX.id, label = "مجداف P4", combo = "Y"),
            ).forEach { db.macroDao().insert(it) }
        }
    }

    suspend fun saveProfile(profile: DeviceProfileEntity): Int {
        val id = db.profileDao().upsert(profile).toInt()
        val resolvedId = if (profile.id != 0) profile.id else id
        if (profile.isActive) {
            db.profileDao().setActive(profile.peripheralType, resolvedId)
        }
        return resolvedId
    }

    suspend fun activateProfile(type: PeripheralType, profileId: Int) {
        db.profileDao().setActive(type.id, profileId)
    }

    suspend fun deleteProfile(profileId: Int) {
        db.profileDao().deleteById(profileId)
    }

    suspend fun addMacro(type: PeripheralType, label: String, combo: String, delayMs: Int = 25) {
        db.macroDao().insert(MacroItemEntity(peripheralType = type.id, label = label.trim(), combo = combo.trim().uppercase(), delayMs = delayMs))
    }

    suspend fun deleteMacro(id: Int) {
        db.macroDao().deleteById(id)
    }

    suspend fun upsertRemap(type: PeripheralType, source: String, target: String, turbo: Boolean) {
        db.remapDao().upsert(
            ButtonRemapEntity(
                remapKey = "${type.id}:$source",
                peripheralType = type.id,
                sourceButton = source,
                targetButton = target,
                turboEnabled = turbo,
            )
        )
    }

    suspend fun logEvent(type: PeripheralType, mode: TransportMode, message: String, packetCount: Long = 0) {
        db.logDao().insert(
            ConnectionLogEntity(
                peripheralType = type.id,
                transportMode = mode.name,
                eventMessage = message,
                packetCount = packetCount,
            )
        )
    }

    suspend fun clearLogs() {
        db.logDao().clearAll()
    }
}
