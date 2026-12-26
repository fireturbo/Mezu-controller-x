package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.json.JSONObject

enum class AppThemePreset(
    val id: String,
    val labelAr: String,
    val subtitleAr: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val error: Color,
    val isGlass: Boolean = false,
) {
    LIGHT_MINIMAL(
        id = "light_minimal",
        labelAr = "فاتح هادئ",
        subtitleAr = "Light Minimal",
        isDark = false,
        background = Color(0xFFF6F7F8),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFEEF0F3),
        surfaceHigh = Color(0xFFE5E8EC),
        outline = Color(0xFFD2D7DE),
        outlineVariant = Color(0xFFE3E7EC),
        primary = Color(0xFF2D5F6E),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF4F6F64),
        onSecondary = Color(0xFFFFFFFF),
        tertiary = Color(0xFF9C7242),
        textPrimary = Color(0xFF181C20),
        textSecondary = Color(0xFF5B6470),
        error = Color(0xFFB33E4F),
    ),
    DARK_ELEGANT(
        id = "dark_elegant",
        labelAr = "داكن أنيق",
        subtitleAr = "Dark Elegant",
        isDark = true,
        background = Color(0xFF141619),
        surface = Color(0xFF1C1F24),
        surfaceAlt = Color(0xFF24282F),
        surfaceHigh = Color(0xFF2D323B),
        outline = Color(0xFF39404B),
        outlineVariant = Color(0xFF282D35),
        primary = Color(0xFF6EA8B8),
        onPrimary = Color(0xFF0E1E24),
        secondary = Color(0xFF7BA891),
        onSecondary = Color(0xFF102119),
        tertiary = Color(0xFFC4A173),
        textPrimary = Color(0xFFEAECEF),
        textSecondary = Color(0xFF9AA3AE),
        error = Color(0xFFC96A76),
    ),
    OCEAN_BREEZE(
        id = "ocean_breeze",
        labelAr = "نسيم المحيط",
        subtitleAr = "Ocean Breeze",
        isDark = true,
        background = Color(0xFF0F1B22),
        surface = Color(0xFF162630),
        surfaceAlt = Color(0xFF1E323E),
        surfaceHigh = Color(0xFF27404F),
        outline = Color(0xFF315062),
        outlineVariant = Color(0xFF213745),
        primary = Color(0xFF4FA8B8),
        onPrimary = Color(0xFF092127),
        secondary = Color(0xFF70B8A0),
        onSecondary = Color(0xFF0C231C),
        tertiary = Color(0xFF9AB4C7),
        textPrimary = Color(0xFFE9F2F5),
        textSecondary = Color(0xFF92B0BC),
        error = Color(0xFFC9737D),
    ),
    FOREST_CALM(
        id = "forest_calm",
        labelAr = "هدوء الغابة",
        subtitleAr = "Forest Calm",
        isDark = true,
        background = Color(0xFF141916),
        surface = Color(0xFF1C231E),
        surfaceAlt = Color(0xFF252E28),
        surfaceHigh = Color(0xFF2E3A32),
        outline = Color(0xFF3B4940),
        outlineVariant = Color(0xFF28332C),
        primary = Color(0xFF83A578),
        onPrimary = Color(0xFF142110),
        secondary = Color(0xFFB8936C),
        onSecondary = Color(0xFF24180B),
        tertiary = Color(0xFF9EB09B),
        textPrimary = Color(0xFFECF0EA),
        textSecondary = Color(0xFF9AA697),
        error = Color(0xFFC6766E),
    ),
    SUNSET_WARM(
        id = "sunset_warm",
        labelAr = "غروب دافئ",
        subtitleAr = "Sunset Warm",
        isDark = true,
        background = Color(0xFF1B1514),
        surface = Color(0xFF241C1A),
        surfaceAlt = Color(0xFF2E2422),
        surfaceHigh = Color(0xFF392D2A),
        outline = Color(0xFF4C3B37),
        outlineVariant = Color(0xFF342825),
        primary = Color(0xFFD68863),
        onPrimary = Color(0xFF2A140A),
        secondary = Color(0xFFC98B9A),
        onSecondary = Color(0xFF291319),
        tertiary = Color(0xFFC7A88B),
        textPrimary = Color(0xFFF5EDE9),
        textSecondary = Color(0xFFB8A39D),
        error = Color(0xFFD47474),
    ),
    LIQUID_GLASS(
        id = "liquid_glass",
        labelAr = "زجاج ضبابي",
        subtitleAr = "Frosted Glass",
        isDark = true,
        background = Color(0xFF060A12),
        surface = Color(0xFF101828),
        surfaceAlt = Color(0xFF162033),
        surfaceHigh = Color(0xFF1F2D46),
        outline = Color(0xFF3A4E6E),
        outlineVariant = Color(0xFF23324B),
        primary = Color(0xFF38BDF8),
        onPrimary = Color(0xFF041A26),
        secondary = Color(0xFF34D399),
        onSecondary = Color(0xFF042217),
        tertiary = Color(0xFFA78BFA),
        textPrimary = Color(0xFFF3F6FB),
        textSecondary = Color(0xFF9FB0C7),
        error = Color(0xFFF47285),
        isGlass = true,
    );

    companion object {
        fun fromId(id: String): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: DARK_ELEGANT
    }
}

@Immutable
data class AppearanceSettings(
    val themeId: String = AppThemePreset.DARK_ELEGANT.id,
    val cornerRadiusDp: Float = 16f,
    val fontScale: Float = 1.0f,
    val spacingUnitDp: Float = 14f,
    val shadowElevationDp: Float = 2f,
    val borderWidthDp: Float = 1f,
    val primaryOverrideHex: String? = null,
    val secondaryOverrideHex: String? = null,
) {
    val preset: AppThemePreset get() = AppThemePreset.fromId(themeId)

    fun toJson(): String = JSONObject().apply {
        put("themeId", themeId)
        put("cornerRadiusDp", cornerRadiusDp.toDouble())
        put("fontScale", fontScale.toDouble())
        put("spacingUnitDp", spacingUnitDp.toDouble())
        put("shadowElevationDp", shadowElevationDp.toDouble())
        put("borderWidthDp", borderWidthDp.toDouble())
        put("primaryOverrideHex", primaryOverrideHex ?: JSONObject.NULL)
        put("secondaryOverrideHex", secondaryOverrideHex ?: JSONObject.NULL)
    }.toString()

    fun resetToPresetDefaults(): AppearanceSettings = AppearanceSettings(themeId = themeId)

    companion object {
        fun fromJson(raw: String): AppearanceSettings = runCatching {
            val json = JSONObject(raw)
            val primaryHex = if (json.isNull("primaryOverrideHex")) null else json.optString("primaryOverrideHex").takeIf { it.isNotBlank() }
            val secondaryHex = if (json.isNull("secondaryOverrideHex")) null else json.optString("secondaryOverrideHex").takeIf { it.isNotBlank() }
            AppearanceSettings(
                themeId = AppThemePreset.fromId(json.optString("themeId", AppThemePreset.DARK_ELEGANT.id)).id,
                cornerRadiusDp = json.optDouble("cornerRadiusDp", 16.0).toFloat().coerceIn(0f, 24f),
                fontScale = json.optDouble("fontScale", 1.0).toFloat().coerceIn(0.85f, 1.2f),
                spacingUnitDp = json.optDouble("spacingUnitDp", 14.0).toFloat().coerceIn(8f, 24f),
                shadowElevationDp = json.optDouble("shadowElevationDp", 2.0).toFloat().coerceIn(0f, 12f),
                borderWidthDp = json.optDouble("borderWidthDp", 1.0).toFloat().coerceIn(0f, 2.5f),
                primaryOverrideHex = primaryHex,
                secondaryOverrideHex = secondaryHex,
            )
        }.getOrDefault(AppearanceSettings())
    }
}

@Immutable
data class DesignTokens(
    val cornerRadiusDp: Float = 16f,
    val fontScale: Float = 1.0f,
    val spacingUnitDp: Float = 14f,
    val shadowElevationDp: Float = 2f,
    val borderWidthDp: Float = 1f,
    val isGlass: Boolean = false,
)

val LocalDesignTokens = staticCompositionLocalOf { DesignTokens() }

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val normalized = if (hex.startsWith("#")) hex else "#$hex"
    return runCatching { Color(android.graphics.Color.parseColor(normalized)) }.getOrDefault(fallback)
}

fun colorToHex(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

class AppearanceStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppearanceSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppearanceSettings()
        return AppearanceSettings.fromJson(raw)
    }

    fun save(settings: AppearanceSettings) {
        prefs.edit().putString(KEY_SETTINGS, settings.toJson()).apply()
    }

    companion object {
        private const val PREFS_NAME = "app_settings"
        private const val KEY_SETTINGS = "app-settings"
    }
}
