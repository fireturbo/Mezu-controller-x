"""
أداة الفحص والتحميل الصامت للتعريفات (Driver Bootstrapper) المدمجة مع Mezu Controller X:
- تعمل تلقائياً كعملية منفصلة تماماً في الخلفية بمجرد تشغيل برنامج الكمبيوتر (بدون نافذة طرفية).
- تتحقق بسرعة من جميع التعريفات والمكتبات المطلوبة للنظام الحالي:
    * إذا كانت كلها موجودة -> تغلق نفسها فوراً (Exit 0) في أقل من جزء من الثانية بدون أي اتصال بالإنترنت.
    * إذا كان أي منها ناقصاً -> تحمّله من الروابط الرسمية الموثوقة (HTTPS) وتثبّته بصمت في الخلفية ثم تغلق نفسها.
- تستخدم قفل ملف لمنع التشغيل المتكرر وسجلاً محلياً داخل مجلد بيانات التطبيق.
"""

from __future__ import annotations

import json
import os
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
from typing import Dict, List, Optional, Tuple

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from config import get_app_data_dir  # noqa: E402
from driver_manager import (  # noqa: E402
    _check_vigembus_windows,
    _find_adb_path,
    _has_module,
    _os_key,
)

IS_WINDOWS = sys.platform == "win32"
IS_MACOS = sys.platform == "darwin"
IS_LINUX = sys.platform.startswith("linux")

LOCK_FILE = get_app_data_dir() / "driver_bootstrapper.lock"
STATE_FILE = get_app_data_dir() / "driver_bootstrapper_state.json"
LOG_FILE = get_app_data_dir() / "driver_bootstrapper.log"
MAX_LOG_BYTES = 256 * 1024
RETRY_COOLDOWN_SECONDS = 30 * 60  # 30 minutes cooldown after a failed download/offline run
LOCK_STALE_SECONDS = 15 * 60

# Mapping from Python import name -> pip package name
REQUIRED_PYTHON_MODULES: List[Tuple[str, str]] = [
    ("pynput", "pynput>=1.7.6"),
    ("mss", "mss>=9.0.1"),
    ("PIL", "pillow>=10.0.0"),
    ("numpy", "numpy>=1.26.0"),
    ("cv2", "opencv-python>=4.8.0"),
    ("pyvirtualcam", "pyvirtualcam>=0.11.0"),
    ("pyperclip", "pyperclip>=1.8.2"),
    ("pystray", "pystray>=0.19.5"),
]
if IS_WINDOWS:
    REQUIRED_PYTHON_MODULES.append(("vgamepad", "vgamepad>=0.1.0"))


def _log(msg: str) -> None:
    try:
        LOG_FILE.parent.mkdir(parents=True, exist_ok=True)
        if LOG_FILE.exists() and LOG_FILE.stat().st_size > MAX_LOG_BYTES:
            old = LOG_FILE.with_suffix(".log.old")
            if old.exists():
                old.unlink()
            LOG_FILE.rename(old)
        with open(LOG_FILE, "a", encoding="utf-8") as f:
            f.write(f"[{time.strftime('%Y-%m-%d %H:%M:%S')}] {msg}\n")
    except Exception:
        pass


def _subprocess_kwargs() -> dict:
    kw: dict = {
        "capture_output": True,
        "text": True,
    }
    if IS_WINDOWS:
        kw["creationflags"] = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
    return kw


def _pid_is_alive(pid: int) -> bool:
    if pid <= 0:
        return False
    try:
        os.kill(pid, 0)
        return True
    except PermissionError:
        return True
    except OSError:
        return False


def _acquire_lock() -> bool:
    try:
        LOCK_FILE.parent.mkdir(parents=True, exist_ok=True)
        if LOCK_FILE.exists():
            try:
                raw = json.loads(LOCK_FILE.read_text(encoding="utf-8"))
                pid = int(raw.get("pid", 0))
                ts = float(raw.get("ts", 0))
                if (time.time() - ts) < LOCK_STALE_SECONDS and _pid_is_alive(pid):
                    return False
            except Exception:
                pass
        LOCK_FILE.write_text(json.dumps({"pid": os.getpid(), "ts": time.time()}), encoding="utf-8")
        return True
    except Exception:
        return True


def _release_lock() -> None:
    try:
        if LOCK_FILE.exists():
            LOCK_FILE.unlink()
    except Exception:
        pass


def _load_state() -> dict:
    try:
        if STATE_FILE.exists():
            data = json.loads(STATE_FILE.read_text(encoding="utf-8"))
            if isinstance(data, dict):
                return data
    except Exception:
        pass
    return {}


def _save_state(state: dict) -> None:
    try:
        STATE_FILE.parent.mkdir(parents=True, exist_ok=True)
        STATE_FILE.write_text(json.dumps(state, indent=2, ensure_ascii=False), encoding="utf-8")
    except Exception:
        pass


def _load_os_manifest() -> dict:
    manifest_path = SCRIPT_DIR / "drivers" / _os_key() / "drivers_manifest.json"
    try:
        if manifest_path.is_file():
            return json.loads(manifest_path.read_text(encoding="utf-8"))
    except Exception as exc:
        _log(f"تعذر قراءة ملف التعريفات ({manifest_path}): {exc}")
    return {}


def _find_manifest_driver(manifest: dict, driver_id: str) -> Optional[dict]:
    for entry in manifest.get("drivers", []):
        if isinstance(entry, dict) and entry.get("id") == driver_id:
            return entry
    return None


def _is_safe_https_url(url: str) -> bool:
    try:
        parsed = urllib.parse.urlparse(url)
        return parsed.scheme == "https" and bool(parsed.netloc)
    except Exception:
        return False


def _download_https_file(url: str, dest: Path, timeout: int = 120) -> bool:
    if not _is_safe_https_url(url):
        _log(f"تم رفض رابط غير آمن: {url}")
        return False
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "USBHubControl-Bootstrapper/1.1"})
        with urllib.request.urlopen(req, timeout=timeout) as resp, open(dest, "wb") as out:
            shutil.copyfileobj(resp, out, length=64 * 1024)
        return dest.is_file() and dest.stat().st_size > 0
    except (urllib.error.URLError, TimeoutError, OSError) as exc:
        _log(f"تعذر التحميل من {url}: {exc}")
        return False


def _safe_extract_zip(zip_path: Path, target_dir: Path) -> None:
    target_resolved = target_dir.resolve()
    with zipfile.ZipFile(zip_path, "r") as zf:
        for member in zf.infolist():
            dest_path = (target_dir / member.filename).resolve()
            if not str(dest_path).startswith(str(target_resolved) + os.sep) and dest_path != target_resolved:
                raise ValueError(f"Unsafe zip path blocked: {member.filename}")
        zf.extractall(target_dir)


def _drivers_install_root() -> Path:
    os_key = _os_key()
    local_dir = SCRIPT_DIR / "drivers" / os_key
    try:
        local_dir.mkdir(parents=True, exist_ok=True)
        probe = local_dir / ".write_probe"
        probe.write_text("", encoding="utf-8")
        probe.unlink()
        return local_dir
    except Exception:
        fallback = get_app_data_dir() / "drivers" / os_key
        fallback.mkdir(parents=True, exist_ok=True)
        return fallback


def inspect_missing() -> Dict[str, List[str]]:
    missing_drivers: List[str] = []
    if _find_adb_path() is None:
        missing_drivers.append("adb_platform_tools")
    if IS_WINDOWS:
        vb_ok, _ = _check_vigembus_windows()
        if not vb_ok:
            missing_drivers.append("vigembus")

    missing_packages: List[str] = []
    for mod_name, pip_spec in REQUIRED_PYTHON_MODULES:
        if not _has_module(mod_name):
            missing_packages.append(pip_spec)

    return {
        "drivers": missing_drivers,
        "packages": missing_packages,
    }


def _install_adb_platform_tools(manifest: dict) -> bool:
    entry = _find_manifest_driver(manifest, "adb_platform_tools") or {}
    default_urls = {
        "windows": "https://dl.google.com/android/repository/platform-tools-latest-windows.zip",
        "linux": "https://dl.google.com/android/repository/platform-tools-latest-linux.zip",
        "macos": "https://dl.google.com/android/repository/platform-tools-latest-darwin.zip",
    }
    url = entry.get("url") or default_urls.get(_os_key(), "")
    if not url:
        return False

    install_root = _drivers_install_root()
    _log(f"جاري تحميل Android Platform Tools (ADB) من الرابط الرسمي إلى {install_root}...")
    with tempfile.TemporaryDirectory(prefix="usbhub_adb_") as tmp_dir:
        zip_path = Path(tmp_dir) / "platform-tools.zip"
        if not _download_https_file(url, zip_path, timeout=180):
            return False
        try:
            _safe_extract_zip(zip_path, install_root)
        except Exception as exc:
            _log(f"تعذر فك ضغط ADB: {exc}")
            return False

    adb_bin = install_root / "platform-tools" / ("adb.exe" if IS_WINDOWS else "adb")
    if not IS_WINDOWS and adb_bin.is_file():
        try:
            adb_bin.chmod(adb_bin.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
        except Exception:
            pass
    if adb_bin.is_file():
        _log(f"تم تثبيت ADB بنجاح: {adb_bin}")
        return True
    return False


def _install_vigembus_windows(manifest: dict) -> bool:
    if not IS_WINDOWS:
        return True

    # Prefer silent winget when available
    winget = shutil.which("winget")
    if winget:
        _log("جاري تثبيت ViGEmBus بصمت عبر winget...")
        try:
            res = subprocess.run(
                [
                    winget, "install", "--id", "Nefarius.ViGEmBus",
                    "-e", "--silent", "--disable-interactivity",
                    "--accept-source-agreements", "--accept-package-agreements",
                ],
                timeout=300,
                **_subprocess_kwargs(),
            )
            if res.returncode == 0 or _check_vigembus_windows()[0]:
                _log("تم تثبيت تعريف ViGEmBus بنجاح ✓")
                return True
            _log(f"فشل winget (code={res.returncode}) — جاري تجربة المثبّت الرسمي مباشرة...")
        except Exception as exc:
            _log(f"تعذر تشغيل winget: {exc}")

    # Direct official HTTPS release fallback
    entry = _find_manifest_driver(manifest, "vigembus") or {}
    url = entry.get("url") or "https://github.com/nefarius/ViGEmBus/releases/download/v1.22.0/ViGEmBus_1.22.0_x64_x86_arm64.exe"
    _log(f"جاري تحميل مثبّت ViGEmBus الرسمي: {url}")
    with tempfile.TemporaryDirectory(prefix="usbhub_vigem_") as tmp_dir:
        exe_path = Path(tmp_dir) / "ViGEmBus_Setup.exe"
        if not _download_https_file(url, exe_path, timeout=180):
            return False
        try:
            res = subprocess.run(
                [str(exe_path), "/quiet", "/norestart"],
                timeout=240,
                **_subprocess_kwargs(),
            )
            ok = res.returncode == 0 or _check_vigembus_windows()[0]
            if ok:
                _log("تم تثبيت تعريف ViGEmBus بنجاح ✓")
            else:
                _log(f"تعذر إكمال تثبيت ViGEmBus بصمت (code={res.returncode}) — قد يتطلب صلاحية مسؤول.")
            return ok
        except Exception as exc:
            _log(f"تعذر تشغيل مثبّت ViGEmBus: {exc}")
            return False


def _install_python_packages(packages: List[str]) -> bool:
    if not packages:
        return True
    _log(f"جاري تثبيت حزم Python الناقصة بصمت: {', '.join(packages)}")
    cmd = [sys.executable, "-m", "pip", "install", "--quiet", "--disable-pip-version-check", *packages]
    try:
        res = subprocess.run(cmd, timeout=420, **_subprocess_kwargs())
        if res.returncode == 0:
            _log("تم تثبيت جميع حزم Python الناقصة بنجاح ✓")
            return True
        if IS_LINUX:
            # Handle PEP 668 externally-managed Python environments cleanly
            cmd_bsp = [
                sys.executable, "-m", "pip", "install",
                "--quiet", "--disable-pip-version-check", "--break-system-packages", *packages,
            ]
            res2 = subprocess.run(cmd_bsp, timeout=420, **_subprocess_kwargs())
            if res2.returncode == 0:
                _log("تم تثبيت جميع حزم Python الناقصة (--break-system-packages) بنجاح ✓")
                return True
        _log(f"فشل pip install: {(res.stderr or res.stdout).strip()[:400]}")
        return False
    except Exception as exc:
        _log(f"تعذر تشغيل pip: {exc}")
        return False


def spawn_background_bootstrapper(force: bool = False) -> bool:
    """
    Launches driver_bootstrapper.py as a completely detached silent background process.
    Returns True if spawned successfully.
    """
    script = SCRIPT_DIR / "driver_bootstrapper.py"
    if not script.is_file():
        return False

    # Prefer pythonw.exe on Windows so zero console window flashes on startup
    exe = sys.executable
    if IS_WINDOWS:
        pw = Path(sys.executable).with_name("pythonw.exe")
        if pw.exists():
            exe = str(pw)

    cmd = [exe, str(script)]
    if force:
        cmd.append("--force")

    kwargs: dict = {
        "stdin": subprocess.DEVNULL,
        "stdout": subprocess.DEVNULL,
        "stderr": subprocess.DEVNULL,
        "close_fds": True,
    }
    if IS_WINDOWS:
        kwargs["creationflags"] = (
            getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
            | getattr(subprocess, "DETACHED_PROCESS", 0x00000008)
            | getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x00000200)
        )
    else:
        kwargs["start_new_session"] = True

    try:
        subprocess.Popen(cmd, **kwargs)
        return True
    except Exception:
        return False


def run_bootstrap(force: bool = False) -> int:
    # Fast-exit path: check immediately before locking or touching the network
    missing = inspect_missing()
    if not missing["drivers"] and not missing["packages"]:
        return 0

    if not _acquire_lock():
        return 0

    try:
        state = _load_state()
        now = time.time()
        last_fail = float(state.get("last_failed_attempt", 0.0))
        if not force and last_fail > 0.0 and (now - last_fail) < RETRY_COOLDOWN_SECONDS:
            return 0

        _log(f"بدء الفحص والتحميل الصامت للتعريفات الناقصة: {missing}")
        manifest = _load_os_manifest()
        all_ok = True

        if "adb_platform_tools" in missing["drivers"]:
            if not _install_adb_platform_tools(manifest):
                all_ok = False

        if "vigembus" in missing["drivers"]:
            if not _install_vigembus_windows(manifest):
                all_ok = False

        if missing["packages"]:
            if not _install_python_packages(missing["packages"]):
                all_ok = False

        if IS_LINUX:
            if not os.access("/dev/uinput", os.W_OK):
                _log("ملاحظة Linux: لتفعيل فأرة USB الحقيقية بالنواة، ثبّت قاعدة /etc/udev/rules.d/99-usb-hub-control.rules بصلاحية sudo مرة واحدة.")

        remaining = inspect_missing()
        if all_ok and not remaining["drivers"] and not remaining["packages"]:
            state["last_ok"] = time.time()
            state["last_failed_attempt"] = 0.0
            state["last_missing"] = []
            _save_state(state)
            _log("اكتمل تثبيت جميع التعريفات والمكتبات بنجاح — سيتم إغلاق الأداة الآن ✓")
            return 0

        state["last_failed_attempt"] = time.time()
        state["last_missing"] = remaining
        _save_state(state)
        _log(f"تعذر إكمال بعض المكونات (سيتم إعادة المحاولة لاحقاً): {remaining}")
        return 1
    finally:
        _release_lock()


if __name__ == "__main__":
    if "--check-only" in sys.argv:
        res = inspect_missing()
        print(json.dumps(res, ensure_ascii=False))
        sys.exit(0 if (not res["drivers"] and not res["packages"]) else 2)
    sys.exit(run_bootstrap(force="--force" in sys.argv))
