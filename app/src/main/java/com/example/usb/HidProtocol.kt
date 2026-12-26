package com.example.usb

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Binary USB HID frame protocol used over the USB ADB/TCP bridge, plus ConfigFS gadget checks.
 * Frame format: [magic=0x55][version=0x01][packetType:1][payloadLen:2 BE][payload:N]
 */
object HidProtocol {
    const val MAGIC: Byte = 0x55
    const val VERSION: Byte = 0x01

    const val PKT_MOUSE: Byte = 0x01
    const val PKT_KEYBOARD_KEY: Byte = 0x02
    const val PKT_KEYBOARD_TEXT: Byte = 0x03
    const val PKT_GAMEPAD_PS: Byte = 0x04
    const val PKT_GAMEPAD_XBOX: Byte = 0x05
    const val PKT_DISPLAY_TOUCH: Byte = 0x06
    const val PKT_HEARTBEAT: Byte = 0x07
    const val PKT_DISPLAY_CONFIG: Byte = 0x08

    const val MOD_CTRL: Int = 0x01
    const val MOD_SHIFT: Int = 0x02
    const val MOD_ALT: Int = 0x04
    const val MOD_META: Int = 0x08

    private fun wrap(type: Byte, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(5 + payload.size)
        DataOutputStream(out).use { d ->
            d.writeByte(MAGIC.toInt())
            d.writeByte(VERSION.toInt())
            d.writeByte(type.toInt())
            d.writeShort(payload.size)
            d.write(payload)
        }
        return out.toByteArray()
    }

    fun encodeMouse(buttons: Int, dx: Int, dy: Int, wheelV: Int, wheelH: Int): ByteArray {
        val out = ByteArrayOutputStream(9)
        DataOutputStream(out).use { d ->
            d.writeByte(buttons and 0x1F)
            d.writeShort(dx.coerceIn(-32767, 32767))
            d.writeShort(dy.coerceIn(-32767, 32767))
            d.writeShort(wheelV.coerceIn(-127, 127))
            d.writeShort(wheelH.coerceIn(-127, 127))
        }
        return wrap(PKT_MOUSE, out.toByteArray())
    }

    fun encodeKey(modifiers: Int, keyCode: Int, pressed: Boolean): ByteArray {
        val out = ByteArrayOutputStream(4)
        DataOutputStream(out).use { d ->
            d.writeByte(modifiers and 0xFF)
            d.writeShort(keyCode and 0xFFFF)
            d.writeByte(if (pressed) 1 else 0)
        }
        return wrap(PKT_KEYBOARD_KEY, out.toByteArray())
    }

    fun encodeText(text: String): ByteArray {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val trimmed = if (bytes.size > 4096) bytes.copyOf(4096) else bytes
        return wrap(PKT_KEYBOARD_TEXT, trimmed)
    }

    fun encodePlayStation(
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
        lightbarHex: String,
    ): ByteArray {
        val out = ByteArrayOutputStream(28)
        val cleanColor = runCatching {
            android.graphics.Color.parseColor(lightbarHex)
        }.getOrDefault(0xFF2B7FFF.toInt())
        DataOutputStream(out).use { d ->
            d.writeInt(buttonsMask)
            d.writeByte(dpadHat and 0x0F)
            d.writeShort((lx.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((ly.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((rx.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((ry.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeByte((l2.coerceIn(0f, 1f) * 255f).toInt())
            d.writeByte((r2.coerceIn(0f, 1f) * 255f).toInt())
            d.writeShort((gyroX.coerceIn(-10f, 10f) * 1000f).toInt())
            d.writeShort((gyroY.coerceIn(-10f, 10f) * 1000f).toInt())
            d.writeByte(if (touchActive) 1 else 0)
            d.writeShort((touchX.coerceIn(0f, 1f) * 1920f).toInt())
            d.writeShort((touchY.coerceIn(0f, 1f) * 942f).toInt())
            d.writeByte((cleanColor shr 16) and 0xFF)
            d.writeByte((cleanColor shr 8) and 0xFF)
            d.writeByte(cleanColor and 0xFF)
            d.writeByte(0)
        }
        return wrap(PKT_GAMEPAD_PS, out.toByteArray())
    }

    fun encodeXbox(
        buttonsMask: Int,
        dpadHat: Int,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        lt: Float,
        rt: Float,
    ): ByteArray {
        val out = ByteArrayOutputStream(15)
        DataOutputStream(out).use { d ->
            d.writeInt(buttonsMask)
            d.writeByte(dpadHat and 0x0F)
            d.writeShort((lx.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((ly.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((rx.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeShort((ry.coerceIn(-1f, 1f) * 32767f).toInt())
            d.writeByte((lt.coerceIn(0f, 1f) * 255f).toInt())
            d.writeByte((rt.coerceIn(0f, 1f) * 255f).toInt())
        }
        return wrap(PKT_GAMEPAD_XBOX, out.toByteArray())
    }

    fun encodeDisplayTouch(action: Int, normX: Float, normY: Float): ByteArray {
        val out = ByteArrayOutputStream(5)
        DataOutputStream(out).use { d ->
            d.writeByte(action and 0x0F)
            d.writeShort((normX.coerceIn(0f, 1f) * 10000f).toInt())
            d.writeShort((normY.coerceIn(0f, 1f) * 10000f).toInt())
        }
        return wrap(PKT_DISPLAY_TOUCH, out.toByteArray())
    }

    fun encodeHeartbeat(): ByteArray = wrap(PKT_HEARTBEAT, byteArrayOf(1))

    /** Sends requested resolution, FPS, JPEG quality, and monitor mode (0=mirror, 1=extended) to PC over USB. */
    fun encodeDisplayConfig(width: Int, height: Int, fps: Int, quality: Int, monitorMode: Int = 0): ByteArray {
        val out = ByteArrayOutputStream(7)
        DataOutputStream(out).use { d ->
            d.writeShort(width.coerceIn(480, 2560))
            d.writeShort(height.coerceIn(360, 1440))
            d.writeByte(fps.coerceIn(10, 60))
            d.writeByte(quality.coerceIn(30, 95))
            d.writeByte(monitorMode.coerceIn(0, 9))
        }
        return wrap(PKT_DISPLAY_CONFIG, out.toByteArray())
    }

    /** Standard USB HID Keyboard Usage IDs for common PC keys. */
    fun keyNameToHidCode(name: String): Int = when (name.uppercase()) {
        "ESC" -> 0x29
        "ENTER" -> 0x28
        "TAB" -> 0x2B
        "SPACE" -> 0x2C
        "BACKSPACE", "BKSP" -> 0x2A
        "DEL", "DELETE" -> 0x4C
        "HOME" -> 0x4A
        "END" -> 0x4D
        "PGUP" -> 0x4B
        "PGDN" -> 0x4E
        "UP" -> 0x52
        "DOWN" -> 0x51
        "LEFT" -> 0x50
        "RIGHT" -> 0x4F
        "CAPS" -> 0x39
        "PRTSC" -> 0x46
        "F1" -> 0x3A; "F2" -> 0x3B; "F3" -> 0x3C; "F4" -> 0x3D
        "F5" -> 0x3E; "F6" -> 0x3F; "F7" -> 0x40; "F8" -> 0x41
        "F9" -> 0x42; "F10" -> 0x43; "F11" -> 0x44; "F12" -> 0x45
        "VOL+" -> 0xE9; "VOL-" -> 0xEA; "MUTE" -> 0xE2; "PLAY" -> 0xCD
        "0" -> 0x27; "1" -> 0x1E; "2" -> 0x1F; "3" -> 0x20; "4" -> 0x21
        "5" -> 0x22; "6" -> 0x23; "7" -> 0x24; "8" -> 0x25; "9" -> 0x26
        "-" -> 0x2D; "=" -> 0x2E; "[" -> 0x2F; "]" -> 0x30; "\\" -> 0x31
        ";" -> 0x33; "'" -> 0x34; "`" -> 0x35; "," -> 0x36; "." -> 0x37; "/" -> 0x38
        else -> {
            if (name.length == 1 && name[0].uppercaseChar() in 'A'..'Z') {
                0x04 + (name[0].uppercaseChar() - 'A')
            } else {
                name.hashCode() and 0xFF
            }
        }
    }

    data class ConfigFsStatus(
        val hasConfigFsDir: Boolean,
        val hidDeviceNodes: List<String>,
        val hasSuBinary: Boolean,
    ) {
        val isRootReady: Boolean get() = hasSuBinary && (hasConfigFsDir || hidDeviceNodes.isNotEmpty())
    }

    fun probeConfigFs(): ConfigFsStatus {
        val configFs = runCatching { File("/config/usb_gadget").exists() }.getOrDefault(false)
        val hidNodes = runCatching {
            File("/dev").listFiles { f -> f.name.startsWith("hidg") }?.map { it.absolutePath } ?: emptyList()
        }.getOrDefault(emptyList())
        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/magisk")
        val hasSu = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        return ConfigFsStatus(configFs, hidNodes, hasSu)
    }

    /** Formats bytes into a short hex preview string for protocol inspector diagnostics. */
    fun toHexPreview(bytes: ByteArray, limit: Int = 12): String =
        bytes.take(limit).joinToString(" ") { "%02X".format(it) } +
            if (bytes.size > limit) " …" else ""
}
