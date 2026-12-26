"""
نظام إنقاذ مؤشر الماوس عبر جميع الأنظمة (Windows / Linux / macOS) بدون تعريفات نواة خطرة:
1. مراقبة تلقائية لوجود ماوس فعلي متصل بالكمبيوتر (تُحدّث الحالة فقط عند التغير).
2. إبقاء مؤشر النظام ظاهراً عبر تفعيل Mouse Keys مؤقتاً مع استعادة الإعداد الأصلي عند الإغلاق.
3. مؤشر سهم عائم شفاف فوق كل النوافذ ولا يعترض النقرات أو التركيز (Click-Through + No-Activate).
4. مسار إدخال حركة نسبية عالي الدقة للألعاب على Windows عبر Win32 SendInput مع تراجع آمن إلى pynput.
5. اختصار سريع لإظهار/إخفاء المؤشر العائم لحظياً: Ctrl + Alt + M.
"""

from __future__ import annotations

import atexit
import ctypes
import glob
import os
import shutil
import subprocess
import sys
import threading
import time
from typing import Callable, Optional, Tuple

try:
    import tkinter as tk
    HAS_TK = True
except Exception:
    HAS_TK = False
    tk = None

try:
    from pynput import keyboard as pynput_kb
    HAS_PYNPUT_KB = True
except Exception:
    HAS_PYNPUT_KB = False
    pynput_kb = None


# -------------------- Win32 Constants & Structs --------------------
IS_WINDOWS = sys.platform == "win32"
IS_MACOS = sys.platform == "darwin"
IS_LINUX = sys.platform.startswith("linux")

if IS_WINDOWS:
    from ctypes import wintypes

    SM_MOUSEPRESENT = 19
    SPI_GETMOUSEKEYS = 0x0036
    SPI_SETMOUSEKEYS = 0x0037
    MKF_MOUSEKEYSON = 0x00000001
    MKF_AVAILABLE = 0x00000002

    RIM_TYPEMOUSE = 0
    GWL_EXSTYLE = -20
    WS_EX_TRANSPARENT = 0x00000020
    WS_EX_LAYERED = 0x00080000
    WS_EX_TOPMOST = 0x00000008
    WS_EX_TOOLWINDOW = 0x00000080
    WS_EX_NOACTIVATE = 0x08000000

    INPUT_MOUSE = 0
    MOUSEEVENTF_MOVE = 0x0001
    MOUSEEVENTF_LEFTDOWN = 0x0002
    MOUSEEVENTF_LEFTUP = 0x0004
    MOUSEEVENTF_RIGHTDOWN = 0x0008
    MOUSEEVENTF_RIGHTUP = 0x0010
    MOUSEEVENTF_MIDDLEDOWN = 0x0020
    MOUSEEVENTF_MIDDLEUP = 0x0040
    MOUSEEVENTF_XDOWN = 0x0080
    MOUSEEVENTF_XUP = 0x0100
    MOUSEEVENTF_WHEEL = 0x0800
    MOUSEEVENTF_HWHEEL = 0x1000
    MOUSEEVENTF_VIRTUALDESK = 0x4000
    MOUSEEVENTF_ABSOLUTE = 0x8000
    SM_XVIRTUALSCREEN = 76
    SM_YVIRTUALSCREEN = 77
    SM_CXVIRTUALSCREEN = 78
    SM_CYVIRTUALSCREEN = 79
    CURSOR_SHOWING = 0x00000001
    XBUTTON1 = 0x0001
    XBUTTON2 = 0x0002
    WHEEL_DELTA = 120

    class MOUSEKEYS(ctypes.Structure):
        _fields_ = [
            ("cbSize", wintypes.UINT),
            ("dwFlags", wintypes.DWORD),
            ("iMaxSpeed", wintypes.DWORD),
            ("iTimeToMaxSpeed", wintypes.DWORD),
            ("iCtrlSpeed", wintypes.DWORD),
            ("dwReserved1", wintypes.DWORD),
            ("dwReserved2", wintypes.DWORD),
        ]

    class RAWINPUTDEVICELIST(ctypes.Structure):
        _fields_ = [
            ("hDevice", wintypes.HANDLE),
            ("dwType", wintypes.DWORD),
        ]

    class POINT(ctypes.Structure):
        _fields_ = [("x", wintypes.LONG), ("y", wintypes.LONG)]

    class CURSORINFO(ctypes.Structure):
        _fields_ = [
            ("cbSize", wintypes.DWORD),
            ("flags", wintypes.DWORD),
            ("hCursor", wintypes.HANDLE),
            ("ptScreenPos", POINT),
        ]

    class MOUSEINPUT(ctypes.Structure):
        _fields_ = [
            ("dx", wintypes.LONG),
            ("dy", wintypes.LONG),
            ("mouseData", wintypes.DWORD),
            ("dwFlags", wintypes.DWORD),
            ("time", wintypes.DWORD),
            ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong)),
        ]

    class KEYBDINPUT(ctypes.Structure):
        _fields_ = [
            ("wVk", wintypes.WORD),
            ("wScan", wintypes.WORD),
            ("dwFlags", wintypes.DWORD),
            ("time", wintypes.DWORD),
            ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong)),
        ]

    class HARDWAREINPUT(ctypes.Structure):
        _fields_ = [
            ("uMsg", wintypes.DWORD),
            ("wParamL", wintypes.WORD),
            ("wParamH", wintypes.WORD),
        ]

    class _INPUT_UNION(ctypes.Union):
        _fields_ = [
            ("mi", MOUSEINPUT),
            ("ki", KEYBDINPUT),
            ("hi", HARDWAREINPUT),
        ]

    class INPUT(ctypes.Structure):
        _fields_ = [("type", wintypes.DWORD), ("union", _INPUT_UNION)]


# -------------------- High-Precision Windows SendInput --------------------
class WindowsRawMouseInjector:
    """Direct Win32 SendInput relative mouse path for smoother desktop and full-screen gaming."""

    def __init__(self) -> None:
        self.available = False
        self._user32 = None
        if IS_WINDOWS:
            try:
                self._user32 = ctypes.windll.user32
                self.available = True
            except Exception:
                self.available = False

    def _send(self, dx: int = 0, dy: int = 0, mouse_data: int = 0, flags: int = 0) -> bool:
        if not self.available or self._user32 is None:
            return False
        try:
            extra = ctypes.c_ulong(0)
            mi = MOUSEINPUT(
                dx=int(dx),
                dy=int(dy),
                mouseData=int(mouse_data) & 0xFFFFFFFF,
                dwFlags=int(flags),
                time=0,
                dwExtraInfo=ctypes.pointer(extra),
            )
            inp = INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=mi))
            sent = self._user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))
            return sent == 1
        except Exception:
            return False

    def move_relative(self, dx: int, dy: int) -> bool:
        if dx == 0 and dy == 0:
            return True
        return self._send(dx=dx, dy=dy, flags=MOUSEEVENTF_MOVE)

    def move_absolute(self, x: int, y: int) -> bool:
        if not self.available or self._user32 is None:
            return False
        try:
            vx = self._user32.GetSystemMetrics(SM_XVIRTUALSCREEN)
            vy = self._user32.GetSystemMetrics(SM_YVIRTUALSCREEN)
            vw = max(1, self._user32.GetSystemMetrics(SM_CXVIRTUALSCREEN) - 1)
            vh = max(1, self._user32.GetSystemMetrics(SM_CYVIRTUALSCREEN) - 1)
            ax = int(max(0, min(65535, round(((x - vx) * 65535.0) / vw))))
            ay = int(max(0, min(65535, round(((y - vy) * 65535.0) / vh))))
            return self._send(
                dx=ax,
                dy=ay,
                flags=MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK,
            )
        except Exception:
            return False

    def is_real_cursor_visible(self) -> Optional[bool]:
        if not self.available or self._user32 is None:
            return None
        try:
            ci = CURSORINFO()
            ci.cbSize = ctypes.sizeof(CURSORINFO)
            if self._user32.GetCursorInfo(ctypes.byref(ci)):
                return bool(ci.flags & CURSOR_SHOWING)
        except Exception:
            pass
        return None

    def scroll(self, horizontal: int, vertical: int) -> bool:
        ok = True
        if vertical != 0:
            ok = self._send(mouse_data=int(vertical * WHEEL_DELTA), flags=MOUSEEVENTF_WHEEL) and ok
        if horizontal != 0:
            ok = self._send(mouse_data=int(horizontal * WHEEL_DELTA), flags=MOUSEEVENTF_HWHEEL) and ok
        return ok

    def press_button(self, button_name: str, down: bool) -> bool:
        flags_map = {
            "left": (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP, 0),
            "right": (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP, 0),
            "middle": (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP, 0),
            "x1": (MOUSEEVENTF_XDOWN, MOUSEEVENTF_XUP, XBUTTON1),
            "x2": (MOUSEEVENTF_XDOWN, MOUSEEVENTF_XUP, XBUTTON2),
        }
        entry = flags_map.get(button_name)
        if not entry:
            return False
        down_flag, up_flag, data = entry
        return self._send(mouse_data=data, flags=down_flag if down else up_flag)

    def get_cursor_pos(self) -> Optional[Tuple[int, int]]:
        if not self.available or self._user32 is None:
            return None
        try:
            pt = POINT()
            if self._user32.GetCursorPos(ctypes.byref(pt)):
                return int(pt.x), int(pt.y)
        except Exception:
            pass
        return None


# -------------------- Cross-Platform Physical Mouse Detection --------------------
def detect_physical_mouse() -> Tuple[Optional[bool], str]:
    """
    Returns (is_connected, human_readable_ar).
    is_connected=None means detection isn't available in the current environment.
    """
    if IS_WINDOWS:
        try:
            user32 = ctypes.windll.user32
            count = wintypes.UINT(0)
            size = ctypes.sizeof(RAWINPUTDEVICELIST)
            res = user32.GetRawInputDeviceList(None, ctypes.byref(count), size)
            if res != 0xFFFFFFFF and count.value > 0:
                arr = (RAWINPUTDEVICELIST * count.value)()
                fetched = user32.GetRawInputDeviceList(arr, ctypes.byref(count), size)
                if fetched != 0xFFFFFFFF:
                    mouse_count = sum(1 for i in range(fetched) if arr[i].dwType == RIM_TYPEMOUSE)
                    if mouse_count > 0:
                        return True, "ماوس فعلي: متصل"
                    return False, "ماوس فعلي: غير متصل"
            present = bool(user32.GetSystemMetrics(SM_MOUSEPRESENT))
            return present, "ماوس فعلي: متصل" if present else "ماوس فعلي: غير متصل"
        except Exception:
            return None, "ماوس فعلي: تعذر الفحص"

    if IS_LINUX:
        try:
            by_id = glob.glob("/dev/input/by-id/*-event-mouse") + glob.glob("/dev/input/by-id/*-mouse")
            if by_id:
                return True, "ماوس فعلي: متصل"
            proc_path = "/proc/bus/input/devices"
            if os.path.isfile(proc_path):
                with open(proc_path, "r", encoding="utf-8", errors="ignore") as f:
                    content = f.read().lower()
                for block in content.split("\n\n"):
                    if "mouse" in block and "usb-hub" not in block and "virtual" not in block and "pynput" not in block:
                        return True, "ماوس فعلي: متصل"
                return False, "ماوس فعلي: غير متصل"
            if shutil.which("xinput"):
                out = subprocess.run(["xinput", "list", "--short"], capture_output=True, text=True, timeout=3).stdout.lower()
                has_ptr = any("pointer" in line and "virtual core" not in line and "xtest" not in line for line in out.splitlines())
                return has_ptr, "ماوس فعلي: متصل" if has_ptr else "ماوس فعلي: غير متصل"
        except Exception:
            return None, "ماوس فعلي: تعذر الفحص"
        return None, "ماوس فعلي: تعذر الفحص"

    if IS_MACOS:
        try:
            if shutil.which("ioreg"):
                out = subprocess.run(
                    ["ioreg", "-r", "-c", "IOHIDPointing", "-d", "1"],
                    capture_output=True,
                    text=True,
                    timeout=3,
                ).stdout
                has_ptr = "IOHIDPointing" in out
                return has_ptr, "ماوس فعلي: متصل" if has_ptr else "ماوس فعلي: غير متصل"
        except Exception:
            return None, "ماوس فعلي: تعذر الفحص"
        return None, "ماوس فعلي: تعذر الفحص"

    return None, "ماوس فعلي: غير مدعوم"


def is_wayland_session() -> bool:
    if not IS_LINUX:
        return False
    stype = os.environ.get("XDG_SESSION_TYPE", "").lower()
    return stype == "wayland" or bool(os.environ.get("WAYLAND_DISPLAY"))


# -------------------- OS Cursor Keep-Alive (Mouse Keys) --------------------
class OsCursorKeepAlive:
    """Safely keeps the native OS pointer visible without kernel drivers, restoring original state on exit."""

    def __init__(self, log_fn: Callable[[str], None]) -> None:
        self.log = log_fn
        self.active = False
        self._win_orig_mk = None
        self._gnome_orig_mk: Optional[str] = None
        self._warned_platform = False
        atexit.register(self.restore)

    def enable(self) -> bool:
        if self.active:
            if IS_WINDOWS:
                try:
                    user32 = ctypes.windll.user32
                    mk = MOUSEKEYS()
                    mk.cbSize = ctypes.sizeof(MOUSEKEYS)
                    if user32.SystemParametersInfoW(SPI_GETMOUSEKEYS, mk.cbSize, ctypes.byref(mk), 0):
                        if (mk.dwFlags & MKF_MOUSEKEYSON) == 0:
                            mk.dwFlags |= (MKF_MOUSEKEYSON | MKF_AVAILABLE)
                            user32.SystemParametersInfoW(SPI_SETMOUSEKEYS, mk.cbSize, ctypes.byref(mk), 0)
                except Exception:
                    pass
            return True

        if IS_WINDOWS:
            try:
                user32 = ctypes.windll.user32
                mk = MOUSEKEYS()
                mk.cbSize = ctypes.sizeof(MOUSEKEYS)
                if not user32.SystemParametersInfoW(SPI_GETMOUSEKEYS, mk.cbSize, ctypes.byref(mk), 0):
                    self.log("[CURSOR] تعذر قراءة إعداد Mouse Keys في Windows.")
                    return False
                self._win_orig_mk = MOUSEKEYS()
                ctypes.memmove(ctypes.byref(self._win_orig_mk), ctypes.byref(mk), ctypes.sizeof(MOUSEKEYS))
                mk.dwFlags |= (MKF_MOUSEKEYSON | MKF_AVAILABLE)
                # Intentionally omit SPIF_UPDATEINIFILE so changes stay temporary & never corrupt user settings.
                if user32.SystemParametersInfoW(SPI_SETMOUSEKEYS, mk.cbSize, ctypes.byref(mk), 0):
                    self.active = True
                    self.log("[CURSOR] تم تفعيل Mouse Keys مؤقتاً لإبقاء سهم Windows الأصلي ظاهراً ✓")
                    return True
                self.log("[CURSOR] لم يقبل النظام تفعيل Mouse Keys — سيتم الاعتماد على المؤشر العائم.")
                return False
            except Exception as exc:
                self.log(f"[CURSOR] تعذر تفعيل Mouse Keys على Windows: {exc}")
                return False

        if IS_LINUX:
            ok = False
            try:
                if shutil.which("gsettings"):
                    res = subprocess.run(
                        ["gsettings", "get", "org.gnome.desktop.a11y.keyboard", "mousekeys-enable"],
                        capture_output=True,
                        text=True,
                        timeout=3,
                    )
                    if res.returncode == 0:
                        self._gnome_orig_mk = res.stdout.strip()
                        if self._gnome_orig_mk != "true":
                            subprocess.run(
                                ["gsettings", "set", "org.gnome.desktop.a11y.keyboard", "mousekeys-enable", "true"],
                                capture_output=True,
                                timeout=3,
                            )
                        ok = True
                        self.log("[CURSOR] تم تفعيل Mouse Keys مؤقتاً في بيئة GNOME ✓")
                if not is_wayland_session() and shutil.which("xdotool"):
                    subprocess.run(["xdotool", "mousemove_relative", "--", "0", "0"], capture_output=True, timeout=2)
                    ok = True
                if is_wayland_session() and not self._warned_platform:
                    self._warned_platform = True
                    self.log("[CURSOR] ملاحظة Linux (Wayland): بعض قيود Wayland قد تخفي النوافذ العائمة المطلقة — يُنصح بتفعيل Mouse Keys في إعدادات سهولة الوصول أو استخدام جلسة X11.")
            except Exception as exc:
                self.log(f"[CURSOR] تنبيه في وضع Mouse Keys على Linux: {exc}")
            self.active = ok
            return ok

        if IS_MACOS:
            try:
                cg_path = "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics"
                if os.path.exists(cg_path):
                    cg = ctypes.CDLL(cg_path)
                    if hasattr(cg, "CGDisplayShowCursor"):
                        cg.CGDisplayShowCursor(0)
                if not self._warned_platform:
                    self._warned_platform = True
                    self.log("[CURSOR] تم تنشيط إظهار المؤشر على macOS (تأكد من منح صلاحية Accessibility للتطبيق في الإعدادات).")
                self.active = True
                return True
            except Exception as exc:
                self.log(f"[CURSOR] تعذر تنشيط مؤشر macOS: {exc}")
                return False

        return False

    def restore(self) -> None:
        if not self.active and self._win_orig_mk is None and self._gnome_orig_mk is None:
            return
        if IS_WINDOWS and self._win_orig_mk is not None:
            try:
                ctypes.windll.user32.SystemParametersInfoW(
                    SPI_SETMOUSEKEYS,
                    self._win_orig_mk.cbSize,
                    ctypes.byref(self._win_orig_mk),
                    0,
                )
            except Exception:
                pass
            self._win_orig_mk = None
        if IS_LINUX and self._gnome_orig_mk is not None:
            try:
                subprocess.run(
                    ["gsettings", "set", "org.gnome.desktop.a11y.keyboard", "mousekeys-enable", self._gnome_orig_mk],
                    capture_output=True,
                    timeout=3,
                )
            except Exception:
                pass
            self._gnome_orig_mk = None
        self.active = False


# -------------------- Click-Through Floating Cursor Overlay --------------------
_CHROMA_BG = "#010203"


class FloatingCursorOverlay:
    """
    Transparent, always-on-top, non-activating, click-through arrow cursor overlay managed on the Tk main thread.
    Shows crisp high-contrast white arrow with dark outline + subtle ring glow on active mouse clicks.
    """

    def __init__(
        self,
        root: "tk.Tk",
        get_pos_fn: Callable[[], Tuple[int, int]],
        get_style_fn: Callable[[], Tuple[float, str, bool]],
        log_fn: Callable[[str], None],
    ) -> None:
        self.root = root
        self.get_pos = get_pos_fn
        self.get_style = get_style_fn
        self.log = log_fn
        self.win: Optional["tk.Toplevel"] = None
        self.canvas: Optional["tk.Canvas"] = None
        self.visible = False
        self._after_id: Optional[str] = None
        self._active_btns = 0
        self._last_pos = (-9999, -9999)
        self._last_style: Optional[Tuple[float, str, bool, int]] = None
        self._tick_counter = 0

    def _apply_click_through(self, win: "tk.Toplevel") -> None:
        if IS_WINDOWS:
            try:
                win.update_idletasks()
                hwnd = ctypes.windll.user32.GetParent(win.winfo_id()) or win.winfo_id()
                user32 = ctypes.windll.user32
                get_long = getattr(user32, "GetWindowLongPtrW", user32.GetWindowLongW)
                set_long = getattr(user32, "SetWindowLongPtrW", user32.SetWindowLongW)
                style = get_long(hwnd, GWL_EXSTYLE)
                new_style = style | WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE
                set_long(hwnd, GWL_EXSTYLE, new_style)
            except Exception as exc:
                self.log(f"[CURSOR] تعذر تفعيل تمرير النقرات على Windows: {exc}")
        elif IS_MACOS:
            try:
                win.wm_attributes("-transparent", True)
                win.configure(bg="systemTransparent")
            except Exception:
                pass

    def _ensure_window(self) -> bool:
        if not HAS_TK or self.root is None:
            return False
        if self.win is not None and self.win.winfo_exists():
            return True
        try:
            win = tk.Toplevel(self.root)
            win.overrideredirect(True)
            win.attributes("-topmost", True)
            bg = _CHROMA_BG
            if IS_WINDOWS:
                win.configure(bg=bg)
                win.wm_attributes("-transparentcolor", bg)
            elif IS_MACOS:
                bg = "systemTransparent"
                try:
                    win.wm_attributes("-transparent", True)
                    win.configure(bg=bg)
                except Exception:
                    win.configure(bg=_CHROMA_BG)
                    bg = _CHROMA_BG
            else:
                win.configure(bg=bg)
                try:
                    win.wm_attributes("-alpha", 0.92)
                except Exception:
                    pass
                try:
                    win.wm_attributes("-type", "dock")
                except Exception:
                    pass

            canvas = tk.Canvas(win, bg=bg, highlightthickness=0, bd=0, width=72, height=72)
            canvas.pack()
            self.win = win
            self.canvas = canvas
            self._apply_click_through(win)
            self._redraw_arrow()
            return True
        except Exception as exc:
            self.log(f"[CURSOR] تعذر إنشاء نافذة المؤشر العائم: {exc}")
            return False

    def _redraw_arrow(self) -> None:
        if not self.canvas or not self.win:
            return
        scale, color, ring_enabled = self.get_style()
        scale = max(0.7, min(2.0, float(scale)))
        key = (round(scale, 2), color, ring_enabled, self._active_btns)
        if key == self._last_style:
            return
        self._last_style = key

        pad = int(14 * scale)
        size = int(62 * scale)
        self.canvas.configure(width=size, height=size)
        self.canvas.delete("all")

        # Click ring centered around the arrow tip (hotspot at pad, pad)
        if ring_enabled and self._active_btns != 0:
            ring_color = color
            if self._active_btns & 0x02:
                ring_color = "#F59E0B"
            elif self._active_btns & 0x04:
                ring_color = "#10E88A"
            r = int(10 * scale)
            self.canvas.create_oval(
                pad - r, pad - r, pad + r, pad + r,
                outline=ring_color,
                width=max(2, int(2.6 * scale)),
            )

        # Crisp high-contrast pointer arrow polygon anchored at (pad, pad)
        pts_norm = [
            (0.0, 0.0),
            (0.0, 26.0),
            (6.8, 20.5),
            (11.6, 30.0),
            (15.6, 28.0),
            (10.8, 18.6),
            (19.0, 18.0),
        ]
        pts = []
        for px, py in pts_norm:
            pts.append(pad + px * scale)
            pts.append(pad + py * scale)

        # Dark outer outline + bright white body for visibility on both dark and light screens
        self.canvas.create_polygon(
            pts,
            fill="#FFFFFF",
            outline="#0B0E14",
            width=max(2, int(2.2 * scale)),
            joinstyle="round",
        )
        # Subtle colored tip dot when idle for quick visual tracking
        dot_r = max(1.5, 2.0 * scale)
        self.canvas.create_oval(
            pad - dot_r, pad - dot_r, pad + dot_r, pad + dot_r,
            fill=color,
            outline="#0B0E14",
            width=1,
        )

    def set_button_state(self, btn_mask: int) -> None:
        if self._active_btns == btn_mask:
            return
        self._active_btns = btn_mask
        if self.visible:
            try:
                self.root.after(0, self._redraw_arrow)
            except Exception:
                pass

    def show(self) -> None:
        if self.visible:
            return
        if not self._ensure_window():
            return
        self.visible = True
        self._last_style = None
        self._last_pos = (-9999, -9999)
        if self.win is not None:
            try:
                self.win.deiconify()
                self.win.lift()
                self.win.attributes("-topmost", True)
            except Exception:
                pass
        self._redraw_arrow()
        self._schedule_tick()

    def hide(self) -> None:
        self.visible = False
        if self._after_id is not None:
            try:
                self.root.after_cancel(self._after_id)
            except Exception:
                pass
            self._after_id = None
        if self.win is not None and self.win.winfo_exists():
            try:
                self.win.withdraw()
            except Exception:
                pass

    def refresh_style(self) -> None:
        self._last_style = None
        if self.visible:
            self._redraw_arrow()

    def _schedule_tick(self) -> None:
        if not self.visible or not self.win:
            return
        try:
            scale, _, _ = self.get_style()
            pad = int(14 * max(0.7, min(2.0, float(scale))))
            x, y = self.get_pos()
            if (x, y) != self._last_pos:
                self._last_pos = (x, y)
                self.win.geometry(f"+{int(x - pad)}+{int(y - pad)}")
            self._tick_counter += 1
            if self._tick_counter % 120 == 0:
                self.win.attributes("-topmost", True)
                self.win.lift()
        except Exception:
            pass
        try:
            self._after_id = self.root.after(16, self._schedule_tick)
        except Exception:
            self._after_id = None

    def destroy(self) -> None:
        self.hide()
        if self.win is not None:
            try:
                self.win.destroy()
            except Exception:
                pass
            self.win = None
            self.canvas = None


# -------------------- Unified Cursor Rescue Coordinator --------------------
class CursorRescueCoordinator:
    """Monitors physical mouse presence, manages OS Mouse Keys keep-alive, floating overlay, and Ctrl+Alt+M hotkey."""

    def __init__(
        self,
        get_mouse_cfg: Callable[[], object],
        get_pos_fn: Callable[[], Tuple[int, int]],
        log_fn: Callable[[str], None],
        on_status_changed: Callable[[str, str], None],
        root: Optional["tk.Tk"] = None,
    ) -> None:
        self.get_mouse_cfg = get_mouse_cfg
        self.get_pos = get_pos_fn
        self.log = log_fn
        self.on_status_changed = on_status_changed
        self.root = root

        self.keep_alive = OsCursorKeepAlive(log_fn)
        self.overlay: Optional[FloatingCursorOverlay] = (
            FloatingCursorOverlay(root, get_pos_fn, self._style_tuple, log_fn)
            if (root is not None and HAS_TK)
            else None
        )

        self._stop_evt = threading.Event()
        self._thread: Optional[threading.Thread] = None
        self._hotkey_listener = None
        self._manual_hidden = False
        self._manual_force_show = False
        self._physical_mouse_present: Optional[bool] = None
        self._last_status_pair: Tuple[str, str] = ("", "")

    def _style_tuple(self) -> Tuple[float, str, bool]:
        mcfg = self.get_mouse_cfg()
        return (
            float(getattr(mcfg, "overlay_size", 1.0)),
            str(getattr(mcfg, "overlay_color", "#00D4FF")),
            bool(getattr(mcfg, "overlay_click_ring", True)),
        )

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return
        self._stop_evt.clear()
        self._thread = threading.Thread(target=self._monitor_loop, daemon=True)
        self._thread.start()
        self._start_hotkey()

    def _start_hotkey(self) -> None:
        if not HAS_PYNPUT_KB or self._hotkey_listener is not None:
            return
        try:
            self._hotkey_listener = pynput_kb.GlobalHotKeys({
                "<ctrl>+<alt>+m": self.toggle_overlay_now,
            })
            self._hotkey_listener.daemon = True
            self._hotkey_listener.start()
        except Exception as exc:
            self._hotkey_listener = None
            self.log(f"[CURSOR] اختصار Ctrl+Alt+M غير متاح في هذه الجلسة: {exc}")

    def _monitor_loop(self) -> None:
        while not self._stop_evt.is_set():
            present, label = detect_physical_mouse()
            self._physical_mouse_present = present
            self.evaluate_state(physical_label=label)
            self._stop_evt.wait(2.5)

    def _should_show_overlay(self) -> bool:
        mcfg = self.get_mouse_cfg()
        if not bool(getattr(mcfg, "enabled", True)):
            return False
        mode = str(getattr(mcfg, "cursor_mode", "native_only"))
        if self._manual_force_show:
            return True
        if self._manual_hidden:
            return False
        if mode == "native_only" or mode == "off":
            return False
        if mode == "always":
            return True
        # "auto": fallback arrow only if no physical mouse is present
        return self._physical_mouse_present is False

    def _should_enable_os_keepalive(self) -> bool:
        mcfg = self.get_mouse_cfg()
        if not bool(getattr(mcfg, "enabled", True)):
            return False
        if not bool(getattr(mcfg, "enable_mouse_keys_keepalive", True)):
            return False
        mode = str(getattr(mcfg, "cursor_mode", "native_only"))
        if mode == "off":
            return False
        # On Linux, if a real /dev/uinput USB mouse exists, the kernel already exposes the OS pointer!
        if IS_LINUX and os.path.exists("/dev/uinput") and os.access("/dev/uinput", os.W_OK):
            return False
        # On macOS, CoreGraphics already drives the genuine OS pointer.
        if IS_MACOS:
            return True
        # On Windows, keep Mouse Keys active when no physical mouse is detected (or in native_only/auto/always)
        return self._physical_mouse_present is False or mode == "always"

    def evaluate_state(self, physical_label: Optional[str] = None) -> None:
        mcfg = self.get_mouse_cfg()
        mode = str(getattr(mcfg, "cursor_mode", "native_only"))
        want_overlay = self._should_show_overlay()
        want_mk = self._should_enable_os_keepalive()

        if want_mk:
            self.keep_alive.enable()
        else:
            self.keep_alive.restore()

        if self.overlay is not None and self.root is not None:
            def apply_ui():
                if self.overlay is None:
                    return
                if want_overlay:
                    self.overlay.show()
                    self.overlay.refresh_style()
                else:
                    self.overlay.hide()
            try:
                self.root.after(0, apply_ui)
            except Exception:
                pass

        if physical_label is None:
            _, physical_label = detect_physical_mouse()
        if mode == "native_only" and not want_overlay:
            rescue_label = (
                "المؤشر: حقيقي بالنظام (Mouse Keys نشط ✓)"
                if want_mk
                else "المؤشر: مؤشر النظام الحقيقي ✓"
            )
        elif want_overlay:
            rescue_label = "الإنقاذ: السهم الاحتياطي نشط ✓"
        elif mode == "auto":
            rescue_label = "الإنقاذ: جاهز تلقائياً"
        else:
            rescue_label = "الإنقاذ: متوقف"
        pair = (physical_label, rescue_label)
        if pair != self._last_status_pair:
            self._last_status_pair = pair
            self.on_status_changed(physical_label, rescue_label)

    def notify_settings_changed(self) -> None:
        self._manual_hidden = False
        self._manual_force_show = False
        self.evaluate_state()

    def set_button_state(self, btn_mask: int) -> None:
        if self.overlay is not None:
            self.overlay.set_button_state(btn_mask)

    def toggle_overlay_now(self) -> None:
        is_vis = bool(self.overlay and self.overlay.visible)
        if is_vis:
            self._manual_hidden = True
            self._manual_force_show = False
            self.log("[CURSOR] تم إخفاء المؤشر العائم مؤقتاً (Ctrl+Alt+M).")
        else:
            self._manual_hidden = False
            self._manual_force_show = True
            self.log("[CURSOR] تم إظهار المؤشر العائم يدوياً (Ctrl+Alt+M).")
        self.evaluate_state()

    def shutdown(self) -> None:
        self._stop_evt.set()
        if self._hotkey_listener is not None:
            try:
                self._hotkey_listener.stop()
            except Exception:
                pass
            self._hotkey_listener = None
        if self.overlay is not None:
            self.overlay.destroy()
        self.keep_alive.restore()
