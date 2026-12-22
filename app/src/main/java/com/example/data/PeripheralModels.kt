package com.example.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.AccentDisplay
import com.example.ui.theme.AccentEthernet
import com.example.ui.theme.AccentKeyboard
import com.example.ui.theme.AccentMouse
import com.example.ui.theme.AccentPlayStation
import com.example.ui.theme.AccentWebcam
import com.example.ui.theme.AccentXbox

enum class PeripheralType(
    val id: String,
    val titleAr: String,
    val subtitleAr: String,
    val shortBadge: String,
    val accent: Color,
    val icon: ImageVector,
    val hidUsageCode: Int,
    val defaultPort: Int,
) {
    MOUSE(
        id = "MOUSE",
        titleAr = "فأرة USB",
        subtitleAr = "لوحة لمس دقيقة وفأرة هوائية بالجيروسكوب",
        shortBadge = "HID • 0x01",
        accent = AccentMouse,
        icon = Icons.Rounded.Mouse,
        hidUsageCode = 0x01,
        defaultPort = 28900,
    ),
    KEYBOARD(
        id = "KEYBOARD",
        titleAr = "لوحة مفاتيح",
        subtitleAr = "تخطيط كامل عربي/إنجليزي وماكرو مخصص",
        shortBadge = "HID • 0x02",
        accent = AccentKeyboard,
        icon = Icons.Rounded.Keyboard,
        hidUsageCode = 0x02,
        defaultPort = 28900,
    ),
    PLAYSTATION(
        id = "PLAYSTATION",
        titleAr = "ذراع بلايستيشن",
        subtitleAr = "DualSense مع جيروسكوب ولوحة لمس وLightbar",
        shortBadge = "DS5 • 0x03",
        accent = AccentPlayStation,
        icon = Icons.Rounded.SportsEsports,
        hidUsageCode = 0x03,
        defaultPort = 28900,
    ),
    XBOX(
        id = "XBOX",
        titleAr = "ذراع Xbox",
        subtitleAr = "Xbox Series مع زنادات متدرجة ومجاديف P1–P4",
        shortBadge = "XIN • 0x04",
        accent = AccentXbox,
        icon = Icons.Rounded.SportsEsports,
        hidUsageCode = 0x04,
        defaultPort = 28900,
    ),
    DISPLAY(
        id = "DISPLAY",
        titleAr = "شاشة خارجية",
        subtitleAr = "استقبال شاشة الكمبيوتر عبر USB مع تمرير اللمس",
        shortBadge = "DISP • 28902",
        accent = AccentDisplay,
        icon = Icons.Rounded.CastConnected,
        hidUsageCode = 0x06,
        defaultPort = 28902,
    ),
    WEBCAM(
        id = "WEBCAM",
        titleAr = "كاميرا ويب",
        subtitleAr = "بث CameraX MJPEG عبر USB أو وضع UVC المدمج",
        shortBadge = "UVC • 28901",
        accent = AccentWebcam,
        icon = Icons.Rounded.Videocam,
        hidUsageCode = 0x05,
        defaultPort = 28901,
    ),
    ETHERNET(
        id = "ETHERNET",
        titleAr = "كابل إيثرنت",
        subtitleAr = "مراقبة شبكة USB الحقيقية وتقييد RNDIS/NCM",
        shortBadge = "NET • USB0",
        accent = AccentEthernet,
        icon = Icons.Rounded.SettingsEthernet,
        hidUsageCode = 0x07,
        defaultPort = 0,
    );

    companion object {
        fun fromId(id: String): PeripheralType = entries.firstOrNull { it.id == id } ?: MOUSE
    }
}

enum class TransportMode(val labelAr: String, val subtitleAr: String) {
    USB_BRIDGE(
        labelAr = "جسر USB (بدون روت)",
        subtitleAr = "يعمل عبر كابل USB باستخدام ADB TCP أو USB Tethering مع مستقبل خفيف للكمبيوتر",
    ),
    CONFIGFS_ROOT(
        labelAr = "ConfigFS مباشر (روت)",
        subtitleAr = "يعرّف الهاتف مباشرةً في نواة لينكس كجهاز HID عبر /dev/hidg*",
    ),
}

enum class ConnectionState(val labelAr: String) {
    DISCONNECTED("غير متصل"),
    LISTENING("بانتظار مستقبل PC"),
    CONNECTED("متصل عبر USB"),
    ROOT_ACTIVE("عتاد ConfigFS نشط"),
    ERROR("خطأ في الربط"),
}
