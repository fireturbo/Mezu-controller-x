"""
مراقب أجهزة الهاتف عبر USB (ADB) — يتعرف تلقائياً على الموبايل الموصّل بالكابل،
يفتح أنفاق الاتصال (28900..28903)، ويتحقق من وجود تطبيق محول USB ويطلب فتحه والاتصال به.
"""

from __future__ import annotations

import re
import subprocess
import threading
import time
from dataclasses import dataclass
from typing import Callable, List, Optional

import json
import urllib.request

from driver_manager import get_adb_executable

USB_PORTS = (28900, 28901, 28902, 28903)
FILE_BRIDGE_PORT = 28904


@dataclass
class AdbDevice:
    serial: str
    state: str  # device, unauthorized, offline
    model: str = "Android"
    transport_id: str = ""

    @property
    def display_label(self) -> str:
        status_ar = {
            "device": "جاهز ✓",
            "unauthorized": "بانتظار السماح على الهاتف!",
            "offline": "غير مستجيب",
        }.get(self.state, self.state)
        return f"{self.model} ({self.serial}) — {status_ar}"


def list_adb_devices() -> List[AdbDevice]:
    adb = get_adb_executable()
    try:
        res = subprocess.run(
            [adb, "devices", "-l"],
            capture_output=True,
            text=True,
            timeout=6,
        )
    except Exception:
        return []

    devices: List[AdbDevice] = []
    for line in res.stdout.splitlines()[1:]:
        line = line.strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) < 2:
            continue
        serial, state = parts[0], parts[1]
        model_match = re.search(r"model:(\S+)", line)
        tid_match = re.search(r"transport_id:(\S+)", line)
        model = model_match.group(1).replace("_", " ") if model_match else "Android Phone"
        tid = tid_match.group(1) if tid_match else ""
        devices.append(AdbDevice(serial=serial, state=state, model=model, transport_id=tid))
    return devices


def forward_ports_for_device(serial: str, log_fn: Callable[[str], None]) -> bool:
    adb = get_adb_executable()
    ok_all = True
    for port in USB_PORTS:
        try:
            cmd = [adb, "-s", serial, "forward", f"tcp:{port}", f"tcp:{port}"] if serial else [adb, "forward", f"tcp:{port}", f"tcp:{port}"]
            res = subprocess.run(cmd, capture_output=True, text=True, timeout=8)
            if res.returncode != 0:
                ok_all = False
                err = (res.stderr or res.stdout).strip()
                log_fn(f"[ADB] تعذر فتح المنفذ {port}: {err}")
        except FileNotFoundError:
            log_fn("[ADB] أمر adb غير متوفر — ثبّت تعريفات ADB من تبويب «التعريفات والتثبيت».")
            return False
        except Exception as exc:
            ok_all = False
            log_fn(f"[ADB] خطأ منفذ {port}: {exc}")
    if ok_all:
        log_fn(f"[ADB] تم فتح أنفاق USB للجهاز ({serial or 'الافتراضي'}) على المنافذ 28900..28903.")
    # Reverse tunnel routes Android's 127.0.0.1:28904 -> PC's 127.0.0.1:28904
    rev_ok = reverse_file_bridge_port(serial, log_fn, port=FILE_BRIDGE_PORT)
    return ok_all and rev_ok


def reverse_file_bridge_port(
    serial: str,
    log_fn: Callable[[str], None],
    port: int = FILE_BRIDGE_PORT,
) -> bool:
    """
    Creates `adb reverse tcp:<port> tcp:<port>` so the Android phone can reach
    the PC Companion File & Media Bridge listening on 127.0.0.1:<port>.
    """
    adb = get_adb_executable()
    try:
        cmd = (
            [adb, "-s", serial, "reverse", f"tcp:{port}", f"tcp:{port}"]
            if serial
            else [adb, "reverse", f"tcp:{port}", f"tcp:{port}"]
        )
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=8)
        if res.returncode == 0:
            log_fn(f"[ADB] تم تفعيل نفق الملفات العكسي (adb reverse tcp:{port} tcp:{port}) للجهاز ({serial or 'الافتراضي'}) ✓")
            return True
        err = (res.stderr or res.stdout).strip()
        log_fn(f"[ADB] تعذر تفعيل نفق الملفات العكسي ({port}): {err}")
        return False
    except FileNotFoundError:
        log_fn("[ADB] أمر adb غير متوفر — تعذر تفعيل نفق الملفات.")
        return False
    except Exception as exc:
        log_fn(f"[ADB] خطأ نفق الملفات ({port}): {exc}")
        return False


def check_file_bridge_health(port: int = FILE_BRIDGE_PORT, timeout: float = 1.5) -> bool:
    """Checks the local File & Media Bridge health endpoint on 127.0.0.1."""
    url = f"http://127.0.0.1:{int(port)}/api/v1/health"
    try:
        with urllib.request.urlopen(url, timeout=timeout) as resp:
            if resp.status != 200:
                return False
            data = json.loads(resp.read().decode("utf-8", errors="replace"))
            return bool(data.get("ok"))
    except Exception:
        return False


def is_phone_app_installed(serial: str, package_name: str) -> bool:
    adb = get_adb_executable()
    try:
        res = subprocess.run(
            [adb, "-s", serial, "shell", "pm", "path", package_name],
            capture_output=True,
            text=True,
            timeout=8,
        )
        if "package:" in (res.stdout or ""):
            return True
    except Exception:
        pass
    try:
        res2 = subprocess.run(
            [adb, "-s", serial, "shell", "pm", "list", "packages", package_name],
            capture_output=True,
            text=True,
            timeout=8,
        )
        return f"package:{package_name}" in (res2.stdout or "")
    except Exception:
        return False


def request_launch_phone_app(
    serial: str,
    package_name: str,
    activity_name: str,
    log_fn: Callable[[str], None],
) -> bool:
    """Requests the phone to open the Mezu Controller X app and bring it to foreground."""
    adb = get_adb_executable()
    try:
        if not is_phone_app_installed(serial, package_name):
            log_fn(f"[PHONE] التطبيق ({package_name}) غير مثبت على الهاتف {serial}. ثبّت APK على الهاتف أولاً.")
            return False
        component = f"{package_name}/{activity_name}"
        res = subprocess.run(
            [adb, "-s", serial, "shell", "am", "start", "-n", component],
            capture_output=True,
            text=True,
            timeout=8,
        )
        if res.returncode == 0:
            log_fn(f"[PHONE] تم إرسال طلب الاتصال وفتح تطبيق «Mezu Controller X» على الهاتف ({serial}) ✓")
            return True
        # Fallback monkey launch
        res2 = subprocess.run(
            [adb, "-s", serial, "shell", "monkey", "-p", package_name, "-c", "android.intent.category.LAUNCHER", "1"],
            capture_output=True,
            text=True,
            timeout=8,
        )
        if res2.returncode == 0:
            log_fn(f"[PHONE] تم تشغيل التطبيق على الهاتف ({serial}) ✓")
            return True
        log_fn(f"[PHONE] تعذر تشغيل التطبيق على الهاتف: {res.stderr.strip() or res2.stderr.strip()}")
        return False
    except Exception as exc:
        log_fn(f"[PHONE] خطأ عند طلب الاتصال بالهاتف: {exc}")
        return False


class PhoneUsbWatcher:
    """Background daemon that auto-detects ANY plugged Android phone with the app installed and connects it."""

    def __init__(
        self,
        get_settings_fn: Callable,
        log_fn: Callable[[str], None],
        on_devices_changed: Callable[[List[AdbDevice]], None],
        on_phone_ready: Callable[[AdbDevice], None],
        on_phone_disconnected: Optional[Callable[[str], None]] = None,
    ):
        self.get_settings = get_settings_fn
        self.log = log_fn
        self.on_devices_changed = on_devices_changed
        self.on_phone_ready = on_phone_ready
        self.on_phone_disconnected = on_phone_disconnected
        self._running = False
        self._thread: Optional[threading.Thread] = None
        self._last_snapshot: str = ""
        self._handled_serials: set[str] = set()
        self._no_app_checked_at: dict[str, float] = {}
        self._unauthorized_logged: set[str] = set()

    def start(self) -> None:
        if self._running:
            return
        self._running = True
        self._thread = threading.Thread(target=self._loop, daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._running = False

    def reset_handled(self, serial: str = "") -> None:
        if serial:
            self._handled_serials.discard(serial)
            self._no_app_checked_at.pop(serial, None)
        else:
            self._handled_serials.clear()
            self._no_app_checked_at.clear()

    def _loop(self) -> None:
        while self._running:
            cfg = self.get_settings()
            if cfg.auto_detect_phone:
                devices = list_adb_devices()
                sig = "|".join(f"{d.serial}:{d.state}" for d in devices)
                if sig != self._last_snapshot:
                    self._last_snapshot = sig
                    self.on_devices_changed(devices)

                active_serials = {d.serial for d in devices if d.state == "device"}
                disconnected = self._handled_serials - active_serials
                for gone in disconnected:
                    self._handled_serials.discard(gone)
                    self.log(f"[USB] تم فصل الهاتف ({gone}) — بانتظار توصيل أي هاتف...")
                    if self.on_phone_disconnected is not None:
                        self.on_phone_disconnected(gone)

                present_all = {d.serial for d in devices}
                self._no_app_checked_at = {
                    s: t for s, t in self._no_app_checked_at.items() if s in present_all
                }
                self._unauthorized_logged.intersection_update(present_all)

                connect_any = bool(getattr(cfg, "connect_any_installed_phone", True))
                now = time.monotonic()

                for dev in devices:
                    if dev.state == "unauthorized":
                        if dev.serial not in self._unauthorized_logged:
                            self._unauthorized_logged.add(dev.serial)
                            self.log(
                                f"[USB] تم اكتشاف {dev.model} ({dev.serial}) — يرجى الموافقة على نافذة تصحيح أخطاء USB على شاشة الهاتف."
                            )
                        continue
                    if dev.state != "device" or dev.serial in self._handled_serials:
                        continue
                    if not connect_any and cfg.preferred_serial and dev.serial != cfg.preferred_serial:
                        continue

                    last_check = self._no_app_checked_at.get(dev.serial, 0.0)
                    if last_check > 0.0 and (now - last_check) < 15.0:
                        continue

                    if not is_phone_app_installed(dev.serial, cfg.phone_package):
                        if last_check == 0.0:
                            self.log(
                                f"[USB] تم اكتشاف {dev.model} ({dev.serial}) لكن تطبيق ({cfg.phone_package}) غير مثبّت عليه."
                            )
                        self._no_app_checked_at[dev.serial] = now
                        continue

                    self._no_app_checked_at.pop(dev.serial, None)
                    self._handled_serials.add(dev.serial)
                    self.log(
                        f"[USB] تم التعرف تلقائياً على هاتف مثبّت عليه التطبيق: {dev.model} ({dev.serial}) ✓"
                    )
                    self.on_phone_ready(dev)
            time.sleep(2.0)
