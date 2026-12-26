"""
مسارات مؤشر الماوس الحقيقي على مستوى النظام (Windows / Linux / macOS):
- Linux: إنشاء فأرة USB HID حقيقية داخل النواة عبر /dev/uinput (تعمل على X11 و Wayland والألعاب
  وتُظهر سهم الماوس الأصلي الكامل للنظام بدون أي مؤشر عائم مزيّف).
- macOS: حقن أحداث CoreGraphics HID الأصلية مع kCGMouseEventDeltaX/Y والسحب والتمرير
  وإظهار مؤشر النظام الأصلي (مع فحص صلاحية Accessibility).
- Windows: Win32 SendInput النسبي والمطلق + فحص ظهور المؤشر الأصلي (GetCursorInfo)
  + جسر اختياري لتعريف Interception الموقّع إذا كان مثبّتاً مسبقاً على الجهاز.
"""

from __future__ import annotations

import atexit
import ctypes
import os
import shutil
import struct
import subprocess
import sys
import time
from typing import Callable, Optional, Tuple

IS_WINDOWS = sys.platform == "win32"
IS_MACOS = sys.platform == "darwin"
IS_LINUX = sys.platform.startswith("linux")

if IS_LINUX:
    import fcntl


# -------------------- Linux Kernel Virtual USB Mouse (/dev/uinput) --------------------
class LinuxUinputMouse:
    """
    Pure-Python Linux uinput virtual USB mouse (zero external pip dependencies).
    Registers a real kernel HID mouse device (BUS_USB) so X11, Wayland (GNOME/KDE/Sway),
    and games expose the genuine native OS cursor, hover states, dragging, and side buttons.
    """

    EV_SYN = 0x00
    EV_KEY = 0x01
    EV_REL = 0x02

    SYN_REPORT = 0x00

    REL_X = 0x00
    REL_Y = 0x01
    REL_HWHEEL = 0x06
    REL_WHEEL = 0x08

    BTN_LEFT = 0x110
    BTN_RIGHT = 0x111
    BTN_MIDDLE = 0x112
    BTN_SIDE = 0x113
    BTN_EXTRA = 0x114

    BUS_USB = 0x03

    # Linux ioctl numbers (x86_64/arm64 standard encoding)
    _IOC_NRBITS = 8
    _IOC_TYPEBITS = 8
    _IOC_SIZEBITS = 14
    _IOC_NRSHIFT = 0
    _IOC_TYPESHIFT = _IOC_NRSHIFT + _IOC_NRBITS
    _IOC_SIZESHIFT = _IOC_TYPESHIFT + _IOC_TYPEBITS
    _IOC_DIRSHIFT = _IOC_SIZESHIFT + _IOC_SIZEBITS
    _IOC_NONE = 0
    _IOC_WRITE = 1

    @classmethod
    def _ioc(cls, direction: int, ioc_type: int, nr: int, size: int) -> int:
        return (
            (direction << cls._IOC_DIRSHIFT)
            | (ioc_type << cls._IOC_TYPESHIFT)
            | (nr << cls._IOC_NRSHIFT)
            | (size << cls._IOC_SIZESHIFT)
        )

    @classmethod
    def _io(cls, ioc_type: str, nr: int) -> int:
        return cls._ioc(cls._IOC_NONE, ord(ioc_type), nr, 0)

    @classmethod
    def _iow(cls, ioc_type: str, nr: int, size: int) -> int:
        return cls._ioc(cls._IOC_WRITE, ord(ioc_type), nr, size)

    def __init__(self, log_fn: Callable[[str], None]) -> None:
        self.log = log_fn
        self.fd: Optional[int] = None
        self.available = False
        self.last_error = ""
        self._btn_map = {
            "left": self.BTN_LEFT,
            "right": self.BTN_RIGHT,
            "middle": self.BTN_MIDDLE,
            "x1": self.BTN_SIDE,
            "x2": self.BTN_EXTRA,
        }
        if IS_LINUX:
            self.open()
            atexit.register(self.close)

    @staticmethod
    def udev_setup_command() -> str:
        return (
            'echo \'KERNEL=="uinput", MODE="0660", GROUP="input", OPTIONS+="static_node=uinput"\' '
            '| sudo tee /etc/udev/rules.d/99-usb-hub-uinput.rules '
            '&& sudo udevadm control --reload-rules && sudo udevadm trigger '
            '&& sudo usermod -aG input "$USER"'
        )

    def open(self) -> bool:
        if not IS_LINUX:
            return False
        if self.fd is not None:
            return True
        if not os.path.exists("/dev/uinput"):
            self.last_error = "ملف /dev/uinput غير موجود (شغّل: sudo modprobe uinput)"
            return False
        try:
            fd = os.open("/dev/uinput", os.O_WRONLY | os.O_NONBLOCK)
        except PermissionError:
            self.last_error = (
                "لا توجد صلاحية للكتابة في /dev/uinput — نفّذ أمر قاعدة udev ثم أعد تسجيل الدخول."
            )
            self.log(f"[MOUSE-LINUX] {self.last_error}")
            self.log(f"[MOUSE-LINUX] الأمر: {self.udev_setup_command()}")
            return False
        except Exception as exc:
            self.last_error = str(exc)
            return False

        try:
            UI_SET_EVBIT = self._iow("U", 100, 4)
            UI_SET_KEYBIT = self._iow("U", 101, 4)
            UI_SET_RELBIT = self._iow("U", 102, 4)
            UI_DEV_SETUP = self._iow("U", 3, 92)  # struct uinput_setup (8 + 80 + 4)
            UI_DEV_CREATE = self._io("U", 1)

            fcntl.ioctl(fd, UI_SET_EVBIT, self.EV_SYN)
            fcntl.ioctl(fd, UI_SET_EVBIT, self.EV_KEY)
            fcntl.ioctl(fd, UI_SET_EVBIT, self.EV_REL)

            for btn in self._btn_map.values():
                fcntl.ioctl(fd, UI_SET_KEYBIT, btn)
            for rel in (self.REL_X, self.REL_Y, self.REL_WHEEL, self.REL_HWHEEL):
                fcntl.ioctl(fd, UI_SET_RELBIT, rel)

            name = b"Mezu Controller X Real Mouse"
            name_padded = name.ljust(80, b"\x00")[:80]
            try:
                # Modern Linux 4.5+ UI_DEV_SETUP
                setup = struct.pack("<HHHH80sI", self.BUS_USB, 0x1D6B, 0x0247, 1, name_padded, 0)
                fcntl.ioctl(fd, UI_DEV_SETUP, setup)
            except OSError:
                # Legacy uinput_user_dev fallback
                legacy_id = struct.pack("<HHHH", self.BUS_USB, 0x1D6B, 0x0247, 1)
                legacy_tail = b"\x00" * (4 + (64 * 4 * 4))  # ff_effects_max + absmax/min/fuzz/flat
                os.write(fd, name_padded + legacy_id + legacy_tail)

            fcntl.ioctl(fd, UI_DEV_CREATE)
            self.fd = fd
            self.available = True
            self.last_error = ""
            # Give libinput/compositor a brief moment to register the new USB pointer device
            time.sleep(0.05)
            self.log("[MOUSE-LINUX] تم تسجيل فأرة USB حقيقية داخل النواة (/dev/uinput) — مؤشر النظام الأصلي نشط ✓")
            return True
        except Exception as exc:
            try:
                os.close(fd)
            except Exception:
                pass
            self.last_error = str(exc)
            self.log(f"[MOUSE-LINUX] تعذر إنشاء جهاز uinput: {exc}")
            return False

    def _emit(self, ev_type: int, code: int, value: int) -> None:
        if self.fd is None:
            return
        # struct input_event on 64-bit Linux: long tv_sec, long tv_usec, u16 type, u16 code, s32 value
        if struct.calcsize("l") == 8:
            pkt = struct.pack("qqHHi", 0, 0, ev_type, code, int(value))
        else:
            pkt = struct.pack("llHHi", 0, 0, ev_type, code, int(value))
        os.write(self.fd, pkt)

    def _sync(self) -> None:
        self._emit(self.EV_SYN, self.SYN_REPORT, 0)

    def move_relative(self, dx: int, dy: int) -> bool:
        if not self.available or self.fd is None:
            return False
        if dx == 0 and dy == 0:
            return True
        try:
            if dx != 0:
                self._emit(self.EV_REL, self.REL_X, dx)
            if dy != 0:
                self._emit(self.EV_REL, self.REL_Y, dy)
            self._sync()
            return True
        except Exception:
            return False

    def scroll(self, horizontal: int, vertical: int) -> bool:
        if not self.available or self.fd is None:
            return False
        try:
            if vertical != 0:
                self._emit(self.EV_REL, self.REL_WHEEL, vertical)
            if horizontal != 0:
                self._emit(self.EV_REL, self.REL_HWHEEL, horizontal)
            if vertical != 0 or horizontal != 0:
                self._sync()
            return True
        except Exception:
            return False

    def press_button(self, button_name: str, down: bool) -> bool:
        if not self.available or self.fd is None:
            return False
        code = self._btn_map.get(button_name)
        if code is None:
            return False
        try:
            self._emit(self.EV_KEY, code, 1 if down else 0)
            self._sync()
            return True
        except Exception:
            return False

    def move_absolute(self, x: int, y: int) -> bool:
        # Relative uinput mouse doesn't expose absolute coordinates; caller falls back gracefully
        return False

    def get_cursor_pos(self) -> Optional[Tuple[int, int]]:
        return None

    def close(self) -> None:
        if self.fd is not None:
            try:
                UI_DEV_DESTROY = self._io("U", 2)
                fcntl.ioctl(self.fd, UI_DEV_DESTROY)
            except Exception:
                pass
            try:
                os.close(self.fd)
            except Exception:
                pass
            self.fd = None
        self.available = False


# -------------------- macOS CoreGraphics Native HID Mouse --------------------
class _CGPoint(ctypes.Structure):
    _fields_ = [("x", ctypes.c_double), ("y", ctypes.c_double)]


class MacCoreGraphicsMouse:
    """
    Native macOS CoreGraphics mouse backend using kCGEventSourceStateHIDSystemState.
    Drives the genuine macOS system cursor with proper delta movement, drag events,
    scroll wheel, and Accessibility permission detection.
    """

    kCGEventLeftMouseDown = 1
    kCGEventLeftMouseUp = 2
    kCGEventRightMouseDown = 3
    kCGEventRightMouseUp = 4
    kCGEventMouseMoved = 5
    kCGEventLeftMouseDragged = 6
    kCGEventRightMouseDragged = 7
    kCGEventOtherMouseDown = 25
    kCGEventOtherMouseUp = 26
    kCGEventOtherMouseDragged = 27

    kCGMouseButtonLeft = 0
    kCGMouseButtonRight = 1
    kCGMouseButtonCenter = 2

    kCGMouseEventDeltaX = 4
    kCGMouseEventDeltaY = 5
    kCGMouseEventButtonNumber = 3

    kCGHIDEventTap = 0
    kCGEventSourceStateHIDSystemState = 1
    kCGScrollEventUnitLine = 1

    def __init__(self, log_fn: Callable[[str], None]) -> None:
        self.log = log_fn
        self.available = False
        self.trusted = False
        self.last_error = ""
        self._cg = None
        self._cf = None
        self._source = None
        self._held_buttons: set[str] = set()
        if IS_MACOS:
            self._init_mac()
            atexit.register(self.close)

    def _init_mac(self) -> None:
        cg_path = "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics"
        cf_path = "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation"
        as_path = "/System/Library/Frameworks/ApplicationServices.framework/ApplicationServices"
        if not os.path.exists(cg_path):
            self.last_error = "CoreGraphics غير متوفر"
            return
        try:
            self._cg = ctypes.CDLL(cg_path)
            self._cf = ctypes.CDLL(cf_path)
            if os.path.exists(as_path):
                app_srv = ctypes.CDLL(as_path)
                app_srv.AXIsProcessTrusted.restype = ctypes.c_bool
                self.trusted = bool(app_srv.AXIsProcessTrusted())
            else:
                self.trusted = True

            self._cg.CGEventSourceCreate.argtypes = [ctypes.c_int32]
            self._cg.CGEventSourceCreate.restype = ctypes.c_void_p
            self._cg.CGEventCreate.argtypes = [ctypes.c_void_p]
            self._cg.CGEventCreate.restype = ctypes.c_void_p
            self._cg.CGEventGetLocation.argtypes = [ctypes.c_void_p]
            self._cg.CGEventGetLocation.restype = _CGPoint
            self._cg.CGEventCreateMouseEvent.argtypes = [
                ctypes.c_void_p, ctypes.c_uint32, _CGPoint, ctypes.c_uint32
            ]
            self._cg.CGEventCreateMouseEvent.restype = ctypes.c_void_p
            self._cg.CGEventSetIntegerValueField.argtypes = [ctypes.c_void_p, ctypes.c_uint32, ctypes.c_int64]
            self._cg.CGEventPost.argtypes = [ctypes.c_uint32, ctypes.c_void_p]
            self._cg.CGEventCreateScrollWheelEvent2.argtypes = [
                ctypes.c_void_p, ctypes.c_uint32, ctypes.c_uint32, ctypes.c_int32, ctypes.c_int32
            ]
            self._cg.CGEventCreateScrollWheelEvent2.restype = ctypes.c_void_p
            self._cf.CFRelease.argtypes = [ctypes.c_void_p]
            self._cg.CGDisplayShowCursor.argtypes = [ctypes.c_uint32]
            self._cg.CGMainDisplayID.restype = ctypes.c_uint32

            self._source = self._cg.CGEventSourceCreate(self.kCGEventSourceStateHIDSystemState)
            self.available = True
            self.ensure_cursor_visible()
            if not self.trusted:
                self.last_error = "مطلوب منح صلاحية Accessibility للتطبيق في System Settings > Privacy & Security."
                self.log(f"[MOUSE-MAC] تنبيه: {self.last_error}")
            else:
                self.log("[MOUSE-MAC] تم تفعيل مؤشر النظام الأصلي عبر CoreGraphics ✓")
        except Exception as exc:
            self.last_error = str(exc)
            self.available = False

    def ensure_cursor_visible(self) -> None:
        if not self._cg:
            return
        try:
            self._cg.CGDisplayShowCursor(self._cg.CGMainDisplayID())
        except Exception:
            pass

    def get_cursor_pos(self) -> Optional[Tuple[int, int]]:
        if not self.available or not self._cg:
            return None
        ev = self._cg.CGEventCreate(self._source)
        if not ev:
            return None
        try:
            pt = self._cg.CGEventGetLocation(ev)
            return int(round(pt.x)), int(round(pt.y))
        finally:
            self._cf.CFRelease(ev)

    def _current_move_event_and_btn(self) -> Tuple[int, int]:
        if "left" in self._held_buttons:
            return self.kCGEventLeftMouseDragged, self.kCGMouseButtonLeft
        if "right" in self._held_buttons:
            return self.kCGEventRightMouseDragged, self.kCGMouseButtonRight
        if "middle" in self._held_buttons or "x1" in self._held_buttons or "x2" in self._held_buttons:
            return self.kCGEventOtherMouseDragged, self.kCGMouseButtonCenter
        return self.kCGEventMouseMoved, self.kCGMouseButtonLeft

    def move_relative(self, dx: int, dy: int) -> bool:
        if not self.available or not self._cg:
            return False
        if dx == 0 and dy == 0:
            return True
        pos = self.get_cursor_pos() or (500, 400)
        nx, ny = float(pos[0] + dx), float(pos[1] + dy)
        ev_type, btn = self._current_move_event_and_btn()
        ev = self._cg.CGEventCreateMouseEvent(self._source, ev_type, _CGPoint(nx, ny), btn)
        if not ev:
            return False
        try:
            self._cg.CGEventSetIntegerValueField(ev, self.kCGMouseEventDeltaX, int(dx))
            self._cg.CGEventSetIntegerValueField(ev, self.kCGMouseEventDeltaY, int(dy))
            self._cg.CGEventPost(self.kCGHIDEventTap, ev)
            return True
        finally:
            self._cf.CFRelease(ev)

    def move_absolute(self, x: int, y: int) -> bool:
        if not self.available or not self._cg:
            return False
        ev_type, btn = self._current_move_event_and_btn()
        ev = self._cg.CGEventCreateMouseEvent(self._source, ev_type, _CGPoint(float(x), float(y)), btn)
        if not ev:
            return False
        try:
            self._cg.CGEventPost(self.kCGHIDEventTap, ev)
            return True
        finally:
            self._cf.CFRelease(ev)

    def scroll(self, horizontal: int, vertical: int) -> bool:
        if not self.available or not self._cg:
            return False
        if horizontal == 0 and vertical == 0:
            return True
        ev = self._cg.CGEventCreateScrollWheelEvent2(
            self._source,
            self.kCGScrollEventUnitLine,
            2,
            int(vertical),
            int(horizontal),
        )
        if not ev:
            return False
        try:
            self._cg.CGEventPost(self.kCGHIDEventTap, ev)
            return True
        finally:
            self._cf.CFRelease(ev)

    def press_button(self, button_name: str, down: bool) -> bool:
        if not self.available or not self._cg:
            return False
        pos = self.get_cursor_pos() or (500, 400)
        pt = _CGPoint(float(pos[0]), float(pos[1]))
        btn_info = {
            "left": (self.kCGEventLeftMouseDown, self.kCGEventLeftMouseUp, self.kCGMouseButtonLeft),
            "right": (self.kCGEventRightMouseDown, self.kCGEventRightMouseUp, self.kCGMouseButtonRight),
            "middle": (self.kCGEventOtherMouseDown, self.kCGEventOtherMouseUp, self.kCGMouseButtonCenter),
            "x1": (self.kCGEventOtherMouseDown, self.kCGEventOtherMouseUp, 3),
            "x2": (self.kCGEventOtherMouseDown, self.kCGEventOtherMouseUp, 4),
        }.get(button_name)
        if not btn_info:
            return False
        down_t, up_t, btn_num = btn_info
        ev = self._cg.CGEventCreateMouseEvent(self._source, down_t if down else up_t, pt, btn_num)
        if not ev:
            return False
        try:
            if button_name in ("middle", "x1", "x2"):
                self._cg.CGEventSetIntegerValueField(ev, self.kCGMouseEventButtonNumber, int(btn_num))
            self._cg.CGEventPost(self.kCGHIDEventTap, ev)
            if down:
                self._held_buttons.add(button_name)
            else:
                self._held_buttons.discard(button_name)
            return True
        finally:
            self._cf.CFRelease(ev)

    def close(self) -> None:
        if self._source and self._cf:
            try:
                self._cf.CFRelease(self._source)
            except Exception:
                pass
            self._source = None
        self.available = False


# -------------------- Helper: Active OS Cursor Backend Label --------------------
def describe_native_mouse_backend(win_raw, linux_uinput, mac_cg) -> str:
    if IS_LINUX:
        if linux_uinput and linux_uinput.available:
            return "المؤشر: فأرة USB حقيقية بالنواة (uinput) ✓"
        return "المؤشر: pynput احتياطي (فعّل صلاحية /dev/uinput)"
    if IS_MACOS:
        if mac_cg and mac_cg.available:
            if mac_cg.trusted:
                return "المؤشر: مؤشر macOS الأصلي (CoreGraphics) ✓"
            return "المؤشر: CoreGraphics (مطلوب صلاحية Accessibility)"
        return "المؤشر: pynput احتياطي"
    if IS_WINDOWS:
        if win_raw and win_raw.available:
            return "المؤشر: Windows SendInput + مؤشر النظام الأصلي"
        return "المؤشر: pynput احتياطي"
    return "المؤشر: pynput احتياطي"


def get_linux_uinput_status() -> Tuple[bool, str]:
    if not IS_LINUX:
        return True, "غير مطلوب على هذا النظام"
    if not os.path.exists("/dev/uinput"):
        return False, "وحدة uinput غير محمّلة (sudo modprobe uinput)"
    if os.access("/dev/uinput", os.W_OK):
        return True, "/dev/uinput متاح للكتابة ✓"
    return False, "صلاحية /dev/uinput مفقودة — شغّل أمر قاعدة udev"


def check_interception_installed_windows() -> bool:
    """Checks if the optional signed Interception kernel mouse driver is already installed."""
    if not IS_WINDOWS:
        return False
    sys32 = os.path.join(os.environ.get("SystemRoot", r"C:\Windows"), "System32", "drivers")
    return os.path.isfile(os.path.join(sys32, "mouse.sys")) and (
        os.path.isfile(os.path.join(os.path.dirname(__file__), "interception.dll"))
        or bool(shutil.which("interception.dll"))
    )
