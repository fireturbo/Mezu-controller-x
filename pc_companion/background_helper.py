"""
مساعد التشغيل في الخلفية والتشغيل التلقائي مع النظام وأيقونة شريط المهام (System Tray):
- Windows: HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run باستخدام pythonw.exe (بدون نافذة طرفية).
- Linux: ~/.config/autostart/usb-hub-control.desktop
- macOS: ~/Library/LaunchAgents/com.mezutec.usbhub.plist
- أيقونة شريط المهام (System Tray) اختيارية عبر pystray + Pillow مع تراجع آمن عند عدم توفرها.
"""

from __future__ import annotations

import os
import plistlib
import shutil
import sys
from pathlib import Path
from typing import Callable, Optional

IS_WINDOWS = sys.platform == "win32"
IS_MACOS = sys.platform == "darwin"
IS_LINUX = sys.platform.startswith("linux")

APP_RUN_NAME = "USBHubControl"
MAC_LABEL = "com.mezutec.usbhub"

try:
    import pystray
    from PIL import Image, ImageDraw
    HAS_TRAY = True
except Exception:
    pystray = None
    Image = None
    ImageDraw = None
    HAS_TRAY = False


def _script_path() -> Path:
    return Path(__file__).resolve().parent / "usb_hub_pc.py"


def _linux_desktop_file() -> Path:
    return Path.home() / ".config" / "autostart" / "usb-hub-control.desktop"


def _mac_plist_file() -> Path:
    return Path.home() / "Library" / "LaunchAgents" / f"{MAC_LABEL}.plist"


def _windows_python_gui_exe() -> str:
    exe = Path(sys.executable)
    if exe.name.lower() == "python.exe":
        pw = exe.with_name("pythonw.exe")
        if pw.exists():
            return str(pw)
    found = shutil.which("pythonw")
    return found or str(exe)


def is_autostart_enabled() -> bool:
    if IS_WINDOWS:
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run", 0, winreg.KEY_READ) as key:
                val, _ = winreg.QueryValueEx(key, APP_RUN_NAME)
                return bool(val)
        except Exception:
            return False
    if IS_LINUX:
        return _linux_desktop_file().is_file()
    if IS_MACOS:
        return _mac_plist_file().is_file()
    return False


def set_autostart_enabled(enable: bool, log_fn: Callable[[str], None]) -> bool:
    script = str(_script_path())
    try:
        if IS_WINDOWS:
            import winreg
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run", 0, winreg.KEY_SET_VALUE) as key:
                if enable:
                    py = _windows_python_gui_exe()
                    cmd = f'"{py}" "{script}" --background'
                    winreg.SetValueEx(key, APP_RUN_NAME, 0, winreg.REG_SZ, cmd)
                    log_fn("[AUTOSTART] تم تفعيل التشغيل التلقائي مع Windows في الخلفية ✓")
                else:
                    try:
                        winreg.DeleteValue(key, APP_RUN_NAME)
                    except FileNotFoundError:
                        pass
                    log_fn("[AUTOSTART] تم إيقاف التشغيل التلقائي مع Windows.")
            return True

        if IS_LINUX:
            desktop = _linux_desktop_file()
            if enable:
                desktop.parent.mkdir(parents=True, exist_ok=True)
                content = (
                    "[Desktop Entry]\n"
                    "Type=Application\n"
                    "Name=Mezu Controller X\n"
                    "Comment=Mezu Controller X — يعمل في الخلفية ويتصل تلقائياً بأي هاتف مثبّت عليه التطبيق\n"
                    f'Exec="{sys.executable}" "{script}" --background\n'
                    "X-GNOME-Autostart-enabled=true\n"
                    "Terminal=false\n"
                    "Categories=Utility;\n"
                )
                desktop.write_text(content, encoding="utf-8")
                log_fn(f"[AUTOSTART] تم تفعيل التشغيل التلقائي على Linux ({desktop}) ✓")
            else:
                if desktop.exists():
                    desktop.unlink()
                log_fn("[AUTOSTART] تم إيقاف التشغيل التلقائي على Linux.")
            return True

        if IS_MACOS:
            plist_path = _mac_plist_file()
            if enable:
                plist_path.parent.mkdir(parents=True, exist_ok=True)
                data = {
                    "Label": MAC_LABEL,
                    "ProgramArguments": [sys.executable, script, "--background"],
                    "RunAtLoad": True,
                    "KeepAlive": False,
                }
                with open(plist_path, "wb") as f:
                    plistlib.dump(data, f)
                log_fn(f"[AUTOSTART] تم تفعيل التشغيل التلقائي على macOS ({plist_path}) ✓")
            else:
                if plist_path.exists():
                    plist_path.unlink()
                log_fn("[AUTOSTART] تم إيقاف التشغيل التلقائي على macOS.")
            return True
    except Exception as exc:
        log_fn(f"[AUTOSTART] تعذر تعديل التشغيل التلقائي: {exc}")
        return False

    return False


def _create_tray_icon_image():
    icon_file = Path(__file__).resolve().parent / "app_icon.png"
    if icon_file.is_file():
        try:
            return Image.open(icon_file).convert("RGBA").resize((64, 64), Image.LANCZOS)
        except Exception:
            pass
    size = 64
    img = Image.new("RGBA", (size, size), (11, 14, 20, 255))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([4, 4, 60, 60], radius=14, fill=(19, 24, 34, 255), outline=(0, 212, 255, 255), width=3)
    draw.rectangle([24, 22, 40, 44], fill=(0, 212, 255, 255))
    draw.rectangle([27, 13, 31, 22], fill=(240, 244, 250, 255))
    draw.rectangle([33, 13, 37, 22], fill=(240, 244, 250, 255))
    draw.rectangle([29, 44, 35, 52], fill=(16, 232, 138, 255))
    return img


class SystemTrayController:
    """Optional cross-platform system tray icon that keeps USB Hub Control running silently in the background."""

    def __init__(
        self,
        on_open: Callable[[], None],
        on_scan: Callable[[], None],
        on_quit: Callable[[], None],
        log_fn: Callable[[str], None],
        on_check_updates: Optional[Callable[[], None]] = None,
    ) -> None:
        self.on_open = on_open
        self.on_scan = on_scan
        self.on_quit = on_quit
        self.on_check_updates = on_check_updates
        self.log = log_fn
        self._icon = None
        self.available = HAS_TRAY

    def start(self) -> bool:
        if not HAS_TRAY:
            return False
        if self._icon is not None:
            return True
        try:
            items = [
                pystray.MenuItem("فتح لوحة التحكم", lambda _icon, _item: self.on_open(), default=True),
                pystray.MenuItem("إعادة البحث عن الهاتف الآن", lambda _icon, _item: self.on_scan()),
            ]
            if self.on_check_updates is not None:
                items.append(pystray.MenuItem("التحقق من التحديثات", lambda _icon, _item: self.on_check_updates()))
            items.extend([
                pystray.Menu.SEPARATOR,
                pystray.MenuItem("خروج نهائي", lambda _icon, _item: self.on_quit()),
            ])
            menu = pystray.Menu(*items)
            self._icon = pystray.Icon(
                APP_RUN_NAME,
                _create_tray_icon_image(),
                "Mezu Controller X — يعمل في الخلفية",
                menu,
            )
            self._icon.run_detached()
            return True
        except Exception as exc:
            self._icon = None
            self.log(f"[TRAY] تعذر تشغيل أيقونة شريط المهام: {exc}")
            return False

    def notify(self, title: str, message: str) -> bool:
        if self._icon is None:
            return False
        try:
            self._icon.notify(message, title)
            return True
        except Exception:
            return False

    def stop(self) -> None:
        if self._icon is not None:
            try:
                self._icon.stop()
            except Exception:
                pass
            self._icon = None
