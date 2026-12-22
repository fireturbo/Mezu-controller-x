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

from driver_manager import get_adb_executable

USB_PORTS = (28900, 28901, 28902, 28903)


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
    return ok_all


def is_phone_app_installed(serial: str, package_name: str) -> bool:
    adb = get_adb_executable()
    try:
        res = subprocess.run(
            [adb, "-s", serial, "shell", "pm", "list", "packages", package_name],
            capture_output=True,
            text=True,
            timeout=8,
        )
        return f"package:{package_name}" in res.stdout
    except Exception:
        return False


def request_launch_phone_app(
    serial: str,
    package_name: str,
    activity_name: str,
    log_fn: Callable[[str], None],
) -> bool:
    """Requests the phone to open the USB Hub Control app and bring it to foreground."""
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
            log_fn(f"[PHONE] تم إرسال طلب الاتصال وفتح تطبيق «محول USB» على الهاتف ({serial}) ✓")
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
    """Background daemon that auto-detects plugged Android phones over USB and initiates connection."""

    def __init__(
        self,
        get_settings_fn: Callable,
        log_fn: Callable[[str], None],
        on_devices_changed: Callable[[List[AdbDevice]], None],
        on_phone_ready: Callable[[AdbDevice], None],
    ):
        self.get_settings = get_settings_fn
        self.log = log_fn
        self.on_devices_changed = on_devices_changed
        self.on_phone_ready = on_phone_ready
        self._running = False
        self._thread: Optional[threading.Thread] = None
        self._last_snapshot: str = ""
        self._handled_serials: set[str] = set()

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
        else:
            self._handled_serials.clear()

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
                    self._handled_serials.intersection_update(active_serials)

                    for dev in devices:
                        if dev.state == "unauthorized":
                            self.log(f"[USB] تم اكتشاف {dev.model} — يرجى الموافقة على نافذة تصحيح أخطاء USB على شاشة الهاتف.")
                        elif dev.state == "device" and dev.serial not in self._handled_serials:
                            if cfg.preferred_serial and dev.serial != cfg.preferred_serial and len(devices) > 1:
                                continue
                            self._handled_serials.add(dev.serial)
                            self.log(f"[USB] تم التعرف على هاتف متصل بالكابل: {dev.model} ({dev.serial})")
                            self.on_phone_ready(dev)
            time.sleep(2.0)
