package com.example.data

import org.json.JSONObject

sealed interface PeripheralSettings {
    fun toJson(): String
    fun summaryBadge(): String
}

data class MouseSettings(
    val dpi: Int = 1600,
    val acceleration: Float = 1.2f,
    val scrollSpeed: Float = 1.5f,
    val naturalScroll: Boolean = true,
    val pollingRateHz: Int = 500,
    val leftHandedSwap: Boolean = false,
    val tapToClick: Boolean = true,
    val hapticFeedback: Boolean = true,
    val gyroAirMouse: Boolean = false,
    val gyroSensitivity: Float = 1.4f,
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("dpi", dpi)
        put("acceleration", acceleration.toDouble())
        put("scrollSpeed", scrollSpeed.toDouble())
        put("naturalScroll", naturalScroll)
        put("pollingRateHz", pollingRateHz)
        put("leftHandedSwap", leftHandedSwap)
        put("tapToClick", tapToClick)
        put("hapticFeedback", hapticFeedback)
        put("gyroAirMouse", gyroAirMouse)
        put("gyroSensitivity", gyroSensitivity.toDouble())
    }.toString()

    override fun summaryBadge(): String = if (gyroAirMouse) "هوائية" else "لوحة لمس"

    companion object {
        fun fromJson(raw: String): MouseSettings = runCatching {
            val j = JSONObject(raw)
            MouseSettings(
                dpi = j.optInt("dpi", 1600).coerceIn(400, 6400),
                acceleration = j.optDouble("acceleration", 1.2).toFloat().coerceIn(0.5f, 3.0f),
                scrollSpeed = j.optDouble("scrollSpeed", 1.5).toFloat().coerceIn(0.5f, 4.0f),
                naturalScroll = j.optBoolean("naturalScroll", true),
                pollingRateHz = j.optInt("pollingRateHz", 500),
                leftHandedSwap = j.optBoolean("leftHandedSwap", false),
                tapToClick = j.optBoolean("tapToClick", true),
                hapticFeedback = j.optBoolean("hapticFeedback", true),
                gyroAirMouse = j.optBoolean("gyroAirMouse", false),
                gyroSensitivity = j.optDouble("gyroSensitivity", 1.4).toFloat().coerceIn(0.4f, 3.5f),
            )
        }.getOrDefault(MouseSettings())
    }
}

data class KeyboardSettings(
    val layout: String = "EN/AR",
    val repeatDelayMs: Int = 350,
    val repeatRateHz: Int = 25,
    val stickyModifiers: Boolean = true,
    val showFunctionRow: Boolean = true,
    val showMediaKeys: Boolean = true,
    val showNumpad: Boolean = false,
    val keyScale: Float = 1.0f,
    val hapticFeedback: Boolean = true,
    val syncLockLeds: Boolean = true,
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("layout", layout)
        put("repeatDelayMs", repeatDelayMs)
        put("repeatRateHz", repeatRateHz)
        put("stickyModifiers", stickyModifiers)
        put("showFunctionRow", showFunctionRow)
        put("showMediaKeys", showMediaKeys)
        put("showNumpad", showNumpad)
        put("keyScale", keyScale.toDouble())
        put("hapticFeedback", hapticFeedback)
        put("syncLockLeds", syncLockLeds)
    }.toString()

    override fun summaryBadge(): String = when (layout.uppercase()) {
        "AR" -> "عربي"
        "EN" -> "إنجليزي"
        else -> "عربي وإنجليزي"
    }

    companion object {
        fun fromJson(raw: String): KeyboardSettings = runCatching {
            val j = JSONObject(raw)
            KeyboardSettings(
                layout = j.optString("layout", "EN/AR"),
                repeatDelayMs = j.optInt("repeatDelayMs", 350).coerceIn(150, 800),
                repeatRateHz = j.optInt("repeatRateHz", 25).coerceIn(10, 60),
                stickyModifiers = j.optBoolean("stickyModifiers", true),
                showFunctionRow = j.optBoolean("showFunctionRow", true),
                showMediaKeys = j.optBoolean("showMediaKeys", true),
                showNumpad = j.optBoolean("showNumpad", false),
                keyScale = j.optDouble("keyScale", 1.0).toFloat().coerceIn(0.85f, 1.25f),
                hapticFeedback = j.optBoolean("hapticFeedback", true),
                syncLockLeds = j.optBoolean("syncLockLeds", true),
            )
        }.getOrDefault(KeyboardSettings())
    }
}

data class PlayStationSettings(
    val usbProfile: String = "DualSense",
    val innerDeadzone: Float = 0.08f,
    val outerDeadzone: Float = 0.96f,
    val responseCurve: String = "خطي",
    val triggerSensitivity: Float = 1.0f,
    val gyroAimEnabled: Boolean = true,
    val invertY: Boolean = false,
    val lightbarHex: String = "#2B7FFF",
    val lightbarBrightness: Float = 0.85f,
    val rumbleIntensity: Float = 0.8f,
    val pollingRateHz: Int = 500,
    val visualSkin: String = "الاحترافي",
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("usbProfile", usbProfile)
        put("innerDeadzone", innerDeadzone.toDouble())
        put("outerDeadzone", outerDeadzone.toDouble())
        put("responseCurve", responseCurve)
        put("triggerSensitivity", triggerSensitivity.toDouble())
        put("gyroAimEnabled", gyroAimEnabled)
        put("invertY", invertY)
        put("lightbarHex", lightbarHex)
        put("lightbarBrightness", lightbarBrightness.toDouble())
        put("rumbleIntensity", rumbleIntensity.toDouble())
        put("pollingRateHz", pollingRateHz)
        put("visualSkin", visualSkin)
    }.toString()

    override fun summaryBadge(): String = if (gyroAimEnabled) "مع جيروسكوب" else "جاهز للعب"

    companion object {
        fun fromJson(raw: String): PlayStationSettings = runCatching {
            val j = JSONObject(raw)
            PlayStationSettings(
                usbProfile = j.optString("usbProfile", "DualSense"),
                innerDeadzone = j.optDouble("innerDeadzone", 0.08).toFloat().coerceIn(0f, 0.35f),
                outerDeadzone = j.optDouble("outerDeadzone", 0.96).toFloat().coerceIn(0.65f, 1.0f),
                responseCurve = j.optString("responseCurve", "خطي"),
                triggerSensitivity = j.optDouble("triggerSensitivity", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                gyroAimEnabled = j.optBoolean("gyroAimEnabled", true),
                invertY = j.optBoolean("invertY", false),
                lightbarHex = j.optString("lightbarHex", "#2B7FFF"),
                lightbarBrightness = j.optDouble("lightbarBrightness", 0.85).toFloat().coerceIn(0f, 1f),
                rumbleIntensity = j.optDouble("rumbleIntensity", 0.8).toFloat().coerceIn(0f, 1f),
                pollingRateHz = j.optInt("pollingRateHz", 500),
                visualSkin = j.optString("visualSkin", "الاحترافي"),
            )
        }.getOrDefault(PlayStationSettings())
    }
}

data class XboxSettings(
    val usbProfile: String = "Xbox Series",
    val leftDeadzone: Float = 0.07f,
    val rightDeadzone: Float = 0.07f,
    val antiDeadzone: Float = 0.0f,
    val hairTriggerEnabled: Boolean = false,
    val vibrationIntensity: Float = 0.85f,
    val turboEnabled: Boolean = false,
    val turboRateHz: Int = 12,
    val paddlesEnabled: Boolean = true,
    val invertY: Boolean = false,
    val pollingRateHz: Int = 500,
    val visualSkin: String = "الاحترافي",
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("usbProfile", usbProfile)
        put("leftDeadzone", leftDeadzone.toDouble())
        put("rightDeadzone", rightDeadzone.toDouble())
        put("antiDeadzone", antiDeadzone.toDouble())
        put("hairTriggerEnabled", hairTriggerEnabled)
        put("vibrationIntensity", vibrationIntensity.toDouble())
        put("turboEnabled", turboEnabled)
        put("turboRateHz", turboRateHz)
        put("paddlesEnabled", paddlesEnabled)
        put("invertY", invertY)
        put("pollingRateHz", pollingRateHz)
        put("visualSkin", visualSkin)
    }.toString()

    override fun summaryBadge(): String = if (hairTriggerEnabled) "زنادات سريعة" else "جاهز للعب"

    companion object {
        fun fromJson(raw: String): XboxSettings = runCatching {
            val j = JSONObject(raw)
            XboxSettings(
                usbProfile = j.optString("usbProfile", "Xbox Series"),
                leftDeadzone = j.optDouble("leftDeadzone", 0.07).toFloat().coerceIn(0f, 0.35f),
                rightDeadzone = j.optDouble("rightDeadzone", 0.07).toFloat().coerceIn(0f, 0.35f),
                antiDeadzone = j.optDouble("antiDeadzone", 0.0).toFloat().coerceIn(0f, 0.25f),
                hairTriggerEnabled = j.optBoolean("hairTriggerEnabled", false),
                vibrationIntensity = j.optDouble("vibrationIntensity", 0.85).toFloat().coerceIn(0f, 1f),
                turboEnabled = j.optBoolean("turboEnabled", false),
                turboRateHz = j.optInt("turboRateHz", 12).coerceIn(4, 30),
                paddlesEnabled = j.optBoolean("paddlesEnabled", true),
                invertY = j.optBoolean("invertY", false),
                pollingRateHz = j.optInt("pollingRateHz", 500),
                visualSkin = j.optString("visualSkin", "الاحترافي"),
            )
        }.getOrDefault(XboxSettings())
    }
}

data class DisplaySettings(
    val resolution: String = "1080p",
    val targetFps: Int = 60,
    val codec: String = "MJPEG",
    val bitrateMbps: Int = 18,
    val touchMode: String = "مباشر",
    val keepScreenOn: Boolean = true,
    val forwardAudio: Boolean = false,
    val port: Int = 28902,
    val showTelemetryOverlay: Boolean = true,
    val orientation: String = "تلقائي", // "طولي" | "عرضي" | "تلقائي"
    val displayMode: String = "انعكاس", // "انعكاس" | "إضافية"
    val fillScreen: Boolean = false,
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("resolution", resolution)
        put("targetFps", targetFps)
        put("codec", codec)
        put("bitrateMbps", bitrateMbps)
        put("touchMode", touchMode)
        put("keepScreenOn", keepScreenOn)
        put("forwardAudio", forwardAudio)
        put("port", port)
        put("showTelemetryOverlay", showTelemetryOverlay)
        put("orientation", orientation)
        put("displayMode", displayMode)
        put("fillScreen", fillScreen)
    }.toString()

    override fun summaryBadge(): String = if (displayMode == "إضافية") "شاشة إضافية" else "انعكاس الشاشة"

    companion object {
        fun fromJson(raw: String): DisplaySettings = runCatching {
            val j = JSONObject(raw)
            DisplaySettings(
                resolution = j.optString("resolution", "1080p"),
                targetFps = j.optInt("targetFps", 60),
                codec = j.optString("codec", "MJPEG"),
                bitrateMbps = j.optInt("bitrateMbps", 18).coerceIn(4, 60),
                touchMode = j.optString("touchMode", "مباشر"),
                keepScreenOn = j.optBoolean("keepScreenOn", true),
                forwardAudio = j.optBoolean("forwardAudio", false),
                port = j.optInt("port", 28902).coerceIn(1024, 65535),
                showTelemetryOverlay = j.optBoolean("showTelemetryOverlay", true),
                orientation = j.optString("orientation", "تلقائي"),
                displayMode = j.optString("displayMode", "انعكاس"),
                fillScreen = j.optBoolean("fillScreen", false),
            )
        }.getOrDefault(DisplaySettings())
    }
}

data class WebcamSettings(
    val resolution: String = "1080p",
    val targetFps: Int = 30,
    val useFrontCamera: Boolean = true,
    val jpegQuality: Int = 80,
    val mirrorHorizontal: Boolean = true,
    val flipVertical: Boolean = false,
    val showGrid: Boolean = true,
    val autofocusContinuous: Boolean = true,
    val exposureStep: Int = 0,
    val forwardMicAudio: Boolean = false,
    val streamPort: Int = 28901,
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("resolution", resolution)
        put("targetFps", targetFps)
        put("useFrontCamera", useFrontCamera)
        put("jpegQuality", jpegQuality)
        put("mirrorHorizontal", mirrorHorizontal)
        put("flipVertical", flipVertical)
        put("showGrid", showGrid)
        put("autofocusContinuous", autofocusContinuous)
        put("exposureStep", exposureStep)
        put("forwardMicAudio", forwardMicAudio)
        put("streamPort", streamPort)
    }.toString()

    override fun summaryBadge(): String = if (useFrontCamera) "كاميرا أمامية" else "كاميرا خلفية"

    companion object {
        fun fromJson(raw: String): WebcamSettings = runCatching {
            val j = JSONObject(raw)
            WebcamSettings(
                resolution = j.optString("resolution", "1080p"),
                targetFps = j.optInt("targetFps", 30),
                useFrontCamera = j.optBoolean("useFrontCamera", true),
                jpegQuality = j.optInt("jpegQuality", 80).coerceIn(30, 95),
                mirrorHorizontal = j.optBoolean("mirrorHorizontal", true),
                flipVertical = j.optBoolean("flipVertical", false),
                showGrid = j.optBoolean("showGrid", true),
                autofocusContinuous = j.optBoolean("autofocusContinuous", true),
                exposureStep = j.optInt("exposureStep", 0).coerceIn(-4, 4),
                forwardMicAudio = j.optBoolean("forwardMicAudio", false),
                streamPort = j.optInt("streamPort", 28901).coerceIn(1024, 65535),
            )
        }.getOrDefault(WebcamSettings())
    }
}

data class EthernetSettings(
    val protocol: String = "NCM",
    val mtu: Int = 1500,
    val ipMode: String = "DHCP",
    val staticIp: String = "192.168.42.129",
    val gateway: String = "192.168.42.1",
    val dnsPrimary: String = "1.1.1.1",
    val keepAliveService: Boolean = true,
    val retainLogsCount: Int = 120,
    val autoPromptTethering: Boolean = true,
) : PeripheralSettings {
    override fun toJson(): String = JSONObject().apply {
        put("protocol", protocol)
        put("mtu", mtu)
        put("ipMode", ipMode)
        put("staticIp", staticIp)
        put("gateway", gateway)
        put("dnsPrimary", dnsPrimary)
        put("keepAliveService", keepAliveService)
        put("retainLogsCount", retainLogsCount)
        put("autoPromptTethering", autoPromptTethering)
    }.toString()

    override fun summaryBadge(): String = "اتصال مباشر"

    companion object {
        fun fromJson(raw: String): EthernetSettings = runCatching {
            val j = JSONObject(raw)
            EthernetSettings(
                protocol = j.optString("protocol", "NCM"),
                mtu = j.optInt("mtu", 1500).coerceIn(1280, 1500),
                ipMode = j.optString("ipMode", "DHCP"),
                staticIp = j.optString("staticIp", "192.168.42.129"),
                gateway = j.optString("gateway", "192.168.42.1"),
                dnsPrimary = j.optString("dnsPrimary", "1.1.1.1"),
                keepAliveService = j.optBoolean("keepAliveService", true),
                retainLogsCount = j.optInt("retainLogsCount", 120).coerceIn(20, 500),
                autoPromptTethering = j.optBoolean("autoPromptTethering", true),
            )
        }.getOrDefault(EthernetSettings())
    }
}
