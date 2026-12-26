"""
مساعد تعريف الهاتف كشاشة إضافية (Extended / Secondary Virtual Display):
- يفحص الشاشات المتاحة حالياً عبر mss.
- Linux (X11): يحاول إنشاء شاشة افتراضية عبر xrandr (إذا كان التعريف يدعم مخرج VIRTUAL* أو مخرج غير متصل)
  ويضيفها يمين الشاشة الأساسية مع تنظيفها عند الإغلاق.
- Windows: يفحص وجود تعريف شاشة افتراضية موقّع (مثل Virtual Display Driver / IddSampleDriver / Parsec / spacedesk)،
  ويشغّل وضع Extend (DisplaySwitch.exe /extend) إذا توفرت شاشة ثانية.
- macOS: يكتشف الشاشات الإضافية، ويعرض رابط أداة BetterDisplay المجانية عند عدم وجود شاشة ثانية.
"""

from __future__ import annotations

import atexit
import os
import re
import shutil
import subprocess
import sys
import webbrowser
from typing import Callable, Optional, Tuple

IS_WINDOWS = sys.platform == "win32"
IS_MACOS = sys.platform == "darwin"
IS_LINUX = sys.platform.startswith("linux")

WINDOWS_VDD_URL = "https://github.com/VirtualDrivers/Virtual-Display-Driver/releases"
MAC_BETTERDISPLAY_URL = "https://github.com/waydabber/BetterDisplay/releases"


def count_monitors() -> int:
    try:
        import mss
        with mss.mss() as sct:
            return max(0, len(sct.monitors) - 1)
    except Exception:
        return 0


def _detect_windows_virtual_display_driver() -> Tuple[bool, str]:
    if not IS_WINDOWS:
        return False, ""
    try:
        res = subprocess.run(
            ["pnputil", "/enum-drivers"],
            capture_output=True,
            text=True,
            timeout=8,
        )
        out = (res.stdout or "").lower()
        for token, label in [
            ("mttvdd", "Virtual Display Driver (MTTVDD)"),
            ("iddsampledriver", "IddSampleDriver"),
            ("virtual display", "Virtual Display Driver"),
            ("parsec", "Parsec Virtual Display"),
            ("spacedesk", "spacedesk Display Driver"),
            ("amyuni", "Amyuni Indirect Display"),
        ]:
            if token in out:
                return True, label
    except Exception:
        pass
    return False, ""


def get_secondary_display_status() -> Tuple[bool, str]:
    """Returns (has_secondary_monitor, status_message_ar)."""
    cnt = count_monitors()
    if cnt >= 2:
        return True, f"تم اكتشاف {cnt} شاشات — يمكنك اختيار الشاشة الثانية للبث كشاشة إضافية ✓"

    if IS_WINDOWS:
        has_drv, name = _detect_windows_virtual_display_driver()
        if has_drv:
            return False, f"التعريف ({name}) مثبّت — فعّل وضع Extend (Win+P) ثم حدّث قائمة الشاشات."
        return (
            False,
            "لا توجد شاشة ثانية حالياً — على Windows يلزم تثبيت تعريف شاشة افتراضية موقّع (مثل Virtual Display Driver) أو استخدام قطعة HDMI Dummy.",
        )

    if IS_LINUX:
        if os.environ.get("XDG_SESSION_TYPE", "").lower() == "wayland":
            return (
                False,
                "جلسة Wayland: استخدم ميزة الشاشة الافتراضية المدمجة في بيئة سطح المكتب (GNOME/KDE) أو جلسة X11.",
            )
        if shutil.which("xrandr"):
            return False, "شاشة واحدة نشطة — يمكنك الضغط على «تفعيل شاشة إضافية» لإنشائها عبر xrandr (إن كان المخرج متاحاً)."
        return False, "أداة xrandr غير مثبتة على هذا النظام."

    if IS_MACOS:
        return (
            False,
            "شاشة واحدة نشطة — على macOS استخدم أداة BetterDisplay المجانية لإنشاء شاشة افتراضية ثم حدّث القائمة.",
        )

    return False, "شاشة واحدة نشطة."


class VirtualDisplayManager:
    """Manages optional secondary virtual monitor lifecycle across Linux X11, Windows, and macOS."""

    def __init__(self, log_fn: Callable[[str], None]) -> None:
        self.log = log_fn
        self._linux_output: Optional[str] = None
        self._linux_mode_name: Optional[str] = None
        atexit.register(self.cleanup)

    def _xrandr_primary_and_virtual(self) -> Tuple[Optional[str], Optional[str]]:
        try:
            out = subprocess.run(["xrandr", "--query"], capture_output=True, text=True, timeout=5).stdout
        except Exception:
            return None, None
        primary = None
        virtual = None
        for line in out.splitlines():
            if " connected" in line:
                name = line.split()[0]
                if "primary" in line:
                    primary = name
                elif primary is None:
                    primary = name
            elif line.startswith("VIRTUAL") and " disconnected" in line and virtual is None:
                virtual = line.split()[0]
        return primary, virtual

    def _enable_linux_x11(self, width: int, height: int, fps: int) -> Tuple[bool, str]:
        if not shutil.which("xrandr"):
            return False, "أمر xrandr غير متوفر على هذا النظام."
        primary, virtual = self._xrandr_primary_and_virtual()
        if not primary or not virtual:
            return (
                False,
                "لم يعثر xrandr على مخرج VIRTUAL* — على Linux يمكنك تفعيل VirtualHeads في إعدادات Xorg أو استخدام مخرج HDMI/DP Dummy.",
            )

        mode_name = f"USBHUB_{width}x{height}_{fps}"
        modeline_args = None
        if shutil.which("cvt"):
            cvt = subprocess.run(["cvt", str(width), str(height), str(fps)], capture_output=True, text=True, timeout=4).stdout
            for line in cvt.splitlines():
                if line.strip().startswith("Modeline"):
                    parts = line.split()
                    # Replace quoted cvt label with our mode_name
                    modeline_args = [mode_name] + parts[2:]
                    break

        if not modeline_args:
            return False, "تعذر توليد توقيت العرض (أمر cvt غير متاح)."

        try:
            subprocess.run(["xrandr", "--newmode", *modeline_args], capture_output=True, timeout=5)
            subprocess.run(["xrandr", "--addmode", virtual, mode_name], capture_output=True, timeout=5)
            res = subprocess.run(
                ["xrandr", "--output", virtual, "--mode", mode_name, "--right-of", primary],
                capture_output=True,
                text=True,
                timeout=6,
            )
            if res.returncode == 0:
                self._linux_output = virtual
                self._linux_mode_name = mode_name
                msg = f"تم إنشاء شاشة إضافية افتراضية ({virtual} بدقة {width}x{height}) يمين الشاشة {primary} ✓"
                self.log(f"[DISPLAY] {msg}")
                return True, msg
            err = (res.stderr or res.stdout).strip()
            return False, f"رفض xrandr تفعيل الشاشة الإضافية: {err}"
        except Exception as exc:
            return False, f"خطأ أثناء إنشاء الشاشة الإضافية: {exc}"

    def try_enable_secondary_display(self, width: int = 1280, height: int = 720, fps: int = 60) -> Tuple[bool, str]:
        """
        Ensures a secondary monitor is available.
        Returns (ready, arabic_status_message).
        """
        cnt = count_monitors()
        if cnt >= 2:
            if IS_WINDOWS:
                try:
                    subprocess.run(["DisplaySwitch.exe", "/extend"], capture_output=True, timeout=4)
                except Exception:
                    pass
            return True, f"تم تفعيل الشاشة الثانية الموجودة ({cnt} شاشات متاحة) ✓"

        if IS_LINUX and os.environ.get("XDG_SESSION_TYPE", "").lower() != "wayland":
            return self._enable_linux_x11(width, height, fps)

        if IS_WINDOWS:
            has_drv, name = _detect_windows_virtual_display_driver()
            if has_drv:
                try:
                    subprocess.run(["DisplaySwitch.exe", "/extend"], capture_output=True, timeout=4)
                except Exception:
                    pass
                new_cnt = count_monitors()
                if new_cnt >= 2:
                    return True, f"تم تمديد العرض عبر {name} ✓"
                return False, f"تم استدعاء Win+P Extend لكن ما زالت شاشة واحدة فعّالة — افتح إعدادات {name} لإنشاء شاشة افتراضية."
            return (
                False,
                "يلزم تعريف شاشة افتراضية موقّع على Windows (مثل Virtual Display Driver) أو HDMI Dummy لإنشاء شاشة ثانية.",
            )

        if IS_MACOS:
            return (
                False,
                "على macOS ثبّت أداة BetterDisplay المجانية لإنشاء شاشة افتراضية ثم حدّث قائمة الشاشات.",
            )

        return False, "تعذر إنشاء شاشة إضافية تلقائياً في هذه الجلسة."

    def open_driver_guide_page(self) -> None:
        if IS_WINDOWS:
            webbrowser.open(WINDOWS_VDD_URL)
        elif IS_MACOS:
            webbrowser.open(MAC_BETTERDISPLAY_URL)
        else:
            self.log("[DISPLAY] على Linux/X11 تأكد من وجود xrandr وتفعيل VirtualHeads أو استخدام جلسة شاشة افتراضية في GNOME/KDE.")

    def cleanup(self) -> None:
        if IS_LINUX and self._linux_output and shutil.which("xrandr"):
            try:
                subprocess.run(["xrandr", "--output", self._linux_output, "--off"], capture_output=True, timeout=4)
                if self._linux_mode_name:
                    subprocess.run(["xrandr", "--delmode", self._linux_output, self._linux_mode_name], capture_output=True, timeout=4)
                    subprocess.run(["xrandr", "--rmmode", self._linux_mode_name], capture_output=True, timeout=4)
                self.log(f"[DISPLAY] تم فصل وإزالة الشاشة الإضافية ({self._linux_output}).")
            except Exception:
                pass
            self._linux_output = None
            self._linux_mode_name = None
