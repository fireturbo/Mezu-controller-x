"""
محرك الأجهزة الافتراضية الحقيقي لـ Mezu Controller X:
- فأرة USB حقيقية (5 أزرار، تمرير عمودي وأفقي، عكس المحاور، سرعة مخصصة)
- لوحة مفاتيح HID + دعم النص العربي/Unicode عبر الحافظة الذكية مع استعادة المحتوى الأصلي
- ذراع PlayStation DualShock 4 حقيقية عبر ViGEmBus (جميع الأزرار + L3/R3 + التاتش باد + الاهتزاز الراجع)
- ذراع Xbox 360 حقيقية عبر ViGEmBus (جميع الأزرار + LS/RS + الاهتزاز الراجع)
- بث شاشة الكمبيوتر إلى الهاتف (mss + JPEG + لمس متعدد الشاشات)
- كاميرا ويب افتراضية (MJPEG -> pyvirtualcam لـ Zoom/Discord/OBS)
"""

from __future__ import annotations

import io
import math
import socket
import struct
import threading
import time
from typing import Callable, List, Optional

from config import AppConfig
from cursor_rescue import WindowsRawMouseInjector
from native_mouse import (
    LinuxUinputMouse,
    MacCoreGraphicsMouse,
    describe_native_mouse_backend,
)
from virtual_display import VirtualDisplayManager, count_monitors

# Optional OS control dependencies
try:
    from pynput.mouse import Button as MouseButton, Controller as MouseController
    from pynput.keyboard import Key as KbKey, Controller as KeyboardController
    HAS_PYNPUT = True
except Exception:
    HAS_PYNPUT = False
    MouseButton = None
    MouseController = None
    KbKey = None
    KeyboardController = None

try:
    import pyperclip
    HAS_PYPERCLIP = True
except Exception:
    HAS_PYPERCLIP = False
    pyperclip = None

try:
    import vgamepad as vg
    HAS_VGAMEPAD = True
except Exception:
    HAS_VGAMEPAD = False
    vg = None

try:
    import mss
    from PIL import Image
    HAS_SCREEN = True
except Exception:
    HAS_SCREEN = False
    mss = None
    Image = None

try:
    import cv2
    import pyvirtualcam
    HAS_VCAM = True
except Exception:
    HAS_VCAM = False
    cv2 = None
    pyvirtualcam = None

try:
    import tkinter as tk
    HAS_TK = True
except Exception:
    HAS_TK = False

# Protocol constants (MUST match HidProtocol.kt)
MAGIC = 0x55
FEEDBACK_MAGIC = 0xAA
PKT_RUMBLE_FEEDBACK = 0x01

PKT_MOUSE = 0x01
PKT_KEYBOARD_KEY = 0x02
PKT_KEYBOARD_TEXT = 0x03
PKT_GAMEPAD_PS = 0x04
PKT_GAMEPAD_XBOX = 0x05
PKT_DISPLAY_TOUCH = 0x06
PKT_HEARTBEAT = 0x07
PKT_DISPLAY_CONFIG = 0x08

MOD_CTRL = 0x01
MOD_SHIFT = 0x02
MOD_ALT = 0x04
MOD_META = 0x08

HID_PORT = 28900
WEBCAM_PORT = 28901
DISPLAY_PORT = 28902


def build_hid_key_map() -> dict:
    if not HAS_PYNPUT:
        return {}
    m = {
        0x28: KbKey.enter,
        0x29: KbKey.esc,
        0x2A: KbKey.backspace,
        0x2B: KbKey.tab,
        0x2C: KbKey.space,
        0x39: KbKey.caps_lock,
        0x46: KbKey.print_screen,
        0x4A: KbKey.home,
        0x4B: KbKey.page_up,
        0x4C: KbKey.delete,
        0x4D: KbKey.end,
        0x4E: KbKey.page_down,
        0x4F: KbKey.right,
        0x50: KbKey.left,
        0x51: KbKey.down,
        0x52: KbKey.up,
        0x3A: KbKey.f1, 0x3B: KbKey.f2, 0x3C: KbKey.f3, 0x3D: KbKey.f4,
        0x3E: KbKey.f5, 0x3F: KbKey.f6, 0x40: KbKey.f7, 0x41: KbKey.f8,
        0x42: KbKey.f9, 0x43: KbKey.f10, 0x44: KbKey.f11, 0x45: KbKey.f12,
        0xE9: getattr(KbKey, "media_volume_up", None),
        0xEA: getattr(KbKey, "media_volume_down", None),
        0xE2: getattr(KbKey, "media_volume_mute", None),
        0xCD: getattr(KbKey, "media_play_pause", None),
        0x2D: "-", 0x2E: "=", 0x2F: "[", 0x30: "]", 0x31: "\\",
        0x33: ";", 0x34: "'", 0x35: "`", 0x36: ",", 0x37: ".", 0x38: "/",
        0x27: "0", 0x1E: "1", 0x1F: "2", 0x20: "3", 0x21: "4",
        0x22: "5", 0x23: "6", 0x24: "7", 0x25: "8", 0x26: "9",
    }
    for i in range(26):
        m[0x04 + i] = chr(ord("a") + i)
    return {k: v for k, v in m.items() if v is not None}


HID_KEY_MAP = build_hid_key_map()


def list_monitors() -> List[str]:
    if not HAS_SCREEN:
        return ["1: الشاشة الرئيسية (mss غير مثبتة)"]
    try:
        with mss.mss() as sct:
            out = []
            for idx, mon in enumerate(sct.monitors):
                if idx == 0:
                    continue
                out.append(f"{idx}: {mon['width']}x{mon['height']} ({mon['left']},{mon['top']})")
            return out or ["0: الشاشة الكاملة"]
    except Exception:
        return ["1: الشاشة الرئيسية"]


def recv_exact(sock: socket.socket, n: int) -> bytes:
    buf = bytearray()
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise ConnectionError("تم إغلاق اتصال USB")
        buf.extend(chunk)
    return bytes(buf)


def _shape_axis(raw_val: int, deadzone: float, sensitivity: float) -> int:
    norm = raw_val / 32767.0
    if abs(norm) < deadzone:
        return 0
    sign = 1.0 if norm >= 0 else -1.0
    scaled = ((abs(norm) - deadzone) / max(0.05, 1.0 - deadzone)) * sensitivity
    return int(max(-1.0, min(1.0, sign * scaled)) * 32767.0)


def _shape_trigger(raw_val: int, sensitivity: float) -> int:
    return int(max(0, min(255, round(raw_val * sensitivity))))


class HidInjector:
    """Injects binary HID frames as real OS hardware devices respecting per-device AppConfig settings."""

    def __init__(
        self,
        get_cfg: Callable[[], AppConfig],
        log_fn: Callable[[str], None],
        send_feedback_fn: Callable[[int, int], None],
        on_mouse_buttons_fn: Optional[Callable[[int], None]] = None,
    ):
        self.get_cfg = get_cfg
        self.log = log_fn
        self.send_feedback = send_feedback_fn
        self.on_mouse_buttons = on_mouse_buttons_fn
        self.mouse = MouseController() if HAS_PYNPUT else None
        self.raw_mouse = WindowsRawMouseInjector()
        self.linux_uinput = LinuxUinputMouse(log_fn)
        self.mac_cg = MacCoreGraphicsMouse(log_fn)
        self.keyboard = KeyboardController() if HAS_PYNPUT else None
        self.prev_mouse_btns = 0
        self.last_cursor_pos = (500, 400)
        self.xbox_pad = None
        self.ds4_pad = None
        self.monitor_rect = {"left": 0, "top": 0, "width": 1920, "height": 1080}
        self.update_monitor(self.get_cfg().display.monitor_index)

    def _active_native_mouse(self):
        if self.linux_uinput.available:
            return self.linux_uinput
        if self.mac_cg.available:
            return self.mac_cg
        if self.raw_mouse.available:
            return self.raw_mouse
        return None

    def active_mouse_backend_label(self) -> str:
        return describe_native_mouse_backend(self.raw_mouse, self.linux_uinput, self.mac_cg)

    def get_cursor_pos(self) -> tuple[int, int]:
        for backend in (self.mac_cg, self.raw_mouse):
            if backend.available:
                pos = backend.get_cursor_pos()
                if pos is not None:
                    self.last_cursor_pos = pos
                    return pos
        if self.mouse is not None:
            try:
                p = self.mouse.position
                if p is not None and len(p) == 2:
                    self.last_cursor_pos = (int(p[0]), int(p[1]))
                    return self.last_cursor_pos
            except Exception:
                pass
        return self.last_cursor_pos

    def update_monitor(self, idx: int) -> None:
        if not HAS_SCREEN:
            return
        try:
            with mss.mss() as sct:
                safe = idx if idx < len(sct.monitors) else (1 if len(sct.monitors) > 1 else 0)
                self.monitor_rect = dict(sct.monitors[safe])
        except Exception:
            pass

    def _on_xbox_rumble(self, client, target, large_motor, small_motor, led_number, user_data):
        xcfg = self.get_cfg().xbox
        if xcfg.rumble_enabled:
            scale = max(0.0, min(1.0, xcfg.rumble_intensity))
            self.send_feedback(int(large_motor * scale), int(small_motor * scale))

    def _on_ds4_rumble(self, client, target, large_motor, small_motor, color, user_data):
        pcfg = self.get_cfg().playstation
        if pcfg.rumble_enabled:
            scale = max(0.0, min(1.0, pcfg.rumble_intensity))
            self.send_feedback(int(large_motor * scale), int(small_motor * scale))

    def register_xbox(self) -> bool:
        if not HAS_VGAMEPAD:
            self.log("[XBOX] مكتبة vgamepad غير مثبتة — افتح تبويب «التعريفات والتثبيت».")
            return False
        if self.xbox_pad is not None:
            return True
        try:
            self.xbox_pad = vg.VX360Gamepad()
            try:
                self.xbox_pad.register_notification(callback_function=self._on_xbox_rumble)
            except Exception:
                pass
            self.log("[XBOX] تم تسجيل ذراع Xbox 360 حقيقية في النظام (مع دعم اهتزاز اللعبة) ✓")
            return True
        except Exception as exc:
            self.log(f"[XBOX] فشل التسجيل (تأكد من تثبيت تعريف ViGEmBus): {exc}")
            return False

    def unregister_xbox(self) -> None:
        if self.xbox_pad is not None:
            try:
                self.xbox_pad.reset()
                self.xbox_pad.update()
            except Exception:
                pass
            self.xbox_pad = None
            self.log("[XBOX] تم فصل ذراع Xbox الافتراضية.")

    def register_ds4(self) -> bool:
        if not HAS_VGAMEPAD:
            self.log("[PS] مكتبة vgamepad غير مثبتة — افتح تبويب «التعريفات والتثبيت».")
            return False
        if self.ds4_pad is not None:
            return True
        try:
            self.ds4_pad = vg.VDS4Gamepad()
            try:
                self.ds4_pad.register_notification(callback_function=self._on_ds4_rumble)
            except Exception:
                pass
            self.log("[PS] تم تسجيل ذراع PlayStation DualShock 4 حقيقية في النظام (مع دعم الاهتزاز) ✓")
            return True
        except Exception as exc:
            self.log(f"[PS] فشل التسجيل (تأكد من تثبيت تعريف ViGEmBus): {exc}")
            return False

    def unregister_ds4(self) -> None:
        if self.ds4_pad is not None:
            try:
                self.ds4_pad.reset()
                self.ds4_pad.update()
            except Exception:
                pass
            self.ds4_pad = None
            self.log("[PS] تم فصل ذراع PlayStation الافتراضية.")

    def handle_mouse(self, payload: bytes) -> None:
        mcfg = self.get_cfg().mouse
        if not mcfg.enabled or len(payload) < 9:
            return
        native = self._active_native_mouse()
        use_native = native is not None and (
            native is not self.raw_mouse or bool(getattr(mcfg, "prefer_raw_sendinput_windows", True))
        )
        if not use_native and not self.mouse:
            return
        btns, dx, dy, wv, wh = struct.unpack(">Bhhhh", payload[:9])

        if mcfg.invert_x:
            dx = -dx
        if mcfg.invert_y:
            dy = -dy
        sdx = int(round(dx * mcfg.sensitivity))
        sdy = int(round(dy * mcfg.sensitivity))
        if sdx != 0 or sdy != 0:
            moved = native.move_relative(sdx, sdy) if use_native else False
            if moved:
                pos = native.get_cursor_pos()
                if pos is not None:
                    self.last_cursor_pos = pos
                else:
                    self.last_cursor_pos = (self.last_cursor_pos[0] + sdx, self.last_cursor_pos[1] + sdy)
            elif self.mouse:
                self.mouse.move(sdx, sdy)
                self.last_cursor_pos = (self.last_cursor_pos[0] + sdx, self.last_cursor_pos[1] + sdy)

        if wv != 0 or wh != 0:
            dir_mul = -1.0 if mcfg.natural_scroll else 1.0
            sx_val = int(round(wh * mcfg.scroll_speed))
            sy_val = int(round(-wv * mcfg.scroll_speed * dir_mul))
            scrolled = native.scroll(sx_val, sy_val) if use_native else False
            if not scrolled and self.mouse:
                self.mouse.scroll(sx_val, sy_val)

        if mcfg.swap_buttons:
            btn_defs = [(0x01, "right", MouseButton.right if MouseButton else None),
                        (0x02, "left", MouseButton.left if MouseButton else None)]
        else:
            btn_defs = [(0x01, "left", MouseButton.left if MouseButton else None),
                        (0x02, "right", MouseButton.right if MouseButton else None)]
        btn_defs.append((0x04, "middle", MouseButton.middle if MouseButton else None))
        btn_defs.append((0x08, "x1", getattr(MouseButton, "x1", None) if MouseButton else None))
        btn_defs.append((0x10, "x2", getattr(MouseButton, "x2", None) if MouseButton else None))

        for mask, raw_name, button in btn_defs:
            was = (self.prev_mouse_btns & mask) != 0
            now = (btns & mask) != 0
            if now != was:
                sent = native.press_button(raw_name, now) if use_native else False
                if not sent and self.mouse and button is not None:
                    if now:
                        self.mouse.press(button)
                    else:
                        self.mouse.release(button)

        if btns != self.prev_mouse_btns and self.on_mouse_buttons is not None:
            self.on_mouse_buttons(btns)
        self.prev_mouse_btns = btns

    def handle_key(self, payload: bytes) -> None:
        kcfg = self.get_cfg().keyboard
        if not kcfg.enabled or not self.keyboard or len(payload) < 4:
            return
        mod, hid_code, down = struct.unpack(">BHB", payload[:4])
        key_obj = HID_KEY_MAP.get(hid_code)
        if key_obj is None:
            return
        mod_keys = []
        if mod & MOD_CTRL:
            mod_keys.append(KbKey.ctrl)
        if mod & MOD_SHIFT:
            mod_keys.append(KbKey.shift)
        if mod & MOD_ALT:
            mod_keys.append(KbKey.alt)
        if mod & MOD_META:
            mod_keys.append(KbKey.cmd)

        if down:
            for mk in mod_keys:
                self.keyboard.press(mk)
            self.keyboard.press(key_obj)
        else:
            self.keyboard.release(key_obj)
            for mk in reversed(mod_keys):
                self.keyboard.release(mk)

    def handle_text(self, payload: bytes) -> None:
        kcfg = self.get_cfg().keyboard
        if not kcfg.enabled or not self.keyboard:
            return
        text = payload.decode("utf-8", errors="ignore")
        if not text:
            return
        try:
            if all(ord(c) < 128 for c in text) or not kcfg.clipboard_fallback_unicode:
                self.keyboard.type(text)
                return
        except Exception:
            pass

        # Arabic / Unicode smart clipboard paste with backup/restore
        if kcfg.clipboard_fallback_unicode and HAS_PYPERCLIP:
            try:
                old_clip = pyperclip.paste() if kcfg.restore_clipboard_after_paste else None
                pyperclip.copy(text)
                time.sleep(0.03)
                self.keyboard.press(KbKey.ctrl)
                self.keyboard.press("v")
                self.keyboard.release("v")
                self.keyboard.release(KbKey.ctrl)
                if kcfg.restore_clipboard_after_paste and old_clip is not None:
                    time.sleep(0.08)
                    pyperclip.copy(old_clip)
                return
            except Exception as exc:
                self.log(f"[KEY] تعذر لصق النص عبر الحافظة: {exc}")

        if HAS_TK:
            try:
                tmp = tk.Tk()
                tmp.withdraw()
                tmp.clipboard_clear()
                tmp.clipboard_append(text)
                tmp.update()
                tmp.destroy()
                self.keyboard.press(KbKey.ctrl)
                self.keyboard.press("v")
                self.keyboard.release("v")
                self.keyboard.release(KbKey.ctrl)
            except Exception as exc:
                self.log(f"[KEY] تعذر كتابة النص: {exc}")

    def handle_xbox(self, payload: bytes) -> None:
        xcfg = self.get_cfg().xbox
        if not xcfg.enabled or len(payload) < 15:
            return
        if self.xbox_pad is None and xcfg.auto_register:
            self.register_xbox()
        pad = self.xbox_pad
        if pad is None:
            return

        btns, hat, lx, ly, rx, ry, lt, rt = struct.unpack(">IBhhhhBB", payload[:15])
        pad.reset()
        bit_map = [
            (1 << 0, vg.XUSB_BUTTON.XUSB_GAMEPAD_A),
            (1 << 1, vg.XUSB_BUTTON.XUSB_GAMEPAD_B),
            (1 << 2, vg.XUSB_BUTTON.XUSB_GAMEPAD_X),
            (1 << 3, vg.XUSB_BUTTON.XUSB_GAMEPAD_Y),
            (1 << 4, vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_SHOULDER),
            (1 << 5, vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_SHOULDER),
            (1 << 6, vg.XUSB_BUTTON.XUSB_GAMEPAD_BACK),
            (1 << 7, vg.XUSB_BUTTON.XUSB_GAMEPAD_START),
            (1 << 8, vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_THUMB),
            (1 << 9, vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_THUMB),
            (1 << 10, vg.XUSB_BUTTON.XUSB_GAMEPAD_GUIDE),
        ]
        for bit, xbtn in bit_map:
            if btns & bit:
                pad.press_button(button=xbtn)
        if hat in (0, 1, 7):
            pad.press_button(vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_UP)
        if hat in (3, 4, 5):
            pad.press_button(vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_DOWN)
        if hat in (5, 6, 7):
            pad.press_button(vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_LEFT)
        if hat in (1, 2, 3):
            pad.press_button(vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_RIGHT)

        eff_ly = ly if xcfg.invert_y else -ly
        eff_ry = ry if xcfg.invert_y else -ry
        pad.left_joystick(
            x_value=_shape_axis(lx, xcfg.deadzone, xcfg.stick_sensitivity),
            y_value=_shape_axis(eff_ly, xcfg.deadzone, xcfg.stick_sensitivity),
        )
        pad.right_joystick(
            x_value=_shape_axis(rx, xcfg.deadzone, xcfg.stick_sensitivity),
            y_value=_shape_axis(eff_ry, xcfg.deadzone, xcfg.stick_sensitivity),
        )
        pad.left_trigger(value=_shape_trigger(lt, xcfg.trigger_sensitivity))
        pad.right_trigger(value=_shape_trigger(rt, xcfg.trigger_sensitivity))
        pad.update()

    def handle_playstation(self, payload: bytes) -> None:
        pcfg = self.get_cfg().playstation
        if not pcfg.enabled or len(payload) < 15:
            return
        if self.ds4_pad is None and pcfg.auto_register:
            self.register_ds4()
        pad = self.ds4_pad
        if pad is None:
            return

        btns, hat, lx, ly, rx, ry, l2, r2 = struct.unpack(">IBhhhhBB", payload[:15])
        pad.reset()
        bit_map = [
            (1 << 0, vg.DS4_BUTTONS.DS4_BUTTON_CROSS),
            (1 << 1, vg.DS4_BUTTONS.DS4_BUTTON_CIRCLE),
            (1 << 2, vg.DS4_BUTTONS.DS4_BUTTON_SQUARE),
            (1 << 3, vg.DS4_BUTTONS.DS4_BUTTON_TRIANGLE),
            (1 << 4, vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_LEFT),
            (1 << 5, vg.DS4_BUTTONS.DS4_BUTTON_SHOULDER_RIGHT),
            (1 << 8, vg.DS4_BUTTONS.DS4_BUTTON_SHARE),
            (1 << 9, vg.DS4_BUTTONS.DS4_BUTTON_OPTIONS),
            (1 << 10, vg.DS4_BUTTONS.DS4_BUTTON_THUMB_LEFT),
            (1 << 11, vg.DS4_BUTTONS.DS4_BUTTON_THUMB_RIGHT),
        ]
        for bit, dbtn in bit_map:
            if btns & bit:
                pad.press_button(button=dbtn)
        if btns & (1 << 12):
            pad.press_special_button(vg.DS4_SPECIAL_BUTTONS.DS4_SPECIAL_BUTTON_PS)
        hat_map = {
            0: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_NORTH,
            1: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_NORTHEAST,
            2: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_EAST,
            3: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_SOUTHEAST,
            4: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_SOUTH,
            5: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_SOUTHWEST,
            6: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_WEST,
            7: vg.DS4_DPAD_DIRECTIONS.DS4_BUTTON_DPAD_NORTHWEST,
        }
        if hat in hat_map:
            pad.directional_pad(direction=hat_map[hat])

        eff_ly = ly if pcfg.invert_y else -ly
        eff_ry = ry if pcfg.invert_y else -ry
        pad.left_joystick(
            x_value=_shape_axis(lx, pcfg.deadzone, pcfg.stick_sensitivity),
            y_value=_shape_axis(eff_ly, pcfg.deadzone, pcfg.stick_sensitivity),
        )
        pad.right_joystick(
            x_value=_shape_axis(rx, pcfg.deadzone, pcfg.stick_sensitivity),
            y_value=_shape_axis(eff_ry, pcfg.deadzone, pcfg.stick_sensitivity),
        )
        pad.left_trigger(value=_shape_trigger(l2, pcfg.trigger_sensitivity))
        pad.right_trigger(value=_shape_trigger(r2, pcfg.trigger_sensitivity))
        pad.update()

        if pcfg.touchpad_moves_cursor and len(payload) >= 24:
            touch_active, tx, ty = struct.unpack(">BHH", payload[19:24])
            if touch_active:
                px = int(self.monitor_rect["left"] + (tx / 1920.0) * self.monitor_rect["width"])
                py = int(self.monitor_rect["top"] + (ty / 942.0) * self.monitor_rect["height"])
                native = self._active_native_mouse()
                moved = native.move_absolute(px, py) if native and hasattr(native, "move_absolute") else False
                if not moved and self.mouse:
                    self.mouse.position = (px, py)
                self.last_cursor_pos = (px, py)

    def _move_pointer_abs(self, x: int, y: int) -> None:
        native = self._active_native_mouse()
        moved = native.move_absolute(x, y) if native and hasattr(native, "move_absolute") else False
        if not moved and self.mouse:
            self.mouse.position = (x, y)
        self.last_cursor_pos = (x, y)

    def _click_pointer_btn(self, btn_name: str, down: bool) -> None:
        native = self._active_native_mouse()
        sent = native.press_button(btn_name, down) if native else False
        if not sent and self.mouse and MouseButton is not None:
            btn_obj = MouseButton.right if btn_name == "right" else MouseButton.left
            if down:
                self.mouse.press(btn_obj)
            else:
                self.mouse.release(btn_obj)

    def handle_display_touch(self, payload: bytes) -> None:
        dcfg = self.get_cfg().display
        if not dcfg.touch_enabled or len(payload) < 5:
            return
        action, nx, ny = struct.unpack(">BHH", payload[:5])
        if action == 5:
            # Vertical two-finger scroll: ny centered at 5000
            delta = int(round((ny - 5000) / 100.0))
            if delta != 0:
                native = self._active_native_mouse()
                scrolled = native.scroll(0, delta) if native else False
                if not scrolled and self.mouse:
                    self.mouse.scroll(0, delta)
            return

        x = int(self.monitor_rect["left"] + (nx / 10000.0) * self.monitor_rect["width"])
        y = int(self.monitor_rect["top"] + (ny / 10000.0) * self.monitor_rect["height"])
        if action == 0:
            self._move_pointer_abs(x, y)
            self._click_pointer_btn("left", True)
        elif action == 1:
            self._move_pointer_abs(x, y)
            self._click_pointer_btn("left", False)
        elif action == 2:
            self._move_pointer_abs(x, y)
        elif action == 3:
            # Right click (long press)
            self._move_pointer_abs(x, y)
            self._click_pointer_btn("right", True)
            self._click_pointer_btn("right", False)
        elif action == 4:
            # Double left click
            self._move_pointer_abs(x, y)
            for _ in range(2):
                self._click_pointer_btn("left", True)
                self._click_pointer_btn("left", False)

    def close(self) -> None:
        self.unregister_ds4()
        self.unregister_xbox()
        self.linux_uinput.close()
        self.mac_cg.close()


class UsbHubPcEngine:
    """Coordinates HID bridge, display streamer, virtual webcam, and rumble feedback."""

    def __init__(
        self,
        get_cfg: Callable[[], AppConfig],
        log_fn: Callable[[str], None],
        on_status_fn: Callable[[str, str], None],
        on_mouse_buttons_fn: Optional[Callable[[int], None]] = None,
    ):
        self.get_cfg = get_cfg
        self.log = log_fn
        self.on_status = on_status_fn
        self._active_hid_sock: Optional[socket.socket] = None
        self._sock_lock = threading.Lock()
        self.injector = HidInjector(get_cfg, log_fn, self.send_rumble_feedback, on_mouse_buttons_fn)
        self.vdisplay = VirtualDisplayManager(log_fn)
        self.running_hid = False
        self.running_display = False
        self.running_vcam = False

    def send_rumble_feedback(self, large_motor: int, small_motor: int) -> None:
        packet = struct.pack(">BBBB", FEEDBACK_MAGIC, PKT_RUMBLE_FEEDBACK, large_motor & 0xFF, small_motor & 0xFF)
        with self._sock_lock:
            if self._active_hid_sock is not None:
                try:
                    self._active_hid_sock.sendall(packet)
                except Exception:
                    pass

    def test_rumble(self) -> None:
        def run():
            self.log("[TEST] إرسال نبضة اهتزاز تجريبية إلى الهاتف...")
            self.send_rumble_feedback(210, 140)
            time.sleep(0.35)
            self.send_rumble_feedback(0, 0)
        threading.Thread(target=run, daemon=True).start()

    def start_hid(self) -> None:
        if self.running_hid:
            return
        self.running_hid = True
        threading.Thread(target=self._hid_loop, daemon=True).start()

    def restart_hid_connection(self) -> None:
        """Drops any active stale phone socket so the HID loop immediately connects to a newly forwarded phone."""
        with self._sock_lock:
            if self._active_hid_sock is not None:
                try:
                    self._active_hid_sock.close()
                except Exception:
                    pass
                self._active_hid_sock = None
        if not self.running_hid:
            self.start_hid()

    def stop_hid(self) -> None:
        self.running_hid = False
        with self._sock_lock:
            if self._active_hid_sock is not None:
                try:
                    self._active_hid_sock.close()
                except Exception:
                    pass
                self._active_hid_sock = None
        self.on_status("HID", "متوقف")

    def _hid_loop(self) -> None:
        while self.running_hid:
            try:
                self.on_status("HID", "جاري الاتصال...")
                with socket.create_connection(("127.0.0.1", HID_PORT), timeout=4) as sock:
                    sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                    sock.settimeout(None)
                    with self._sock_lock:
                        self._active_hid_sock = sock
                    self.on_status("HID", "متصل عبر USB ✓")
                    self.log("[HID] تم الاتصال بتطبيق الهاتف — جميع أجهزة التحكم الافتراضية جاهزة!")
                    while self.running_hid:
                        hdr = recv_exact(sock, 5)
                        magic, ver, ptype, plen = struct.unpack(">BBBH", hdr)
                        if magic != MAGIC:
                            continue
                        payload = recv_exact(sock, plen) if plen > 0 else b""
                        if ptype == PKT_MOUSE:
                            self.injector.handle_mouse(payload)
                        elif ptype == PKT_KEYBOARD_KEY:
                            self.injector.handle_key(payload)
                        elif ptype == PKT_KEYBOARD_TEXT:
                            self.injector.handle_text(payload)
                        elif ptype == PKT_GAMEPAD_PS:
                            self.injector.handle_playstation(payload)
                        elif ptype == PKT_GAMEPAD_XBOX:
                            self.injector.handle_xbox(payload)
                        elif ptype == PKT_DISPLAY_TOUCH:
                            self.injector.handle_display_touch(payload)
                        elif ptype == PKT_DISPLAY_CONFIG and len(payload) >= 6:
                            w, h, fps, q = struct.unpack(">HHBB", payload[:6])
                            dcfg = self.get_cfg().display
                            dcfg.width = max(480, min(2560, w))
                            dcfg.height = max(360, min(1440, h))
                            dcfg.fps = max(10, min(60, fps))
                            dcfg.quality = max(30, min(95, q))
                            if len(payload) >= 7:
                                mon_mode = payload[6]
                                if mon_mode == 0:
                                    dcfg.monitor_index = 1
                                    self.injector.update_monitor(1)
                                elif mon_mode == 1:
                                    ok, msg = self.vdisplay.try_enable_secondary_display(dcfg.width, dcfg.height, dcfg.fps)
                                    self.log(f"[DISPLAY] {msg}")
                                    if ok and count_monitors() >= 2:
                                        dcfg.monitor_index = 2
                                        self.injector.update_monitor(2)
                                elif mon_mode >= 2:
                                    dcfg.monitor_index = mon_mode
                                    self.injector.update_monitor(mon_mode)
                            self.log(f"[DISPLAY] استلام إعدادات البث من الهاتف: {dcfg.width}x{dcfg.height} @ {dcfg.fps}fps (شاشة {dcfg.monitor_index})")
            except Exception as exc:
                self.on_status("HID", "بانتظار الهاتف")
                with self._sock_lock:
                    self._active_hid_sock = None
                if self.running_hid:
                    time.sleep(2.0)

    def start_display_stream(self) -> None:
        if not HAS_SCREEN:
            self.log("[DISPLAY] يجب تثبيت mss و Pillow من تبويب «التعريفات والتثبيت».")
            return
        if self.running_display:
            return
        self.running_display = True
        threading.Thread(target=self._display_loop, daemon=True).start()

    def stop_display_stream(self) -> None:
        self.running_display = False
        self.on_status("DISPLAY", "متوقف")

    def _display_loop(self) -> None:
        with mss.mss() as sct:
            while self.running_display:
                try:
                    self.on_status("DISPLAY", "بانتظار الهاتف...")
                    with socket.create_connection(("127.0.0.1", DISPLAY_PORT), timeout=4) as sock:
                        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                        self.on_status("DISPLAY", "يبث الشاشة ✓")
                        self.log("[DISPLAY] بدأ بث شاشة الكمبيوتر إلى الهاتف.")
                        while self.running_display:
                            t0 = time.perf_counter()
                            dcfg = self.get_cfg().display
                            mon_idx = dcfg.monitor_index if dcfg.monitor_index < len(sct.monitors) else (1 if len(sct.monitors) > 1 else 0)
                            mon = sct.monitors[mon_idx]
                            self.injector.monitor_rect = dict(mon)
                            raw = sct.grab(mon)
                            img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
                            img.thumbnail((dcfg.width, dcfg.height), Image.BILINEAR)
                            buf = io.BytesIO()
                            img.save(buf, format="JPEG", quality=dcfg.quality, optimize=False)
                            jpg = buf.getvalue()
                            sock.sendall(struct.pack(">I", len(jpg)) + jpg)
                            elapsed = time.perf_counter() - t0
                            target = 1.0 / max(1, dcfg.fps)
                            if elapsed < target:
                                time.sleep(target - elapsed)
                except Exception:
                    self.on_status("DISPLAY", "إعادة الاتصال...")
                    if self.running_display:
                        time.sleep(2.0)

    def start_virtual_webcam(self) -> None:
        if not HAS_VCAM:
            self.log("[VCAM] ثبّت OpenCV و pyvirtualcam من تبويب «التعريفات والتثبيت».")
            return
        if self.running_vcam:
            return
        self.running_vcam = True
        threading.Thread(target=self._vcam_loop, daemon=True).start()

    def stop_virtual_webcam(self) -> None:
        self.running_vcam = False
        self.on_status("VCAM", "متوقف")

    def _vcam_loop(self) -> None:
        cap = cv2.VideoCapture(f"http://127.0.0.1:{WEBCAM_PORT}/")
        if not cap.isOpened():
            self.log("[VCAM] شغّل «بدء بث USB» داخل شاشة كاميرا الويب في الهاتف أولاً.")
            self.running_vcam = False
            self.on_status("VCAM", "غير متاح")
            return
        w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)) or 1280
        h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT)) or 720
        try:
            fps = max(15, min(60, int(self.get_cfg().webcam.fps)))
            with pyvirtualcam.Camera(width=w, height=h, fps=fps) as cam:
                self.on_status("VCAM", "كاميرا افتراضية نشطة ✓")
                self.log(f"[VCAM] تم تفعيل الكاميرا الافتراضية: {cam.device} ({w}x{h})")
                while self.running_vcam:
                    ret, frame = cap.read()
                    if not ret:
                        time.sleep(0.05)
                        continue
                    wcfg = self.get_cfg().webcam
                    if wcfg.mirror_horizontal:
                        frame = cv2.flip(frame, 1)
                    if wcfg.flip_vertical:
                        frame = cv2.flip(frame, 0)
                    cam.send(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))
                    cam.sleep_until_next_frame()
        except Exception as exc:
            self.log(f"[VCAM] تعذر تشغيل الكاميرا الافتراضية: {exc}")
        finally:
            cap.release()
            self.running_vcam = False
            self.on_status("VCAM", "متوقف")

    def shutdown(self) -> None:
        self.stop_hid()
        self.stop_display_stream()
        self.stop_virtual_webcam()
        self.vdisplay.cleanup()
        self.injector.close()
