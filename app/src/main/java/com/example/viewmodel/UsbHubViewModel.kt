package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ButtonRemapEntity
import com.example.data.ConnectionLogEntity
import com.example.data.ConnectionState
import com.example.data.DeviceProfileEntity
import com.example.data.DisplaySettings
import com.example.data.EthernetSettings
import com.example.data.KeyboardSettings
import com.example.data.MacroItemEntity
import com.example.data.MouseSettings
import com.example.data.PeripheralSettings
import com.example.data.PeripheralType
import com.example.data.PlayStationSettings
import com.example.data.TransportMode
import com.example.data.UsbHubDatabase
import com.example.data.UsbHubRepository
import com.example.data.WebcamSettings
import com.example.data.XboxSettings
import com.example.ui.theme.AppThemePreset
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.AppearanceStore
import com.example.updater.AppUpdateManager
import com.example.usb.EthernetMonitor
import com.example.usb.EthernetTelemetry
import com.example.usb.GyroMotionEngine
import com.example.usb.HidProtocol
import com.example.usb.UsbBridgeServer
import com.example.usb.UsbBridgeService
import com.example.usb.UsbHardwareSnapshot
import com.example.usb.UsbInstallerServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class UsbHubUiState(
    val transportMode: TransportMode = TransportMode.USB_BRIDGE,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val darkTheme: Boolean = true,
    val activePeripheral: PeripheralType = PeripheralType.MOUSE,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val hardware: UsbHardwareSnapshot = UsbHardwareSnapshot(),
    val packetsSent: Long = 0L,
    val lastPacketHex: String = "--",
    val activeClientAddress: String? = null,
    val profiles: List<DeviceProfileEntity> = emptyList(),
    val macros: List<MacroItemEntity> = emptyList(),
    val remaps: List<ButtonRemapEntity> = emptyList(),
    val logs: List<ConnectionLogEntity> = emptyList(),
    val mouseSettings: MouseSettings = MouseSettings(),
    val keyboardSettings: KeyboardSettings = KeyboardSettings(),
    val playStationSettings: PlayStationSettings = PlayStationSettings(),
    val xboxSettings: XboxSettings = XboxSettings(),
    val displaySettings: DisplaySettings = DisplaySettings(),
    val webcamSettings: WebcamSettings = WebcamSettings(),
    val ethernetSettings: EthernetSettings = EthernetSettings(),
    val ethernetTelemetry: EthernetTelemetry = EthernetTelemetry(),
    val webcamServerRunning: Boolean = false,
    val webcamViewerCount: Int = 0,
    val webcamFramesStreamed: Long = 0L,
    val displayServerRunning: Boolean = false,
    val displayFps: Int = 0,
    val isGyroAvailable: Boolean = false,
    val statusToast: String? = null,
) {
    fun settingsFor(type: PeripheralType): PeripheralSettings = when (type) {
        PeripheralType.MOUSE -> mouseSettings
        PeripheralType.KEYBOARD -> keyboardSettings
        PeripheralType.PLAYSTATION -> playStationSettings
        PeripheralType.XBOX -> xboxSettings
        PeripheralType.DISPLAY -> displaySettings
        PeripheralType.WEBCAM -> webcamSettings
        PeripheralType.ETHERNET -> ethernetSettings
    }

    fun activeProfileFor(type: PeripheralType): DeviceProfileEntity? =
        profiles.firstOrNull { it.peripheralType == type.id && it.isActive }
            ?: profiles.firstOrNull { it.peripheralType == type.id }

    fun profilesFor(type: PeripheralType): List<DeviceProfileEntity> =
        profiles.filter { it.peripheralType == type.id }

    fun macrosFor(type: PeripheralType): List<MacroItemEntity> =
        macros.filter { it.peripheralType == type.id }
}

class UsbHubViewModel(application: Application) : AndroidViewModel(application) {
    private val db = UsbHubDatabase.getInstance(application)
    private val repository = UsbHubRepository(db)
    private val appearanceStore = AppearanceStore(application)
    val usbServer = UsbBridgeServer(application)
    val installerServer = UsbInstallerServer(application)
    val gyroEngine = GyroMotionEngine(application)
    val updateManager = AppUpdateManager(application, viewModelScope)
    private val ethernetMonitor = EthernetMonitor()

    private val _transportMode = MutableStateFlow(TransportMode.USB_BRIDGE)
    private val _appearance = MutableStateFlow(appearanceStore.load())
    private val _activePeripheral = MutableStateFlow(PeripheralType.MOUSE)
    private val _ethernetTelemetry = MutableStateFlow(EthernetTelemetry())
    private val _statusToast = MutableStateFlow<String?>(null)
    private val _pingHost = MutableStateFlow("127.0.0.1")

    val displayFrame = usbServer.displayFrame
    val displayBitrateMbps = usbServer.displayBitrateMbps
    val displayFrameSize = usbServer.displayFrameSize
    val installerRunning = installerServer.isRunning
    val installerDownloads = installerServer.downloadCount
    val gyroReading = gyroEngine.reading
    val updateConfig = updateManager.config
    val updateState = updateManager.updateState
    val hasUnseenUpdate = updateManager.hasUnseenUpdate

    private val coreFlow = combine(
        _transportMode,
        _appearance,
        _activePeripheral,
        usbServer.connectionState,
        usbServer.hardwareSnapshot,
    ) { mode, appearance, active, conn, hw ->
        CoreSlice(mode, appearance, active, conn, hw)
    }

    private val dbFlow = combine(
        repository.profiles,
        repository.macros,
        repository.remaps,
        repository.logs,
    ) { profiles, macros, remaps, logs ->
        DbSlice(profiles, macros, remaps, logs)
    }

    private val metricsFlow = combine(
        usbServer.packetsSent,
        usbServer.lastPacketHex,
        usbServer.activeClientAddress,
        _ethernetTelemetry,
        _statusToast,
    ) { pkts, hex, client, eth, toast ->
        MetricsSlice(pkts, hex, client, eth, toast)
    }

    private val mediaFlow = combine(
        usbServer.webcamServerRunning,
        usbServer.webcamViewerCount,
        usbServer.webcamFramesStreamed,
        usbServer.displayServerRunning,
        usbServer.displayFps,
    ) { webRun, webViewers, webFrames, dispRun, dispFps ->
        MediaSlice(webRun, webViewers, webFrames, dispRun, dispFps)
    }

    val uiState: StateFlow<UsbHubUiState> = combine(
        coreFlow,
        dbFlow,
        metricsFlow,
        mediaFlow,
    ) { core, dbData, metrics, media ->
        val mouseJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.MOUSE.id && it.isActive }?.settingsJson
        val kbJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.KEYBOARD.id && it.isActive }?.settingsJson
        val psJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.PLAYSTATION.id && it.isActive }?.settingsJson
        val xboxJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.XBOX.id && it.isActive }?.settingsJson
        val dispJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.DISPLAY.id && it.isActive }?.settingsJson
        val camJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.WEBCAM.id && it.isActive }?.settingsJson
        val ethJson = dbData.profiles.firstOrNull { it.peripheralType == PeripheralType.ETHERNET.id && it.isActive }?.settingsJson

        UsbHubUiState(
            transportMode = core.mode,
            appearance = core.appearance,
            darkTheme = core.appearance.preset.isDark,
            activePeripheral = core.active,
            connectionState = if (core.mode == TransportMode.CONFIGFS_ROOT && core.hw.configFsStatus.isRootReady) {
                ConnectionState.ROOT_ACTIVE
            } else core.conn,
            hardware = core.hw,
            packetsSent = metrics.pkts,
            lastPacketHex = metrics.hex,
            activeClientAddress = metrics.client,
            profiles = dbData.profiles,
            macros = dbData.macros,
            remaps = dbData.remaps,
            logs = dbData.logs,
            mouseSettings = mouseJson?.let(MouseSettings::fromJson) ?: MouseSettings(),
            keyboardSettings = kbJson?.let(KeyboardSettings::fromJson) ?: KeyboardSettings(),
            playStationSettings = psJson?.let(PlayStationSettings::fromJson) ?: PlayStationSettings(),
            xboxSettings = xboxJson?.let(XboxSettings::fromJson) ?: XboxSettings(),
            displaySettings = dispJson?.let(DisplaySettings::fromJson) ?: DisplaySettings(),
            webcamSettings = camJson?.let(WebcamSettings::fromJson) ?: WebcamSettings(),
            ethernetSettings = ethJson?.let(EthernetSettings::fromJson) ?: EthernetSettings(),
            ethernetTelemetry = metrics.eth,
            webcamServerRunning = media.webRun,
            webcamViewerCount = media.webViewers,
            webcamFramesStreamed = media.webFrames,
            displayServerRunning = media.dispRun,
            displayFps = media.dispFps,
            isGyroAvailable = gyroEngine.isAvailable,
            statusToast = metrics.toast,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UsbHubUiState(appearance = _appearance.value, darkTheme = _appearance.value.preset.isDark),
    )

    private data class CoreSlice(val mode: TransportMode, val appearance: AppearanceSettings, val active: PeripheralType, val conn: ConnectionState, val hw: UsbHardwareSnapshot)
    private data class DbSlice(val profiles: List<DeviceProfileEntity>, val macros: List<MacroItemEntity>, val remaps: List<ButtonRemapEntity>, val logs: List<ConnectionLogEntity>)
    private data class MetricsSlice(val pkts: Long, val hex: String, val client: String?, val eth: EthernetTelemetry, val toast: String?)
    private data class MediaSlice(val webRun: Boolean, val webViewers: Int, val webFrames: Long, val dispRun: Boolean, val dispFps: Int)

    init {
        viewModelScope.launch {
            repository.ensureDefaultsSeeded()
            usbServer.startHidBridge(28900)
            installerServer.start(UsbInstallerServer.INSTALLER_PORT)
            repository.logEvent(PeripheralType.MOUSE, TransportMode.USB_BRIDGE, "بدء خادم USB (28900) وبوابة التثبيت (28903)")
            if (updateManager.config.value.autoCheckEnabled && updateManager.config.value.isConfigured) {
                updateManager.checkForUpdates(manual = false)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                usbServer.refreshHardwareSnapshot()
                val prevPing = _ethernetTelemetry.value.lastPingMs
                val prevHost = _pingHost.value
                _ethernetTelemetry.value = ethernetMonitor.sample().copy(
                    lastPingMs = prevPing,
                    lastPingHost = prevHost,
                )
                delay(1500L)
            }
        }
    }

    fun selectPeripheral(type: PeripheralType) {
        _activePeripheral.value = type
        usbServer.rumbleScale = when (type) {
            PeripheralType.PLAYSTATION -> uiState.value.playStationSettings.rumbleIntensity
            PeripheralType.XBOX -> uiState.value.xboxSettings.vibrationIntensity
            else -> 0.85f
        }
    }

    fun setThemePreset(preset: AppThemePreset) {
        val next = _appearance.value.copy(
            themeId = preset.id,
            primaryOverrideHex = null,
            secondaryOverrideHex = null,
        )
        _appearance.value = next
        appearanceStore.save(next)
    }

    fun updateAppearance(settings: AppearanceSettings) {
        _appearance.value = settings
        appearanceStore.save(settings)
    }

    fun resetAppearanceToThemeDefaults() {
        val next = _appearance.value.resetToPresetDefaults()
        _appearance.value = next
        appearanceStore.save(next)
        notifyToast("تمت إعادة ضبط إعدادات الثيم")
    }

    fun toggleTheme() {
        val target = if (_appearance.value.preset.isDark) {
            AppThemePreset.LIGHT_MINIMAL
        } else {
            AppThemePreset.DARK_ELEGANT
        }
        setThemePreset(target)
    }

    fun setTransportMode(mode: TransportMode) {
        _transportMode.value = mode
        viewModelScope.launch {
            val message = if (mode == TransportMode.CONFIGFS_ROOT) {
                if (usbServer.hardwareSnapshot.value.configFsStatus.isRootReady) {
                    "تم تفعيل وضع ConfigFS المباشر"
                } else {
                    "لم يتم العثور على روت/ConfigFS — تم إبقاء وضع جسر USB جاهزاً"
                }
            } else {
                usbServer.startHidBridge(28900)
                "تم تفعيل وضع جسر USB (بدون روت) على المنفذ 28900"
            }
            _statusToast.value = message
            repository.logEvent(_activePeripheral.value, mode, message, usbServer.packetsSent.value)
        }
    }

    fun restartHidBridge() {
        usbServer.stopHidBridge()
        usbServer.startHidBridge(28900)
        if (uiState.value.ethernetSettings.keepAliveService) {
            UsbBridgeService.start(getApplication())
        }
        notifyToast("تمت إعادة تشغيل جسر USB (منفذ 28900)")
        logEvent(_activePeripheral.value, "إعادة تشغيل خادم HID TCP")
    }

    fun refreshHardware() {
        usbServer.refreshHardwareSnapshot()
        viewModelScope.launch(Dispatchers.IO) {
            _ethernetTelemetry.value = ethernetMonitor.sample().copy(
                lastPingMs = _ethernetTelemetry.value.lastPingMs,
                lastPingHost = _pingHost.value,
            )
        }
        notifyToast("تم تحديث فحص كابل USB والشبكة")
    }

    fun runPingCheck(host: String) {
        val clean = host.trim().ifEmpty { "127.0.0.1" }
        _pingHost.value = clean
        viewModelScope.launch(Dispatchers.IO) {
            val ms = ethernetMonitor.measureReachableMs(clean)
            _ethernetTelemetry.value = _ethernetTelemetry.value.copy(
                lastPingMs = ms,
                lastPingHost = clean,
            )
            val msg = if (ms != null) "استجابة Ping من $clean خلال ${ms}ms" else "تعذر الوصول إلى $clean"
            _statusToast.value = msg
            repository.logEvent(PeripheralType.ETHERNET, _transportMode.value, msg)
        }
    }

    // ---- HID Event Senders ----
    fun sendMouse(buttons: Int, dx: Int, dy: Int, wheelV: Int = 0, wheelH: Int = 0) {
        usbServer.sendHidPacket(HidProtocol.encodeMouse(buttons, dx, dy, wheelV, wheelH))
    }

    fun sendKey(modifiers: Int, keyName: String, pressed: Boolean) {
        usbServer.sendHidPacket(HidProtocol.encodeKey(modifiers, HidProtocol.keyNameToHidCode(keyName), pressed))
    }

    fun sendKeyCombo(combo: String) {
        val parts = combo.split("+").map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        var mods = 0
        val mainKeys = mutableListOf<String>()
        for (p in parts) {
            when (p) {
                "CTRL" -> mods = mods or HidProtocol.MOD_CTRL
                "SHIFT" -> mods = mods or HidProtocol.MOD_SHIFT
                "ALT" -> mods = mods or HidProtocol.MOD_ALT
                "META", "WIN", "CMD" -> mods = mods or HidProtocol.MOD_META
                else -> mainKeys.add(p)
            }
        }
        viewModelScope.launch {
            if (mainKeys.isEmpty()) {
                usbServer.sendHidPacket(HidProtocol.encodeKey(mods, 0, true))
                delay(25)
                usbServer.sendHidPacket(HidProtocol.encodeKey(0, 0, false))
            } else {
                mainKeys.forEach { k ->
                    val code = HidProtocol.keyNameToHidCode(k)
                    usbServer.sendHidPacket(HidProtocol.encodeKey(mods, code, true))
                }
                delay(30)
                mainKeys.reversed().forEach { k ->
                    val code = HidProtocol.keyNameToHidCode(k)
                    usbServer.sendHidPacket(HidProtocol.encodeKey(0, code, false))
                }
            }
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        usbServer.sendHidPacket(HidProtocol.encodeText(text))
        logEvent(PeripheralType.KEYBOARD, "إرسال نص (${text.length} حرف)")
        notifyToast("تم إرسال النص عبر USB")
    }

    fun sendPlayStation(
        buttonsMask: Int,
        dpadHat: Int,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        l2: Float,
        r2: Float,
        gyroX: Float,
        gyroY: Float,
        touchActive: Boolean,
        touchX: Float,
        touchY: Float,
    ) {
        usbServer.sendHidPacket(
            HidProtocol.encodePlayStation(
                buttonsMask, dpadHat, lx, ly, rx, ry, l2, r2,
                gyroX, gyroY, touchActive, touchX, touchY,
                uiState.value.playStationSettings.lightbarHex,
            )
        )
    }

    fun sendXbox(buttonsMask: Int, dpadHat: Int, lx: Float, ly: Float, rx: Float, ry: Float, lt: Float, rt: Float) {
        usbServer.sendHidPacket(HidProtocol.encodeXbox(buttonsMask, dpadHat, lx, ly, rx, ry, lt, rt))
    }

    fun sendDisplayTouch(action: Int, normX: Float, normY: Float) {
        usbServer.sendHidPacket(HidProtocol.encodeDisplayTouch(action, normX, normY))
    }

    fun sendDisplayConfig(overrideSettings: DisplaySettings? = null) {
        val ds = overrideSettings ?: uiState.value.displaySettings
        val (w, h) = when (ds.resolution) {
            "720p" -> 1280 to 720
            "1440p" -> 1920 to 1080
            else -> 1600 to 900
        }
        val quality = ((ds.bitrateMbps.coerceIn(4, 60) / 60f) * 55f + 38f).toInt().coerceIn(38, 92)
        val monitorMode = if (ds.displayMode == "إضافية") 1 else 0
        usbServer.sendHidPacket(HidProtocol.encodeDisplayConfig(w, h, ds.targetFps.coerceIn(10, 60), quality, monitorMode))
        val modeLabel = if (monitorMode == 1) "شاشة إضافية" else "انعكاس الشاشة"
        notifyToast("تم إرسال إعدادات البث ($modeLabel • ${w}x${h} @ ${ds.targetFps}fps)")
    }

    fun toggleInstallerServer() {
        if (installerServer.isRunning.value) {
            installerServer.stop()
            notifyToast("تم إيقاف بوابة تثبيت الكمبيوتر")
        } else {
            installerServer.start(UsbInstallerServer.INSTALLER_PORT)
            notifyToast("بوابة التثبيت تعمل على المنفذ ${UsbInstallerServer.INSTALLER_PORT}")
        }
    }

    // ---- Media Servers ----
    fun toggleWebcamServer() {
        if (usbServer.webcamServerRunning.value) {
            usbServer.stopWebcamMjpegServer()
            logEvent(PeripheralType.WEBCAM, "إيقاف خادم بث MJPEG")
        } else {
            val port = uiState.value.webcamSettings.streamPort
            usbServer.startWebcamMjpegServer(port)
            logEvent(PeripheralType.WEBCAM, "تشغيل بث كاميرا MJPEG على المنفذ $port")
            notifyToast("خادم الكاميرا يعمل على المنفذ $port")
        }
    }

    fun pushWebcamFrame(jpeg: ByteArray) {
        usbServer.pushWebcamJpeg(jpeg)
    }

    fun toggleDisplayReceiver() {
        if (usbServer.displayServerRunning.value) {
            usbServer.stopDisplayReceiver()
            logEvent(PeripheralType.DISPLAY, "إيقاف مستقبل الشاشة الخارجية")
        } else {
            val port = uiState.value.displaySettings.port
            usbServer.startDisplayReceiver(port)
            logEvent(PeripheralType.DISPLAY, "بدء استقبال الشاشة الخارجية على المنفذ $port")
            notifyToast("مستقبل الشاشة ينتظر البث على المنفذ $port")
        }
    }

    // ---- Persistence Actions ----
    fun saveSettings(type: PeripheralType, settings: PeripheralSettings, asNewProfileName: String? = null) {
        viewModelScope.launch {
            val current = uiState.value.activeProfileFor(type)
            val entity = if (!asNewProfileName.isNullOrBlank()) {
                DeviceProfileEntity(
                    peripheralType = type.id,
                    profileName = asNewProfileName.trim(),
                    isActive = true,
                    settingsJson = settings.toJson(),
                )
            } else {
                (current ?: DeviceProfileEntity(peripheralType = type.id, profileName = "الافتراضي", isActive = true, settingsJson = settings.toJson()))
                    .copy(settingsJson = settings.toJson(), isActive = true, updatedAt = System.currentTimeMillis())
            }
            repository.saveProfile(entity)
            when (settings) {
                is PlayStationSettings -> usbServer.rumbleScale = settings.rumbleIntensity
                is XboxSettings -> usbServer.rumbleScale = settings.vibrationIntensity
                is EthernetSettings -> {
                    if (settings.keepAliveService) UsbBridgeService.start(getApplication())
                    else UsbBridgeService.stop(getApplication())
                }
                else -> Unit
            }
            notifyToast("تم حفظ إعدادات ${type.titleAr}")
            repository.logEvent(type, _transportMode.value, "تحديث ملف الإعدادات: ${entity.profileName}")
        }
    }

    fun activateProfile(type: PeripheralType, profileId: Int) {
        viewModelScope.launch {
            repository.activateProfile(type, profileId)
            notifyToast("تم تفعيل ملف الإعدادات")
        }
    }

    fun deleteProfile(type: PeripheralType, profileId: Int) {
        viewModelScope.launch {
            val remaining = uiState.value.profilesFor(type)
            if (remaining.size <= 1) {
                notifyToast("يجب إبقاء ملف إعدادات واحد على الأقل")
                return@launch
            }
            repository.deleteProfile(profileId)
            val fallback = remaining.firstOrNull { it.id != profileId }
            if (fallback != null) repository.activateProfile(type, fallback.id)
        }
    }

    fun resetSettings(type: PeripheralType) {
        val def: PeripheralSettings = when (type) {
            PeripheralType.MOUSE -> MouseSettings()
            PeripheralType.KEYBOARD -> KeyboardSettings()
            PeripheralType.PLAYSTATION -> PlayStationSettings()
            PeripheralType.XBOX -> XboxSettings()
            PeripheralType.DISPLAY -> DisplaySettings()
            PeripheralType.WEBCAM -> WebcamSettings()
            PeripheralType.ETHERNET -> EthernetSettings()
        }
        saveSettings(type, def)
    }

    fun addMacro(type: PeripheralType, label: String, combo: String) {
        if (label.isBlank() || combo.isBlank()) return
        viewModelScope.launch {
            repository.addMacro(type, label, combo)
            notifyToast("تمت إضافة الاختصار")
        }
    }

    fun deleteMacro(id: Int) {
        viewModelScope.launch { repository.deleteMacro(id) }
    }

    fun saveRemap(type: PeripheralType, source: String, target: String, turbo: Boolean) {
        viewModelScope.launch {
            repository.upsertRemap(type, source, target, turbo)
            notifyToast("تم حفظ تعيين الزر $source")
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            notifyToast("تم مسح سجل الاتصال")
        }
    }

    fun logEvent(type: PeripheralType, message: String) {
        viewModelScope.launch {
            repository.logEvent(type, _transportMode.value, message, usbServer.packetsSent.value)
        }
    }

    fun notifyToast(message: String) {
        _statusToast.value = message
    }

    fun consumeToast() {
        _statusToast.value = null
    }

    fun checkForUpdates() {
        updateManager.checkForUpdates(manual = true, onMessage = ::notifyToast)
    }

    fun downloadAppUpdate() {
        updateManager.downloadUpdate(onMessage = ::notifyToast)
    }

    fun installAppUpdate(filePath: String) {
        updateManager.installUpdate(filePath, onMessage = ::notifyToast)
    }

    fun saveUpdateRepository(owner: String, repo: String, includePreReleases: Boolean) {
        val next = updateManager.saveRepository(owner, repo, includePreReleases)
        if (next.isConfigured) {
            notifyToast("تم حفظ مستودع التحديثات: ${next.repositorySlug}")
            updateManager.checkForUpdates(manual = true, onMessage = ::notifyToast)
        }
    }

    fun setUpdateAutoCheck(enabled: Boolean) {
        updateManager.setAutoCheckEnabled(enabled)
        notifyToast(
            if (enabled) "تم تفعيل إشعارات وفحص التحديثات التلقائي"
            else "تم إيقاف الفحص التلقائي للتحديثات"
        )
    }

    fun setUpdateAutoInstall(enabled: Boolean) {
        updateManager.setAutoInstallEnabled(enabled)
        notifyToast(
            if (enabled) "تم تفعيل التثبيت التلقائي فور اكتمال التنزيل"
            else "تم إيقاف التثبيت التلقائي"
        )
    }

    fun retryPendingUpdateInstall() {
        updateManager.retryPendingInstallIfAllowed(onMessage = ::notifyToast)
    }

    fun setUpdatePreReleases(include: Boolean) {
        updateManager.setIncludePreReleases(include)
    }

    fun markUpdatesViewed() {
        updateManager.markUpdatesViewed()
    }

    fun openNotificationSettings() {
        updateManager.openNotificationSettings()
    }

    override fun onCleared() {
        super.onCleared()
        updateManager.close()
        gyroEngine.forceStop()
        installerServer.stop()
        usbServer.shutdown()
    }
}
