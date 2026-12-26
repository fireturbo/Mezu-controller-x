"""
مدير التعريفات والحزم التلقائي لـ Mezu Controller X (Windows / Linux / macOS)
يتحقق من وجود Python وADB وتعريف ViGEmBus وحزم التحكم وبث الشاشة والكاميرا الافتراضية،
ويثبّت الناقص منها تلقائياً عند الطلب.
"""

from __future__ import annotations

import importlib.util
import os
import shutil
import subprocess
import sys
from dataclasses import dataclass
from typing import Callable, List


@dataclass
class ComponentStatus:
    key: str
    label_ar: str
    installed: bool
    detail: str
    required_for: str


def _has_module(name: str) -> bool:
    return importlib.util.find_spec(name) is not None


def _has_cmd(cmd: str) -> bool:
    return shutil.which(cmd) is not None


def _os_key() -> str:
    if sys.platform == "win32":
        return "windows"
    if sys.platform == "darwin":
        return "macos"
    return "linux"


def _bundled_drivers_dir() -> str:
    return os.path.join(os.path.dirname(os.path.abspath(__file__)), "drivers", _os_key())


def _find_adb_path() -> str | None:
    adb_name = "adb.exe" if sys.platform == "win32" else "adb"
    bundled = os.path.join(_bundled_drivers_dir(), "platform-tools", adb_name)
    if os.path.isfile(bundled):
        return bundled
    found = shutil.which("adb")
    if found:
        return found
    candidates = []
    if sys.platform == "win32":
        local = os.environ.get("LOCALAPPDATA", "")
        candidates.extend([
            os.path.join(local, "USBHubControl", "drivers", "windows", "platform-tools", "adb.exe"),
            os.path.join(local, "Android", "Sdk", "platform-tools", "adb.exe"),
            os.path.join(local, "Microsoft", "WinGet", "Links", "adb.exe"),
            os.path.join(os.environ.get("ProgramFiles", ""), "platform-tools", "adb.exe"),
            os.path.join(os.environ.get("USERPROFILE", ""), "platform-tools", "adb.exe"),
        ])
    else:
        home = os.path.expanduser("~")
        candidates.extend([
            os.path.join(home, ".local", "share", "usb-hub-control", "drivers", _os_key(), "platform-tools", "adb"),
            os.path.join(home, "Android", "Sdk", "platform-tools", "adb"),
            os.path.join(home, "Library", "Android", "sdk", "platform-tools", "adb"),
            "/usr/bin/adb",
            "/usr/local/bin/adb",
            "/opt/homebrew/bin/adb",
        ])
    for path in candidates:
        if path and os.path.isfile(path):
            return path
    return None


def _check_vigembus_windows() -> tuple[bool, str]:
    if sys.platform != "win32":
        return False, "غير مدعوم على هذا النظام (Windows فقط)"
    try:
        res = subprocess.run(
            ["sc", "query", "ViGEmBus"],
            capture_output=True,
            text=True,
            timeout=6,
        )
        out = (res.stdout + "\n" + res.stderr).lower()
        if "running" in out or "stopped" in out or "state" in out:
            state = "يعمل" if "running" in out else "مثبت"
            return True, f"تعريف ViGEmBus {state}"
    except Exception:
        pass
    try:
        res2 = subprocess.run(
            ["pnputil", "/enum-drivers"],
            capture_output=True,
            text=True,
            timeout=8,
        )
        if "vigembus" in res2.stdout.lower() or "nefarius" in res2.stdout.lower():
            return True, "مثبت في DriverStore"
    except Exception:
        pass
    return False, "غير مثبت — يلزم لذراعي Xbox وPlayStation"


def _check_v4l2loopback_linux() -> tuple[bool, str]:
    if not sys.platform.startswith("linux"):
        return False, ""
    if os.path.isdir("/sys/module/v4l2loopback"):
        return True, "وحدة v4l2loopback مفعلة"
    return False, "غير محمّلة — يلزم للكاميرا الافتراضية على Linux"


def inspect_all_components() -> List[ComponentStatus]:
    adb_path = _find_adb_path()
    items = [
        ComponentStatus(
            key="python",
            label_ar="بيئة Python 3",
            installed=sys.version_info >= (3, 9),
            detail=f"Python {sys.version.split()[0]}",
            required_for="تشغيل البرنامج الأساسي",
        ),
        ComponentStatus(
            key="adb",
            label_ar="أداة اتصال الهاتف (ADB)",
            installed=adb_path is not None,
            detail=adb_path or "غير موجودة — يلزم للتعرف على الهاتف عبر USB",
            required_for="اكتشاف الهاتف وفتح أنفاق USB",
        ),
        ComponentStatus(
            key="pynput",
            label_ar="مكتبة الماوس والكيبورد (pynput)",
            installed=_has_module("pynput"),
            detail="جاهزة" if _has_module("pynput") else "غير مثبتة",
            required_for="الماوس (5 أزرار) ولوحة المفاتيح",
        ),
        ComponentStatus(
            key="vgamepad",
            label_ar="مكتبة الأذرع الافتراضية (vgamepad)",
            installed=_has_module("vgamepad"),
            detail="جاهزة" if _has_module("vgamepad") else "غير مثبتة",
            required_for="ذراعا Xbox 360 وPlayStation DS4",
        ),
    ]

    if sys.platform == "win32":
        vb_ok, vb_detail = _check_vigembus_windows()
        items.append(
            ComponentStatus(
                key="vigembus",
                label_ar="تعريف نواة الأذرع (ViGEmBus Driver)",
                installed=vb_ok,
                detail=vb_detail,
                required_for="تعريف الذراعين أمام Windows والألعاب",
            )
        )
    elif sys.platform.startswith("linux"):
        v4_ok, v4_detail = _check_v4l2loopback_linux()
        items.append(
            ComponentStatus(
                key="v4l2loopback",
                label_ar="تعريف الكاميرا الافتراضية (v4l2loopback)",
                installed=v4_ok,
                detail=v4_detail,
                required_for="إظهار كاميرا الهاتف في Zoom/OBS",
            )
        )

    items.extend([
        ComponentStatus(
            key="screen",
            label_ar="مكتبة بث الشاشة (mss + Pillow)",
            installed=_has_module("mss") and _has_module("PIL"),
            detail="جاهزة" if (_has_module("mss") and _has_module("PIL")) else "غير مثبتة",
            required_for="بث شاشة الكمبيوتر إلى الهاتف",
        ),
        ComponentStatus(
            key="vcam",
            label_ar="مكتبة الكاميرا الافتراضية (OpenCV + pyvirtualcam)",
            installed=_has_module("cv2") and _has_module("pyvirtualcam"),
            detail="جاهزة" if (_has_module("cv2") and _has_module("pyvirtualcam")) else "غير مثبتة",
            required_for="تحويل بث الكاميرا إلى Webcam حقيقية",
        ),
    ])
    return items


def _run_cmd(cmd: list[str], log_fn: Callable[[str], None], timeout: int = 240) -> bool:
    try:
        log_fn(f"[INSTALL] تنفيذ: {' '.join(cmd)}")
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        if res.stdout.strip():
            for line in res.stdout.strip().splitlines()[-8:]:
                log_fn(f"  {line}")
        if res.returncode != 0 and res.stderr.strip():
            for line in res.stderr.strip().splitlines()[-6:]:
                log_fn(f"  ! {line}")
        return res.returncode == 0
    except Exception as exc:
        log_fn(f"[INSTALL] تعذر التنفيذ: {exc}")
        return False


def install_python_packages(log_fn: Callable[[str], None], req_path: str | None = None) -> bool:
    log_fn("[DRIVERS] بدء تثبيت حزم Python المطلوبة...")
    _run_cmd([sys.executable, "-m", "pip", "install", "--upgrade", "pip"], log_fn)
    if req_path and os.path.isfile(req_path):
        return _run_cmd([sys.executable, "-m", "pip", "install", "-r", req_path], log_fn, timeout=360)
    pkgs = ["pynput", "mss", "pillow", "numpy", "opencv-python", "pyvirtualcam", "pyperclip"]
    if sys.platform == "win32":
        pkgs.append("vgamepad")
    return _run_cmd([sys.executable, "-m", "pip", "install", *pkgs], log_fn, timeout=360)


def install_system_drivers(log_fn: Callable[[str], None]) -> bool:
    """Runs the bundled OS-specific driver installer in drivers/<os>/ first, then falls back to OS package managers."""
    ok = True
    ddir = _bundled_drivers_dir()
    if sys.platform == "win32":
        ps_script = os.path.join(ddir, "install_drivers.ps1")
        if os.path.isfile(ps_script):
            log_fn(f"[DRIVERS] تشغيل مثبّت تعريفات Windows المحلي: {ps_script}")
            return _run_cmd(["powershell", "-ExecutionPolicy", "Bypass", "-File", ps_script], log_fn, timeout=360)
        if not _has_cmd("winget"):
            log_fn("[DRIVERS] أداة winget غير متوفرة — شغّل INSTALL_WINDOWS.bat أو ثبّت ADB وViGEmBus يدوياً.")
            return False
        if _find_adb_path() is None:
            log_fn("[DRIVERS] تثبيت Android Platform Tools (ADB)...")
            ok = _run_cmd(
                ["winget", "install", "--id", "Google.PlatformTools", "-e", "--accept-source-agreements", "--accept-package-agreements"],
                log_fn,
            ) and ok
        vb_ok, _ = _check_vigembus_windows()
        if not vb_ok:
            log_fn("[DRIVERS] تثبيت تعريف ViGEmBus لذراعي Xbox وPlayStation...")
            ok = _run_cmd(
                ["winget", "install", "--id", "Nefarius.ViGEmBus", "-e", "--accept-source-agreements", "--accept-package-agreements"],
                log_fn,
            ) and ok
    else:
        sh_script = os.path.join(ddir, "install_drivers.sh")
        if os.path.isfile(sh_script):
            log_fn(f"[DRIVERS] تشغيل مثبّت تعريفات {_os_key()} المحلي: {sh_script}")
            return _run_cmd(["bash", sh_script], log_fn, timeout=360)
        if sys.platform.startswith("linux"):
            if _find_adb_path() is None:
                if _has_cmd("apt-get"):
                    log_fn("[DRIVERS] تثبيت android-tools-adb وv4l2loopback (قد يُطلب كلمة مرور sudo)...")
                    ok = _run_cmd(["sudo", "apt-get", "update"], log_fn) and ok
                    ok = _run_cmd(["sudo", "apt-get", "install", "-y", "adb", "v4l2loopback-dkms", "python3-tk", "xdotool"], log_fn) and ok
                elif _has_cmd("dnf"):
                    ok = _run_cmd(["sudo", "dnf", "install", "-y", "android-tools", "python3-tkinter", "xdotool"], log_fn) and ok
                elif _has_cmd("pacman"):
                    ok = _run_cmd(["sudo", "pacman", "-S", "--noconfirm", "android-tools", "tk", "xdotool"], log_fn) and ok
        elif sys.platform == "darwin":
            if _find_adb_path() is None and _has_cmd("brew"):
                log_fn("[DRIVERS] تثبيت android-platform-tools عبر Homebrew...")
                ok = _run_cmd(["brew", "install", "--cask", "android-platform-tools"], log_fn) and ok
    return ok


def open_windows_game_controllers(log_fn: Callable[[str], None]) -> None:
    if sys.platform != "win32":
        log_fn("[INFO] نافذة joy.cpl متوفرة على نظام Windows فقط.")
        return
    try:
        subprocess.Popen(["control", "joy.cpl"])
    except Exception as exc:
        log_fn(f"[INFO] تعذر فتح joy.cpl: {exc}")


def get_adb_executable() -> str:
    return _find_adb_path() or "adb"
