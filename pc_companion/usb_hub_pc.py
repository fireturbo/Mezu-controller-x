"""
محول USB — برنامج الكمبيوتر الشامل (Windows / Linux / macOS)
يتصل بالهاتف عبر كابل USB (ADB Forward) ويوفر وظائف حقيقية مطابقة للعتاد الأصلي:
  1. الفأرة: حركة، أزرار (يسار/يمين/أوسط/السابق/التالي)، سحب وإفلات، تمرير عمودي وأفقي
  2. لوحة المفاتيح: جميع مفاتيح HID + اختصارات + نص عربي/إنجليزي (مع لصق الحافظة الذكي)
  3. ذراع PlayStation (DualShock 4 عبر ViGEmBus): عصي تناظرية، L3/R3، D-Pad، L2/R2، Touchpad، واهتزاز راجع للهاتف!
  4. ذراع Xbox (Xbox 360 عبر ViGEmBus): عصي تناظرية، LS/RS، D-Pad، LT/RT، A/B/X/Y، LB/RB، واهتزاز راجع للهاتف!
  5. بث شاشة الكمبيوتر إلى الهاتف (mss + JPEG عبر TCP:28902) مع اختيار الشاشة والتحكم باللمس
  6. كاميرا ويب افتراضية حقيقية (CameraX MJPEG -> pyvirtualcam داخل Zoom/Discord/OBS)
"""

from __future__ import annotations

import io
import queue
import socket
import struct
import subprocess
import sys
import threading
import time
import webbrowser
from dataclasses import dataclass
from typing import Optional

# ----- Optional real OS control libraries -----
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
    from tkinter import ttk, scrolledtext
    HAS_TK = True
except Exception:
    HAS_TK = False

# ----- Protocol Constants (MUST match HidProtocol.kt) -----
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


def build_hid_key_map():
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


@dataclass
class StreamConfig:
    width: int = 1280
    height: int = 720
    fps: int = 30
    quality: int = 65
    monitor_index: int = 1


def recv_exact(sock: socket.socket, n: int) -> bytes:
    buf = bytearray()
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise ConnectionError("USB stream closed")
        buf.extend(chunk)
    return bytes(buf)


def run_adb_forwards(log_fn) -> bool:
    ok_all = True
    for port in (HID_PORT, WEBCAM_PORT, DISPLAY_PORT, 28903):
        try:
            res = subprocess.run(
                ["adb", "forward", f"tcp:{port}", f"tcp:{port}"],
                capture_output=True,
                text=True,
                timeout=8,
            )
            if res.returncode != 0:
                ok_all = False
                log_fn(f"[ADB] خطأ منفذ {port}: {res.stderr.strip() or res.stdout.strip()}")
        except FileNotFoundError:
            log_fn("[ADB] أمر adb غير موجود في PATH — ثبّت Android Platform Tools.")
            return False
        except Exception as exc:
            log_fn(f"[ADB] تعذر توجيه المنفذ {port}: {exc}")
            ok_all = False
    if ok_all:
        log_fn("[ADB] تم فتح أنفاق USB بنجاح (28900 / 28901 / 28902 / 28903).")
    return ok_all


class HidInjector:
    """Translates binary HID packets into real OS input events + routes game rumble back to phone."""

    def __init__(self, log_fn, send_feedback_fn):
        self.log = log_fn
        self.send_feedback = send_feedback_fn
        self.mouse = MouseController() if HAS_PYNPUT else None
        self.keyboard = KeyboardController() if HAS_PYNPUT else None
        self.prev_mouse_btns = 0
        self.xbox_pad = None
        self.ds4_pad = None
        self.monitor_rect = {"left": 0, "top": 0, "width": 1920, "height": 1080}
        self._detect_monitor(1)

    def _detect_monitor(self, idx: int):
        if HAS_SCREEN:
            try:
                with mss.mss() as sct:
                    safe = idx if idx < len(sct.monitors) else (1 if len(sct.monitors) > 1 else 0)
                    self.monitor_rect = dict(sct.monitors[safe])
            except Exception:
                pass

    def _on_xbox_rumble(self, client, target, large_motor, small_motor, led_number, user_data):
        self.send_feedback(int(large_motor), int(small_motor))

    def _on_ds4_rumble(self, client, target, large_motor, small_motor, color, user_data):
        self.send_feedback(int(large_motor), int(small_motor))

    def _ensure_xbox(self):
        if not HAS_VGAMEPAD:
            return None
        if self.xbox_pad is None:
            try:
                self.xbox_pad = vg.VX360Gamepad()
                try:
                    self.xbox_pad.register_notification(callback_function=self._on_xbox_rumble)
                except Exception:
                    pass
                self.log("[XBOX] تم تسجيل ذراع Xbox 360 حقيقية مع دعم اهتزاز اللعبة.")
            except Exception as exc:
                self.log(f"[XBOX] فشل إنشاء الذراع (هل ViGEmBus مثبت؟): {exc}")
        return self.xbox_pad

    def _ensure_ds4(self):
        if not HAS_VGAMEPAD:
            return None
        if self.ds4_pad is None:
            try:
                self.ds4_pad = vg.VDS4Gamepad()
                try:
                    self.ds4_pad.register_notification(callback_function=self._on_ds4_rumble)
                except Exception:
                    pass
                self.log("[PS] تم تسجيل ذراع DualShock 4 حقيقية مع دعم اهتزاز اللعبة.")
            except Exception as exc:
                self.log(f"[PS] فشل إنشاء الذراع (هل ViGEmBus مثبت؟): {exc}")
        return self.ds4_pad

    def handle_mouse(self, payload: bytes):
        btns, dx, dy, wv, wh = struct.unpack(">Bhhhh", payload)
        if not self.mouse:
            return
        if dx != 0 or dy != 0:
            self.mouse.move(dx, dy)
        if wv != 0 or wh != 0:
            self.mouse.scroll(wh, -wv)

        btn_map = [
            (0x01, MouseButton.left),
            (0x02, MouseButton.right),
            (0x04, MouseButton.middle),
        ]
        if hasattr(MouseButton, "x1"):
            btn_map.append((0x08, MouseButton.x1))
        if hasattr(MouseButton, "x2"):
            btn_map.append((0x10, MouseButton.x2))

        for mask, button in btn_map:
            was = (self.prev_mouse_btns & mask) != 0
            now = (btns & mask) != 0
            if now and not was:
                self.mouse.press(button)
            elif was and not now:
                self.mouse.release(button)
        self.prev_mouse_btns = btns

    def handle_key(self, payload: bytes):
        mod, hid_code, down = struct.unpack(">BHB", payload)
        if not self.keyboard:
            return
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

    def handle_text(self, payload: bytes):
        text = payload.decode("utf-8", errors="ignore")
        if not self.keyboard or not text:
            return
        try:
            self.keyboard.type(text)
        except Exception:
            # Fallback clipboard paste for Arabic/Unicode if keyboard layout refuses direct typing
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

    def handle_xbox(self, payload: bytes):
        btns, hat, lx, ly, rx, ry, lt, rt = struct.unpack(">IBhhhhBB", payload)
        pad = self._ensure_xbox()
        if pad is None:
            return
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
        pad.left_joystick(x_value=lx, y_value=-ly)
        pad.right_joystick(x_value=rx, y_value=-ry)
        pad.left_trigger(value=lt)
        pad.right_trigger(value=rt)
        pad.update()

    def handle_playstation(self, payload: bytes):
        if len(payload) < 15:
            return
        btns, hat, lx, ly, rx, ry, l2, r2 = struct.unpack(">IBhhhhBB", payload[:15])
        pad = self._ensure_ds4()
        if pad is None:
            return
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
        pad.left_joystick(x_value=lx, y_value=-ly)
        pad.right_joystick(x_value=rx, y_value=-ry)
        pad.left_trigger(value=l2)
        pad.right_trigger(value=r2)
        pad.update()

        # Optional DS4 Touchpad coordinates -> PC cursor when touching DualSense pad
        if len(payload) >= 24 and self.mouse:
            touch_active, tx, ty = struct.unpack(">BHH", payload[19:24])
            if touch_active:
                px = int(self.monitor_rect["left"] + (tx / 1920.0) * self.monitor_rect["width"])
                py = int(self.monitor_rect["top"] + (ty / 942.0) * self.monitor_rect["height"])
                self.mouse.position = (px, py)

    def handle_display_touch(self, payload: bytes):
        action, nx, ny = struct.unpack(">BHH", payload)
        if not self.mouse:
            return
        x = int(self.monitor_rect["left"] + (nx / 10000.0) * self.monitor_rect["width"])
        y = int(self.monitor_rect["top"] + (ny / 10000.0) * self.monitor_rect["height"])
        if action in (0, 2):
            self.mouse.position = (x, y)
            if action == 0:
                self.mouse.press(MouseButton.left)
        elif action == 1:
            self.mouse.release(MouseButton.left)


class UsbHubPcEngine:
    def __init__(self, log_fn, on_status_fn):
        self.log = log_fn
        self.on_status = on_status_fn
        self._active_hid_sock: Optional[socket.socket] = None
        self._sock_lock = threading.Lock()
        self.injector = HidInjector(log_fn, self.send_rumble_feedback)
        self.stream_cfg = StreamConfig()
        self.running_hid = False
        self.running_display = False
        self.running_vcam = False

    def send_rumble_feedback(self, large_motor: int, small_motor: int):
        packet = struct.pack(">BBBB", FEEDBACK_MAGIC, PKT_RUMBLE_FEEDBACK, large_motor & 0xFF, small_motor & 0xFF)
        with self._sock_lock:
            if self._active_hid_sock is not None:
                try:
                    self._active_hid_sock.sendall(packet)
                except Exception:
                    pass

    def start_hid(self):
        if self.running_hid:
            return
        self.running_hid = True
        threading.Thread(target=self._hid_loop, daemon=True).start()

    def stop_hid(self):
        self.running_hid = False

    def _hid_loop(self):
        while self.running_hid:
            try:
                self.on_status("HID", "جاري الاتصال...")
                with socket.create_connection(("127.0.0.1", HID_PORT), timeout=4) as sock:
                    sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                    sock.settimeout(None)
                    with self._sock_lock:
                        self._active_hid_sock = sock
                    self.on_status("HID", "متصل عبر USB ✓")
                    self.log("[HID] متصل بالهاتف — التحكم الحقيقي والاهتزاز الراجع مفعّلان!")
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
                            self.stream_cfg.width = max(480, min(2560, w))
                            self.stream_cfg.height = max(360, min(1440, h))
                            self.stream_cfg.fps = max(10, min(60, fps))
                            self.stream_cfg.quality = max(30, min(95, q))
                            self.log(f"[DISPLAY] تحديث إعدادات البث من الهاتف: {w}x{h} @ {fps}fps Q={q}")
            except Exception as exc:
                self.on_status("HID", "غير متصل")
                with self._sock_lock:
                    self._active_hid_sock = None
                if self.running_hid:
                    self.log(f"[HID] انتظار إعادة الاتصال... ({exc})")
                    time.sleep(2.0)

    def set_monitor_index(self, idx: int):
        self.stream_cfg.monitor_index = idx
        self.injector._detect_monitor(idx)

    def start_display_stream(self):
        if not HAS_SCREEN:
            self.log("[DISPLAY] يجب تثبيت mss و Pillow: pip install mss pillow")
            return
        if self.running_display:
            return
        self.running_display = True
        threading.Thread(target=self._display_loop, daemon=True).start()

    def stop_display_stream(self):
        self.running_display = False
        self.on_status("DISPLAY", "متوقف")

    def _display_loop(self):
        with mss.mss() as sct:
            while self.running_display:
                try:
                    self.on_status("DISPLAY", "بانتظار الهاتف...")
                    with socket.create_connection(("127.0.0.1", DISPLAY_PORT), timeout=4) as sock:
                        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                        self.on_status("DISPLAY", "يبث الشاشة ✓")
                        self.log(f"[DISPLAY] بدأ بث الشاشة رقم {self.stream_cfg.monitor_index}")
                        while self.running_display:
                            t0 = time.perf_counter()
                            mon_idx = self.stream_cfg.monitor_index
                            if mon_idx >= len(sct.monitors):
                                mon_idx = 1 if len(sct.monitors) > 1 else 0
                            mon = sct.monitors[mon_idx]
                            raw = sct.grab(mon)
                            img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")
                            img.thumbnail((self.stream_cfg.width, self.stream_cfg.height), Image.BILINEAR)
                            buf = io.BytesIO()
                            img.save(buf, format="JPEG", quality=self.stream_cfg.quality, optimize=False)
                            jpg = buf.getvalue()
                            sock.sendall(struct.pack(">I", len(jpg)) + jpg)
                            elapsed = time.perf_counter() - t0
                            target = 1.0 / max(1, self.stream_cfg.fps)
                            if elapsed < target:
                                time.sleep(target - elapsed)
                except Exception as exc:
                    self.on_status("DISPLAY", "إعادة الاتصال...")
                    if self.running_display:
                        self.log(f"[DISPLAY] {exc}")
                        time.sleep(2.0)

    def start_virtual_webcam(self):
        if not HAS_VCAM:
            self.log("[VCAM] ثبّت: pip install opencv-python numpy pyvirtualcam")
            return
        if self.running_vcam:
            return
        self.running_vcam = True
        threading.Thread(target=self._vcam_loop, daemon=True).start()

    def stop_virtual_webcam(self):
        self.running_vcam = False
        self.on_status("VCAM", "متوقف")

    def _vcam_loop(self):
        cap = cv2.VideoCapture(f"http://127.0.0.1:{WEBCAM_PORT}/")
        if not cap.isOpened():
            self.log("[VCAM] تأكد من تشغيل «بدء بث USB» داخل شاشة كاميرا الويب في الهاتف.")
            self.running_vcam = False
            self.on_status("VCAM", "فشل الفتح")
            return
        w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)) or 1280
        h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT)) or 720
        try:
            with pyvirtualcam.Camera(width=w, height=h, fps=30) as cam:
                self.on_status("VCAM", f"يبث ({w}x{h}) ✓")
                self.log(f"[VCAM] كاميرا ويب افتراضية جاهزة: {cam.device}")
                while self.running_vcam:
                    ret, frame = cap.read()
                    if not ret:
                        time.sleep(0.05)
                        continue
                    cam.send(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))
                    cam.sleep_until_next_frame()
        except Exception as exc:
            self.log(f"[VCAM] خطأ: {exc}")
        finally:
            cap.release()
            self.running_vcam = False
            self.on_status("VCAM", "متوقف")


def launch_gui():
    root = tk.Tk()
    root.title("محول USB — برنامج الكمبيوتر الحقيقي")
    root.geometry("800x600")
    root.configure(bg="#0B0E14")

    log_q: queue.Queue[str] = queue.Queue()
    status_vars = {
        "HID": tk.StringVar(value="غير متصل"),
        "DISPLAY": tk.StringVar(value="متوقف"),
        "VCAM": tk.StringVar(value="متوقف"),
    }

    def enqueue_log(msg: str):
        log_q.put(f"[{time.strftime('%H:%M:%S')}] {msg}\n")

    def set_status(key: str, val: str):
        root.after(0, lambda: status_vars[key].set(val))

    engine = UsbHubPcEngine(enqueue_log, set_status)

    header = tk.Frame(root, bg="#131822", padx=16, pady=12)
    header.pack(fill="x")
    tk.Label(header, text="محول USB — تحكم فعلي + اهتزاز راجع + بث شاشة", bg="#131822", fg="#00D4FF", font=("Segoe UI", 14, "bold")).pack(anchor="e")
    deps = (
        f"Mouse/KB (pynput): {'✓' if HAS_PYNPUT else '✗'}  |  "
        f"Xbox/PS4 (vgamepad): {'✓' if HAS_VGAMEPAD else '✗'}  |  "
        f"Display (mss): {'✓' if HAS_SCREEN else '✗'}  |  "
        f"Webcam (pyvirtualcam): {'✓' if HAS_VCAM else '✗'}"
    )
    tk.Label(header, text=deps, bg="#131822", fg="#9AA8BF", font=("Consolas", 9)).pack(anchor="e", pady=(4, 0))

    controls = tk.Frame(root, bg="#0B0E14", padx=16, pady=10)
    controls.pack(fill="x")

    def btn(parent, text, bg, fg, cmd):
        return tk.Button(parent, text=text, bg=bg, fg=fg, relief="flat", padx=12, pady=8, font=("Segoe UI", 10, "bold"), command=cmd)

    r1 = tk.Frame(controls, bg="#0B0E14")
    r1.pack(fill="x", pady=4)
    btn(r1, "1) فتح أنفاق ADB USB", "#00D4FF", "#001F29", lambda: threading.Thread(target=run_adb_forwards, args=(enqueue_log,), daemon=True).start()).pack(side="right", padx=4)
    btn(r1, "تشغيل التحكم الفعلي (ماوس/كيبورد/أذرع)", "#10E88A", "#002112", engine.start_hid).pack(side="right", padx=4)
    btn(r1, "إيقاف التحكم", "#222C3E", "#F0F4FA", engine.stop_hid).pack(side="right", padx=4)

    r2 = tk.Frame(controls, bg="#0B0E14")
    r2.pack(fill="x", pady=4)
    btn(r2, "تشغيل بث الشاشة للهاتف", "#F59E0B", "#071019", engine.start_display_stream).pack(side="right", padx=4)
    btn(r2, "إيقاف البث", "#222C3E", "#F0F4FA", engine.stop_display_stream).pack(side="right", padx=4)
    btn(r2, "كاميرا افتراضية (VCAM)", "#F43F5E", "#FFFFFF", engine.start_virtual_webcam).pack(side="right", padx=4)
    btn(r2, "فتح الكاميرا", "#1A2230", "#F0F4FA", lambda: webbrowser.open(f"http://127.0.0.1:{WEBCAM_PORT}/")).pack(side="right", padx=4)

    cfg = tk.Frame(root, bg="#131822", padx=16, pady=8)
    cfg.pack(fill="x", padx=16)

    res_var = tk.StringVar(value="1280x720")
    fps_var = tk.IntVar(value=30)
    qual_var = tk.IntVar(value=65)
    mon_var = tk.IntVar(value=1)

    def apply_cfg(*_):
        try:
            w, h = map(int, res_var.get().split("x"))
            engine.stream_cfg.width = w
            engine.stream_cfg.height = h
            engine.stream_cfg.fps = fps_var.get()
            engine.stream_cfg.quality = qual_var.get()
            engine.set_monitor_index(mon_var.get())
        except Exception:
            pass

    tk.Label(cfg, text="الشاشة:", bg="#131822", fg="#F0F4FA").pack(side="right", padx=(8, 2))
    tk.Spinbox(cfg, from_=1, to=4, textvariable=mon_var, width=3, command=apply_cfg).pack(side="right", padx=4)
    tk.Label(cfg, text="الدقة:", bg="#131822", fg="#F0F4FA").pack(side="right", padx=(10, 2))
    ttk.Combobox(cfg, textvariable=res_var, values=["854x480", "1280x720", "1600x900", "1920x1080"], width=10, state="readonly").pack(side="right", padx=4)
    res_var.trace_add("write", apply_cfg)
    tk.Label(cfg, text="FPS:", bg="#131822", fg="#F0F4FA").pack(side="right", padx=(10, 2))
    tk.Spinbox(cfg, from_=10, to=60, textvariable=fps_var, width=4, command=apply_cfg).pack(side="right", padx=4)
    tk.Label(cfg, text="الجودة:", bg="#131822", fg="#F0F4FA").pack(side="right", padx=(10, 2))
    tk.Spinbox(cfg, from_=30, to=95, textvariable=qual_var, width=4, command=apply_cfg).pack(side="right", padx=4)

    stat_frame = tk.Frame(root, bg="#0B0E14", padx=16, pady=6)
    stat_frame.pack(fill="x")
    for label, key, color in [("التحكم HID", "HID", "#00D4FF"), ("بث الشاشة", "DISPLAY", "#F59E0B"), ("الكاميرا VCAM", "VCAM", "#F43F5E")]:
        box = tk.Frame(stat_frame, bg="#1A2230", padx=10, pady=6)
        box.pack(side="right", expand=True, fill="x", padx=4)
        tk.Label(box, text=label, bg="#1A2230", fg="#9AA8BF", font=("Segoe UI", 9)).pack()
        tk.Label(box, textvariable=status_vars[key], bg="#1A2230", fg=color, font=("Segoe UI", 10, "bold")).pack()

    log_box = scrolledtext.ScrolledText(root, bg="#07090E", fg="#D6E2F0", font=("Consolas", 9), relief="flat", padx=10, pady=10)
    log_box.pack(fill="both", expand=True, padx=16, pady=(4, 14))

    def pump():
        while not log_q.empty():
            log_box.insert("end", log_q.get_nowait())
            log_box.see("end")
        root.after(150, pump)

    enqueue_log("جاهز! يدعم الماوس (5 أزرار + سحب + تمرير)، الكيبورد (عربي/إنجليزي)، Xbox وPS4 (مع L3/R3 واهتزاز راجع للهاتف)، وبث الشاشة والكاميرا الافتراضية.")
    pump()
    root.mainloop()


if __name__ == "__main__":
    if HAS_TK and "--cli" not in sys.argv:
        launch_gui()
    else:
        def cli_log(m): print(m, flush=True)
        run_adb_forwards(cli_log)
        eng = UsbHubPcEngine(cli_log, lambda k, v: cli_log(f"[{k}] {v}"))
        eng.start_hid()
        if "--display" in sys.argv:
            eng.start_display_stream()
        if "--vcam" in sys.argv:
            eng.start_virtual_webcam()
        try:
            while True:
                time.sleep(1)
        except KeyboardInterrupt:
            eng.stop_hid()
            eng.stop_display_stream()
            eng.stop_virtual_webcam()
