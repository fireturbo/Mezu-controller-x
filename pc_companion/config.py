"""
إعدادات Mezu Controller X للكمبيوتر — حفظ وتحميل إعدادات كل جهاز في ملف JSON محلي.
"""

from __future__ import annotations

import json
import os
import sys
from dataclasses import asdict, dataclass, field
from pathlib import Path


def get_app_data_dir() -> Path:
    if sys.platform == "win32":
        base = os.environ.get("LOCALAPPDATA") or os.path.expanduser("~")
        path = Path(base) / "USBHubControl"
    else:
        path = Path.home() / ".local" / "share" / "usb-hub-control"
    path.mkdir(parents=True, exist_ok=True)
    return path


CONFIG_FILE = get_app_data_dir() / "settings.json"


@dataclass
class GeneralSettings:
    auto_detect_phone: bool = True
    connect_any_installed_phone: bool = True
    auto_launch_phone_app: bool = True
    auto_connect_on_detect: bool = True
    run_in_background: bool = True
    start_minimized: bool = False
    auto_bootstrap_drivers: bool = True
    auto_check_updates: bool = True
    auto_install_updates: bool = True
    update_owner: str = "fireturbo"
    update_repo: str = "Mezu-controller-x"
    last_notified_update: str = ""
    auto_start_display: bool = False
    auto_start_vcam: bool = False
    preferred_serial: str = ""
    phone_package: str = "com.mezutec.usbhub"
    phone_activity: str = "com.example.MainActivity"


@dataclass
class MouseSettings:
    enabled: bool = True
    sensitivity: float = 1.0
    scroll_speed: float = 1.0
    natural_scroll: bool = False
    invert_x: bool = False
    invert_y: bool = False
    swap_buttons: bool = False
    cursor_mode: str = "native_only"  # "native_only" | "auto" | "always" | "off"
    enable_mouse_keys_keepalive: bool = True
    overlay_size: float = 1.15
    overlay_color: str = "#00D4FF"
    overlay_click_ring: bool = True
    prefer_raw_sendinput_windows: bool = True


@dataclass
class KeyboardSettings:
    enabled: bool = True
    clipboard_fallback_unicode: bool = True
    restore_clipboard_after_paste: bool = True


@dataclass
class GamepadSettings:
    enabled: bool = True
    auto_register: bool = True
    deadzone: float = 0.06
    stick_sensitivity: float = 1.0
    trigger_sensitivity: float = 1.0
    invert_y: bool = False
    rumble_enabled: bool = True
    rumble_intensity: float = 1.0
    touchpad_moves_cursor: bool = True


@dataclass
class DisplaySettings:
    monitor_index: int = 1
    width: int = 1280
    height: int = 720
    fps: int = 30
    quality: int = 65
    touch_enabled: bool = True


@dataclass
class WebcamSettings:
    mirror_horizontal: bool = False
    flip_vertical: bool = False
    fps: int = 30


@dataclass
class FileBridgeSettings:
    enabled: bool = True
    port: int = 28904
    max_upload_mb: int = 2048
    allow_overwrite: bool = False


@dataclass
class AppConfig:
    general: GeneralSettings = field(default_factory=GeneralSettings)
    mouse: MouseSettings = field(default_factory=MouseSettings)
    keyboard: KeyboardSettings = field(default_factory=KeyboardSettings)
    playstation: GamepadSettings = field(default_factory=GamepadSettings)
    xbox: GamepadSettings = field(default_factory=GamepadSettings)
    display: DisplaySettings = field(default_factory=DisplaySettings)
    webcam: WebcamSettings = field(default_factory=WebcamSettings)
    file_bridge: FileBridgeSettings = field(default_factory=FileBridgeSettings)

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict) -> "AppConfig":
        def load_dc(dc_cls, section: str):
            raw = data.get(section, {})
            if not isinstance(raw, dict):
                return dc_cls()
            valid = {k: v for k, v in raw.items() if k in dc_cls.__dataclass_fields__}
            return dc_cls(**valid)

        return cls(
            general=load_dc(GeneralSettings, "general"),
            mouse=load_dc(MouseSettings, "mouse"),
            keyboard=load_dc(KeyboardSettings, "keyboard"),
            playstation=load_dc(GamepadSettings, "playstation"),
            xbox=load_dc(GamepadSettings, "xbox"),
            display=load_dc(DisplaySettings, "display"),
            webcam=load_dc(WebcamSettings, "webcam"),
            file_bridge=load_dc(FileBridgeSettings, "file_bridge"),
        )


def load_config(path: Path = CONFIG_FILE) -> AppConfig:
    try:
        if path.exists():
            data = json.loads(path.read_text(encoding="utf-8"))
            if isinstance(data, dict):
                return AppConfig.from_dict(data)
    except Exception:
        pass
    return AppConfig()


def save_config(cfg: AppConfig, path: Path = CONFIG_FILE) -> None:
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(cfg.to_dict(), indent=2, ensure_ascii=False), encoding="utf-8")
    except Exception:
        pass
