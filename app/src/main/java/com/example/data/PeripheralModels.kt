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
        titleAr = "الفأرة",
        subtitleAr = "لوحة لمس دقيقة وفأرة هوائية",
        shortBadge = "فأرة",
        accent = AccentMouse,
        icon = Icons.Rounded.Mouse,
        hidUsageCode = 0x01,
        defaultPort = 28900,
    ),
    KEYBOARD(
        id = "KEYBOARD",
        titleAr = "لوحة مفاتيح",
        subtitleAr = "كتابة عربية وإنجليزية مع اختصارات جاهزة",
        shortBadge = "كيبورد",
        accent = AccentKeyboard,
        icon = Icons.Rounded.Keyboard,
        hidUsageCode = 0x02,
        defaultPort = 28900,
    ),
    PLAYSTATION(
        id = "PLAYSTATION",
        titleAr = "ذراع بلايستيشن",
        subtitleAr = "تحكم كامل مع جيروسكوب ولوحة لمس",
        shortBadge = "بلايستيشن",
        accent = AccentPlayStation,
        icon = Icons.Rounded.SportsEsports,
        hidUsageCode = 0x03,
        defaultPort = 28900,
    ),
    XBOX(
        id = "XBOX",
        titleAr = "ذراع Xbox",
        subtitleAr = "تحكم كامل مع زنادات ومجاديف خلفية",
        shortBadge = "إكس بوكس",
        accent = AccentXbox,
        icon = Icons.Rounded.SportsEsports,
        hidUsageCode = 0x04,
        defaultPort = 28900,
    ),
    DISPLAY(
        id = "DISPLAY",
        titleAr = "شاشة خارجية",
        subtitleAr = "عرض شاشة الكمبيوتر والتحكم بها باللمس",
        shortBadge = "شاشة",
        accent = AccentDisplay,
        icon = Icons.Rounded.CastConnected,
        hidUsageCode = 0x06,
        defaultPort = 28902,
    ),
    WEBCAM(
        id = "WEBCAM",
        titleAr = "كاميرا ويب",
        subtitleAr = "استخدام كاميرا الهاتف ككاميرا للكمبيوتر",
        shortBadge = "كاميرا",
        accent = AccentWebcam,
        icon = Icons.Rounded.Videocam,
        hidUsageCode = 0x05,
        defaultPort = 28901,
    ),
    ETHERNET(
        id = "ETHERNET",
        titleAr = "شبكة USB",
        subtitleAr = "مشاركة الإنترنت ومراقبة الاتصال",
        shortBadge = "شبكة",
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
        labelAr = "كابل USB (بدون روت)",
        subtitleAr = "يعمل مباشرة مع برنامج الكمبيوتر عبر الكابل",
    ),
    CONFIGFS_ROOT(
        labelAr = "وضع مباشر (روت)",
        subtitleAr = "يعرّف الهاتف مباشرةً كجهاز متصل بالكمبيوتر",
    ),
}

enum class ConnectionState(val labelAr: String) {
    DISCONNECTED("غير متصل"),
    LISTENING("بانتظار الكمبيوتر"),
    CONNECTED("متصل"),
    ROOT_ACTIVE("متصل مباشر"),
    ERROR("خطأ في الربط"),
}
