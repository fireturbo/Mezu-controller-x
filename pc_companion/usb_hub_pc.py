"""
Mezu Controller X — برنامج الكمبيوتر المتكامل (Windows / Linux / macOS)
واجهة حديثة متعددة التبويبات:
  1. الرئيسية والاتصال: اكتشاف الهاتف تلقائياً عبر USB، طلب فتح التطبيق، والتحكم بجميع الأوضاع
  2. التعريفات والتثبيت: فحص وتثبيت تلقائي لـ ADB وتعريف ViGEmBus وحزم Python
  3. الماوس والكيبورد: ضبط الحساسية، التمرير، عكس المحاور، التبديل، واللصق العربي الذكي
  4. الأذرع (PS4 / Xbox): ضبط المنطقة الميتة، الحساسية، الاهتزاز، تسجيل/فصل الذراعين واختبار الاهتزاز
  5. الشاشة والكاميرا: اختيار الشاشة، الدقة، FPS، الجودة، اللمس، وانعكاس الكاميرا الافتراضية
  6. السجل: سجل تشخيصي واضح
"""

from __future__ import annotations

import os
import queue
import sys
import threading
import time
import webbrowser
from pathlib import Path
from typing import List

from adb_watcher import (
    AdbDevice,
    PhoneUsbWatcher,
    check_file_bridge_health,
    forward_ports_for_device,
    list_adb_devices,
    request_launch_phone_app,
    reverse_file_bridge_port,
)
from background_helper import SystemTrayController, is_autostart_enabled, set_autostart_enabled
from config import CONFIG_FILE, AppConfig, load_config, save_config
from cursor_rescue import CursorRescueCoordinator
from driver_bootstrapper import LOG_FILE as BOOTSTRAP_LOG_FILE, spawn_background_bootstrapper
from driver_manager import (
    inspect_all_components,
    install_python_packages,
    install_system_drivers,
    open_windows_game_controllers,
)
from devices import WEBCAM_PORT, UsbHubPcEngine, list_monitors
from file_bridge_server import DEFAULT_HOST as FILE_BRIDGE_HOST, DEFAULT_PORT as FILE_BRIDGE_PORT, FileBridgeServer
from pc_updater import (
    APP_NAME,
    APP_VERSION,
    UpdateInfo,
    check_for_update,
    download_update_file,
    install_update_package,
    open_update_download,
    restart_current_app,
)
from virtual_display import get_secondary_display_status

try:
    import tkinter as tk
    from tkinter import ttk, scrolledtext, messagebox
    HAS_TK = True
except Exception:
    HAS_TK = False

# Theme palette matching the Android app
BG_DARK = "#0B0E14"
BG_CARD = "#131822"
BG_ELEV = "#1A2230"
ACCENT_CYAN = "#00D4FF"
ACCENT_GREEN = "#10E88A"
ACCENT_AMBER = "#F59E0B"
ACCENT_RED = "#F43F5E"
TEXT_MAIN = "#F0F4FA"
TEXT_DIM = "#9AA8BF"


class UsbHubDesktopApp:
    def __init__(self, root: tk.Tk, start_in_background: bool = False):
        self.root = root
        self.root.title(f"{APP_NAME} — مركز التحكم بالكمبيوتر (v{APP_VERSION})")
        self.root.geometry("920x680")
        self.root.minsize(820, 600)
        self.root.configure(bg=BG_DARK)
        self._apply_window_icon()

        self.cfg: AppConfig = load_config()
        self.log_q: queue.Queue[str] = queue.Queue()
        self.detected_devices: List[AdbDevice] = []
        self.selected_serial = tk.StringVar(value=self.cfg.general.preferred_serial)

        self.status_vars = {
            "PHONE": tk.StringVar(value="بانتظار كابل USB"),
            "HID": tk.StringVar(value="متوقف"),
            "DISPLAY": tk.StringVar(value="متوقف"),
            "VCAM": tk.StringVar(value="متوقف"),
            "FILES": tk.StringVar(value="متوقف"),
        }

        self.v_phys_mouse = tk.StringVar(value="ماوس فعلي: جاري الفحص")
        self.v_rescue_state = tk.StringVar(value="الإنقاذ: جاهز تلقائياً")

        self.cursor_rescue: CursorRescueCoordinator | None = None
        self.engine = UsbHubPcEngine(
            lambda: self.cfg,
            self.enqueue_log,
            self.set_status,
            on_mouse_buttons_fn=lambda mask: self.cursor_rescue.set_button_state(mask) if self.cursor_rescue else None,
        )
        self.cursor_rescue = CursorRescueCoordinator(
            get_mouse_cfg=lambda: self.cfg.mouse,
            get_pos_fn=self.engine.injector.get_cursor_pos,
            log_fn=self.enqueue_log,
            on_status_changed=self._on_cursor_status,
            root=self.root,
        )
        self.watcher = PhoneUsbWatcher(
            get_settings_fn=lambda: self.cfg.general,
            log_fn=self.enqueue_log,
            on_devices_changed=lambda devs: self.root.after(0, lambda: self._update_devices_ui(devs)),
            on_phone_ready=self._on_phone_auto_detected,
            on_phone_disconnected=lambda _s: self.engine.restart_hid_connection() if self.cfg.general.auto_connect_on_detect else None,
        )
        self.tray = SystemTrayController(
            on_open=lambda: self.root.after(0, self.show_window),
            on_scan=self.action_scan_devices,
            on_quit=lambda: self.root.after(0, self.quit_app),
            log_fn=self.enqueue_log,
            on_check_updates=lambda: self.root.after(0, lambda: self.action_check_updates(manual=True)),
        )
        self._quitting = False
        self._latest_update_info: UpdateInfo | None = None
        self._checking_updates = False
        self._installing_update = False
        self._downloaded_update_path: Path | None = None

        self._setup_styles()
        self._build_layout()
        self._pump_logs()
        self.refresh_drivers_view()

        self.file_bridge = FileBridgeServer(
            host=FILE_BRIDGE_HOST,
            port=self.cfg.file_bridge.port or FILE_BRIDGE_PORT,
            max_upload_bytes=max(1, int(self.cfg.file_bridge.max_upload_mb)) * 1024 * 1024,
            log_fn=self.enqueue_log,
        )

        self.cursor_rescue.start()
        self.watcher.start()
        self.tray.start()
        if self.cfg.general.auto_connect_on_detect:
            self.engine.start_hid()
        if self.cfg.file_bridge.enabled:
            self._start_file_bridge()

        if self.cfg.general.auto_bootstrap_drivers:
            if spawn_background_bootstrapper():
                self.enqueue_log("[DRIVERS] تم تشغيل أداة الفحص والتحميل الصامت للتعريفات في الخلفية (تغلق تلقائياً إذا كانت مكتملة).")

        if self.cfg.general.auto_check_updates:
            self.root.after(1500, lambda: self.action_check_updates(manual=False))

        self.root.protocol("WM_DELETE_WINDOW", self._on_close)
        self.enqueue_log(f"تم تشغيل برنامج «{APP_NAME}» (v{APP_VERSION}). وصّل أي هاتف مثبّت عليه التطبيق بكابل USB.")
        self.enqueue_log(self.engine.injector.active_mouse_backend_label())
        if start_in_background or self.cfg.general.start_minimized:
            self.hide_to_background()

    def _apply_window_icon(self):
        base = Path(__file__).resolve().parent
        ico_path = base / "app_icon.ico"
        png_path = base / "app_icon.png"
        if sys.platform == "win32" and ico_path.is_file():
            try:
                self.root.iconbitmap(default=str(ico_path))
            except Exception:
                pass
        if png_path.is_file():
            try:
                img = tk.PhotoImage(file=str(png_path))
                self._window_icon_ref = img
                self.root.iconphoto(True, img)
            except Exception:
                pass

    def _setup_styles(self):
        style = ttk.Style()
        try:
            style.theme_use("clam")
        except Exception:
            pass
        style.configure("TNotebook", background=BG_DARK, borderwidth=0)
        style.configure("TNotebook.Tab", background=BG_CARD, foreground=TEXT_DIM, padding=(14, 8), font=("Segoe UI", 10, "bold"))
        style.map("TNotebook.Tab", background=[("selected", BG_ELEV)], foreground=[("selected", ACCENT_CYAN)])
        style.configure("TFrame", background=BG_DARK)
        style.configure("Card.TFrame", background=BG_CARD)

    def enqueue_log(self, msg: str):
        self.log_q.put(f"[{time.strftime('%H:%M:%S')}] {msg}\n")

    def set_status(self, key: str, val: str):
        self.root.after(0, lambda: self.status_vars[key].set(val))

    def _on_cursor_status(self, phys_label: str, rescue_label: str):
        def apply():
            self.v_phys_mouse.set(phys_label)
            self.v_rescue_state.set(rescue_label)
        try:
            self.root.after(0, apply)
        except Exception:
            pass

    def _btn(self, parent, text, bg, fg, cmd, width=None):
        kw = {"width": width} if width else {}
        return tk.Button(
            parent,
            text=text,
            bg=bg,
            fg=fg,
            activebackground=bg,
            activeforeground=fg,
            relief="flat",
            padx=12,
            pady=8,
            cursor="hand2",
            font=("Segoe UI", 9, "bold"),
            command=cmd,
            **kw,
        )

    def _card(self, parent, title: str):
        frame = tk.Frame(parent, bg=BG_CARD, padx=16, pady=12, highlightbackground="#253044", highlightthickness=1)
        frame.pack(fill="x", padx=14, pady=(10, 0))
        tk.Label(frame, text=title, bg=BG_CARD, fg=ACCENT_CYAN, font=("Segoe UI", 11, "bold")).pack(anchor="e", pady=(0, 8))
        return frame

    def _build_layout(self):
        # Clean static header (no jittering/moving numbers)
        header = tk.Frame(self.root, bg=BG_CARD, padx=18, pady=14, highlightbackground="#253044", highlightthickness=1)
        header.pack(fill="x")

        header_left = tk.Frame(header, bg=BG_CARD)
        header_left.pack(side="left", anchor="w")
        self.update_btn = self._btn(
            header_left,
            f"التحديثات (v{APP_VERSION})",
            BG_ELEV,
            ACCENT_CYAN,
            self.action_open_or_check_updates,
        )
        self.update_btn.pack(side="left", padx=(0, 6))

        header_right = tk.Frame(header, bg=BG_CARD)
        header_right.pack(side="right", fill="x", expand=True)
        tk.Label(header_right, text=f"{APP_NAME} — مركز التحكم بالكمبيوتر", bg=BG_CARD, fg=TEXT_MAIN, font=("Segoe UI", 15, "bold")).pack(anchor="e")
        tk.Label(
            header_right,
            text="تثبيت تلقائي للتعريفات • اكتشاف الهاتف وطلب الاتصال • تحكم فعلي بالماوس والكيبورد والأذرع والشاشة والكاميرا",
            bg=BG_CARD,
            fg=TEXT_DIM,
            font=("Segoe UI", 9),
        ).pack(anchor="e", pady=(2, 0))

        self.nb = ttk.Notebook(self.root)
        self.nb.pack(fill="both", expand=True, padx=10, pady=10)

        self.tab_home = ttk.Frame(self.nb)
        self.tab_drivers = ttk.Frame(self.nb)
        self.tab_mk = ttk.Frame(self.nb)
        self.tab_pads = ttk.Frame(self.nb)
        self.tab_media = ttk.Frame(self.nb)
        self.tab_log = ttk.Frame(self.nb)

        self.nb.add(self.tab_home, text="الرئيسية والاتصال")
        self.nb.add(self.tab_drivers, text="التعريفات والتثبيت")
        self.nb.add(self.tab_mk, text="الماوس والكيبورد")
        self.nb.add(self.tab_pads, text="الأذرع (PS4 / Xbox)")
        self.nb.add(self.tab_media, text="الشاشة والكاميرا")
        self.nb.add(self.tab_log, text="السجل")

        self._build_home_tab()
        self._build_drivers_tab()
        self._build_mk_tab()
        self._build_pads_tab()
        self._build_media_tab()
        self._build_log_tab()

    # -------------------- TAB 1: HOME & CONNECTION --------------------
    def _build_home_tab(self):
        # Status strip
        stat = tk.Frame(self.tab_home, bg=BG_DARK)
        stat.pack(fill="x", padx=14, pady=(12, 0))
        for title, key, color in [
            ("الهاتف (USB)", "PHONE", ACCENT_GREEN),
            ("التحكم HID", "HID", ACCENT_CYAN),
            ("بث الشاشة", "DISPLAY", ACCENT_AMBER),
            ("الكاميرا الافتراضية", "VCAM", ACCENT_RED),
            ("جسر الملفات", "FILES", "#6EA8B8"),
        ]:
            box = tk.Frame(stat, bg=BG_CARD, padx=10, pady=10, highlightbackground="#253044", highlightthickness=1)
            box.pack(side="right", expand=True, fill="x", padx=4)
            tk.Label(box, text=title, bg=BG_CARD, fg=TEXT_DIM, font=("Segoe UI", 9)).pack()
            tk.Label(box, textvariable=self.status_vars[key], bg=BG_CARD, fg=color, font=("Segoe UI", 10, "bold")).pack(pady=(2, 0))

        # Phone detection card
        phone_card = self._card(self.tab_home, "الهواتف المكتشفة عبر كابل USB")
        self.devices_listbox = tk.Listbox(
            phone_card,
            height=4,
            bg="#07090E",
            fg=TEXT_MAIN,
            selectbackground=ACCENT_CYAN,
            selectforeground="#001F29",
            font=("Segoe UI", 10),
            relief="flat",
        )
        self.devices_listbox.pack(fill="x", pady=(0, 8))

        p_btns = tk.Frame(phone_card, bg=BG_CARD)
        p_btns.pack(fill="x")
        self._btn(p_btns, "طلب الاتصال وفتح التطبيق على الهاتف", ACCENT_GREEN, "#002112", self.action_request_phone_connect).pack(side="right", padx=4)
        self._btn(p_btns, "تحديث البحث عن الهاتف", ACCENT_CYAN, "#001F29", self.action_scan_devices).pack(side="right", padx=4)
        self._btn(p_btns, "فتح أنفاق ADB يدوياً", BG_ELEV, TEXT_MAIN, self.action_manual_forward).pack(side="right", padx=4)

        # General auto-connect & background checkboxes
        opts = tk.Frame(phone_card, bg=BG_CARD)
        opts.pack(fill="x", pady=(10, 0))
        self.v_auto_detect = tk.BooleanVar(value=self.cfg.general.auto_detect_phone)
        self.v_connect_any = tk.BooleanVar(value=self.cfg.general.connect_any_installed_phone)
        self.v_auto_launch = tk.BooleanVar(value=self.cfg.general.auto_launch_phone_app)
        self.v_auto_connect = tk.BooleanVar(value=self.cfg.general.auto_connect_on_detect)
        self.v_run_bg = tk.BooleanVar(value=self.cfg.general.run_in_background)
        self.v_auto_bootstrap = tk.BooleanVar(value=self.cfg.general.auto_bootstrap_drivers)
        self.v_auto_updates = tk.BooleanVar(value=self.cfg.general.auto_check_updates)
        self.v_auto_install_updates = tk.BooleanVar(value=self.cfg.general.auto_install_updates)
        self.v_file_bridge = tk.BooleanVar(value=self.cfg.file_bridge.enabled)
        self.v_autostart = tk.BooleanVar(value=is_autostart_enabled())
        for text, var in [
            ("اكتشاف الهاتف تلقائياً عند توصيل الكابل", self.v_auto_detect),
            ("الاتصال تلقائياً بأي هاتف مثبّت عليه التطبيق (دون تثبيت جهاز واحد)", self.v_connect_any),
            (f"فتح تطبيق «{APP_NAME}» على الهاتف تلقائياً", self.v_auto_launch),
            ("بدء جسر التحكم تلقائياً", self.v_auto_connect),
            ("تشغيل جسر الملفات والوسائط (File & Media Bridge) محلياً", self.v_file_bridge),
            ("التحقق من التعريفات وتحميل الناقص تلقائياً في الخلفية عند الفتح", self.v_auto_bootstrap),
            ("التحقق التلقائي من التحديثات وإرسال إشعار عند توفر نسخة جديدة", self.v_auto_updates),
            ("تنزيل وتثبيت التحديثات تلقائياً فور توفرها", self.v_auto_install_updates),
            ("العمل في الخلفية عند إغلاق النافذة (System Tray)", self.v_run_bg),
        ]:
            tk.Checkbutton(
                opts, text=text, variable=var, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV,
                activebackground=BG_CARD, activeforeground=TEXT_MAIN, command=self._save_general_opts,
            ).pack(anchor="e")
        tk.Checkbutton(
            opts, text="تشغيل البرنامج تلقائياً في الخلفية مع بدء النظام",
            variable=self.v_autostart, bg=BG_CARD, fg=ACCENT_GREEN, selectcolor=BG_ELEV,
            activebackground=BG_CARD, activeforeground=ACCENT_GREEN, command=self._toggle_autostart,
        ).pack(anchor="e")

        bg_bar = tk.Frame(phone_card, bg=BG_CARD)
        bg_bar.pack(fill="x", pady=(8, 0))
        self._btn(bg_bar, "إخفاء إلى الخلفية الآن", BG_ELEV, ACCENT_CYAN, self.hide_to_background).pack(side="right", padx=4)
        self._btn(bg_bar, "خروج نهائي من البرنامج", "#3B121D", ACCENT_RED, self.quit_app).pack(side="left", padx=4)

        # Main control card
        ctrl_card = self._card(self.tab_home, "تشغيل وإيقاف الأجهزة الافتراضية")
        r1 = tk.Frame(ctrl_card, bg=BG_CARD)
        r1.pack(fill="x", pady=4)
        self._btn(r1, "تشغيل التحكم (ماوس / كيبورد / أذرع)", ACCENT_CYAN, "#001F29", self.engine.start_hid).pack(side="right", padx=4)
        self._btn(r1, "إيقاف التحكم", BG_ELEV, TEXT_MAIN, self.engine.stop_hid).pack(side="right", padx=4)
        self._btn(r1, "اختبار اهتزاز الهاتف", BG_ELEV, ACCENT_AMBER, self.engine.test_rumble).pack(side="right", padx=4)

        r2 = tk.Frame(ctrl_card, bg=BG_CARD)
        r2.pack(fill="x", pady=6)
        self._btn(r2, "تشغيل بث الشاشة للهاتف", ACCENT_AMBER, "#071019", self.engine.start_display_stream).pack(side="right", padx=4)
        self._btn(r2, "إيقاف بث الشاشة", BG_ELEV, TEXT_MAIN, self.engine.stop_display_stream).pack(side="right", padx=4)
        self._btn(r2, "تشغيل الكاميرا الافتراضية", ACCENT_RED, "#FFFFFF", self.engine.start_virtual_webcam).pack(side="right", padx=4)
        self._btn(r2, "إيقاف الكاميرا", BG_ELEV, TEXT_MAIN, self.engine.stop_virtual_webcam).pack(side="right", padx=4)
        self._btn(r2, "معاينة الكاميرا", "#1E293B", TEXT_MAIN, lambda: webbrowser.open(f"http://127.0.0.1:{WEBCAM_PORT}/")).pack(side="right", padx=4)

    # -------------------- TAB 2: DRIVERS & AUTO-INSTALL --------------------
    def _build_drivers_tab(self):
        top = self._card(self.tab_drivers, "حالة التعريفات والمكتبات المطلوبة")
        self.drivers_container = tk.Frame(top, bg=BG_CARD)
        self.drivers_container.pack(fill="x", pady=(0, 8))

        btns = tk.Frame(top, bg=BG_CARD)
        btns.pack(fill="x", pady=(4, 0))
        self._btn(btns, "تثبيت / إصلاح جميع التعريفات والمكتبات تلقائياً", ACCENT_GREEN, "#002112", self.action_install_all_drivers).pack(side="right", padx=4)
        self._btn(btns, "إعادة فحص الحالة", ACCENT_CYAN, "#001F29", self.refresh_drivers_view).pack(side="right", padx=4)
        self._btn(btns, "تشغيل الفحص الصامت الآن", BG_ELEV, ACCENT_GREEN, self.action_run_silent_bootstrap).pack(side="right", padx=4)
        self._btn(btns, "إدارة أذرع Windows (joy.cpl)", BG_ELEV, TEXT_MAIN, lambda: open_windows_game_controllers(self.enqueue_log)).pack(side="right", padx=4)

        note = self._card(self.tab_drivers, "ملاحظات التثبيت التلقائي في الخلفية")
        tk.Label(
            note,
            text=(
                "• عند فتح برنامج الكمبيوتر تعمل أداة driver_bootstrapper.py بصمت في الخلفية:\n"
                "  إذا كانت التعريفات والمكتبات موجودة تغلق نفسها فوراً، وإذا كان أي منها ناقصاً تحمّله من الروابط الرسمية (HTTPS) وتثبّته.\n"
                "• على Windows: يتم تثبيت Android Platform Tools (ADB) وتعريف ViGEmBus وحزم Python تلقائياً.\n"
                f"• سجل الأداة الصامتة: {BOOTSTRAP_LOG_FILE}"
            ),
            bg=BG_CARD, fg=TEXT_DIM, justify="right", font=("Segoe UI", 9),
        ).pack(anchor="e")

    def refresh_drivers_view(self):
        for w in self.drivers_container.winfo_children():
            w.destroy()
        for item in inspect_all_components():
            row = tk.Frame(self.drivers_container, bg=BG_ELEV, padx=10, pady=7)
            row.pack(fill="x", pady=3)
            badge_color = ACCENT_GREEN if item.installed else ACCENT_AMBER
            badge_text = "مثبّت ✓" if item.installed else "ناقص"
            tk.Label(row, text=badge_text, bg=BG_ELEV, fg=badge_color, font=("Segoe UI", 9, "bold"), width=8).pack(side="left")
            tk.Label(row, text=item.label_ar, bg=BG_ELEV, fg=TEXT_MAIN, font=("Segoe UI", 9, "bold")).pack(side="right")
            tk.Label(row, text=f" — {item.detail}", bg=BG_ELEV, fg=TEXT_DIM, font=("Segoe UI", 8)).pack(side="right")

    def action_install_all_drivers(self):
        def worker():
            self.nb.select(self.tab_log)
            self.enqueue_log("[INSTALL] بدء الفحص والتثبيت التلقائي لجميع التعريفات والمكتبات...")
            install_system_drivers(self.enqueue_log)
            req = str(Path(__file__).resolve().parent / "requirements.txt")
            install_python_packages(self.enqueue_log, req if os.path.isfile(req) else None)
            self.enqueue_log("[INSTALL] اكتمل التثبيت! يتم الآن تحديث قائمة التعريفات...")
            self.root.after(0, self.refresh_drivers_view)
        threading.Thread(target=worker, daemon=True).start()

    # -------------------- TAB 3: MOUSE & KEYBOARD --------------------
    def _build_mk_tab(self):
        m_card = self._card(self.tab_mk, "إعدادات فأرة USB")
        self.v_m_en = tk.BooleanVar(value=self.cfg.mouse.enabled)
        self.v_m_sens = tk.DoubleVar(value=self.cfg.mouse.sensitivity)
        self.v_m_scroll = tk.DoubleVar(value=self.cfg.mouse.scroll_speed)
        self.v_m_nat = tk.BooleanVar(value=self.cfg.mouse.natural_scroll)
        self.v_m_invx = tk.BooleanVar(value=self.cfg.mouse.invert_x)
        self.v_m_invy = tk.BooleanVar(value=self.cfg.mouse.invert_y)
        self.v_m_swap = tk.BooleanVar(value=self.cfg.mouse.swap_buttons)

        tk.Checkbutton(m_card, text="تفعيل الفأرة الافتراضية على الكمبيوتر", variable=self.v_m_en, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(anchor="e")
        self._slider_row(m_card, "حساسية المؤشر (Multiplier):", self.v_m_sens, 0.2, 4.0, 0.1)
        self._slider_row(m_card, "سرعة التمرير (Scroll Speed):", self.v_m_scroll, 0.2, 4.0, 0.1)
        checks = tk.Frame(m_card, bg=BG_CARD)
        checks.pack(fill="x", pady=4)
        for txt, v in [("تمرير طبيعي", self.v_m_nat), ("عكس X", self.v_m_invx), ("عكس Y", self.v_m_invy), ("تبديل يسار/يمين", self.v_m_swap)]:
            tk.Checkbutton(checks, text=txt, variable=v, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=8)

        # Cursor rescue card (cross-platform: Mouse Keys keep-alive + floating click-through arrow + SendInput)
        r_card = self._card(self.tab_mk, "إنقاذ المؤشر والظهور بدون ماوس (Windows / Linux / macOS)")
        self.v_c_mode = tk.StringVar(value=self.cfg.mouse.cursor_mode)
        self.v_c_mk = tk.BooleanVar(value=self.cfg.mouse.enable_mouse_keys_keepalive)
        self.v_c_ring = tk.BooleanVar(value=self.cfg.mouse.overlay_click_ring)
        self.v_c_raw = tk.BooleanVar(value=self.cfg.mouse.prefer_raw_sendinput_windows)
        self.v_c_size = tk.DoubleVar(value=self.cfg.mouse.overlay_size)
        self.v_c_color = tk.StringVar(value=self.cfg.mouse.overlay_color)

        status_bar = tk.Frame(r_card, bg=BG_ELEV, padx=10, pady=6)
        status_bar.pack(fill="x", pady=(0, 6))
        tk.Label(status_bar, textvariable=self.v_phys_mouse, bg=BG_ELEV, fg=ACCENT_CYAN, font=("Segoe UI", 9, "bold")).pack(side="right", padx=6)
        tk.Label(status_bar, textvariable=self.v_rescue_state, bg=BG_ELEV, fg=ACCENT_GREEN, font=("Segoe UI", 9, "bold")).pack(side="left", padx=6)

        backend_lbl = self.engine.injector.active_mouse_backend_label()
        tk.Label(r_card, text=backend_lbl, bg=BG_CARD, fg=ACCENT_GREEN, font=("Segoe UI", 9, "bold")).pack(anchor="e", pady=(0, 4))

        mode_row = tk.Frame(r_card, bg=BG_CARD)
        mode_row.pack(fill="x", pady=2)
        tk.Label(mode_row, text="وضع المؤشر:", bg=BG_CARD, fg=TEXT_MAIN, font=("Segoe UI", 9, "bold")).pack(side="right", padx=4)
        for lbl, val in [
            ("مؤشر النظام الحقيقي فقط (موصى به)", "native_only"),
            ("تلقائي مع سهم احتياطي", "auto"),
            ("سهم احتياطي دائم", "always"),
            ("متوقف", "off"),
        ]:
            tk.Radiobutton(
                mode_row, text=lbl, variable=self.v_c_mode, value=val,
                bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV,
                activebackground=BG_CARD, activeforeground=ACCENT_CYAN,
            ).pack(side="right", padx=6)

        r_checks = tk.Frame(r_card, bg=BG_CARD)
        r_checks.pack(fill="x", pady=2)
        for txt, v in [
            ("تفعيل Mouse Keys تلقائياً في النظام", self.v_c_mk),
            ("حلقة ضوئية عند النقر", self.v_c_ring),
            ("وضع الألعاب عالي الدقة (Windows SendInput)", self.v_c_raw),
        ]:
            tk.Checkbutton(r_checks, text=txt, variable=v, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=8)

        self._slider_row(r_card, "حجم السهم العائم:", self.v_c_size, 0.7, 2.0, 0.05)

        act_row = tk.Frame(r_card, bg=BG_CARD)
        act_row.pack(fill="x", pady=(4, 0))
        tk.Label(act_row, text="لون المؤشر:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        for cname, hex_c in [("سماوي", ACCENT_CYAN), ("أخضر", ACCENT_GREEN), ("كهرماني", ACCENT_AMBER), ("وردي", ACCENT_RED)]:
            tk.Radiobutton(
                act_row, text=cname, variable=self.v_c_color, value=hex_c,
                bg=BG_CARD, fg=hex_c, selectcolor=BG_ELEV,
                activebackground=BG_CARD, activeforeground=hex_c,
            ).pack(side="right", padx=4)
        self._btn(
            act_row,
            "إظهار / إخفاء السهم الآن (Ctrl+Alt+M)",
            BG_ELEV,
            ACCENT_CYAN,
            lambda: self.cursor_rescue.toggle_overlay_now() if self.cursor_rescue else None,
        ).pack(side="left", padx=4)

        k_card = self._card(self.tab_mk, "إعدادات لوحة المفاتيح (Keyboard)")
        self.v_k_en = tk.BooleanVar(value=self.cfg.keyboard.enabled)
        self.v_k_uni = tk.BooleanVar(value=self.cfg.keyboard.clipboard_fallback_unicode)
        self.v_k_rst = tk.BooleanVar(value=self.cfg.keyboard.restore_clipboard_after_paste)
        for txt, v in [
            ("تفعيل لوحة المفاتيح الافتراضية", self.v_k_en),
            ("دعم كتابة العربية/Unicode الذكي عبر الحافظة", self.v_k_uni),
            ("استعادة محتوى الحافظة الأصلي بعد اللصق", self.v_k_rst),
        ]:
            tk.Checkbutton(k_card, text=txt, variable=v, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(anchor="e")

        self._btn(self.tab_mk, "حفظ إعدادات الماوس والكيبورد", ACCENT_GREEN, "#002112", self._save_mk_opts).pack(anchor="e", padx=14, pady=12)

    # -------------------- TAB 4: GAMEPADS (PS4 & XBOX) --------------------
    def _build_pads_tab(self):
        # PlayStation DS4
        ps_card = self._card(self.tab_pads, "ذراع PlayStation (DualShock 4 عبر ViGEmBus)")
        self.ps_vars = self._build_gamepad_controls(ps_card, self.cfg.playstation, is_ps=True)
        ps_btns = tk.Frame(ps_card, bg=BG_CARD)
        ps_btns.pack(fill="x", pady=(6, 0))
        self._btn(ps_btns, "تسجيل ذراع PS4 الآن", ACCENT_CYAN, "#001F29", self.engine.injector.register_ds4).pack(side="right", padx=4)
        self._btn(ps_btns, "فصل الذراع", BG_ELEV, TEXT_MAIN, self.engine.injector.unregister_ds4).pack(side="right", padx=4)

        # Xbox 360
        xb_card = self._card(self.tab_pads, "ذراع Xbox 360 (XInput عبر ViGEmBus)")
        self.xb_vars = self._build_gamepad_controls(xb_card, self.cfg.xbox, is_ps=False)
        xb_btns = tk.Frame(xb_card, bg=BG_CARD)
        xb_btns.pack(fill="x", pady=(6, 0))
        self._btn(xb_btns, "تسجيل ذراع Xbox الآن", ACCENT_GREEN, "#002112", self.engine.injector.register_xbox).pack(side="right", padx=4)
        self._btn(xb_btns, "فصل الذراع", BG_ELEV, TEXT_MAIN, self.engine.injector.unregister_xbox).pack(side="right", padx=4)

        bar = tk.Frame(self.tab_pads, bg=BG_DARK)
        bar.pack(fill="x", padx=14, pady=10)
        self._btn(bar, "حفظ إعدادات الذراعين", ACCENT_GREEN, "#002112", self._save_pads_opts).pack(side="right", padx=4)
        self._btn(bar, "اختبار اهتزاز الهاتف", ACCENT_AMBER, "#071019", self.engine.test_rumble).pack(side="right", padx=4)
        self._btn(bar, "فحص الأذرع في Windows (joy.cpl)", BG_ELEV, TEXT_MAIN, lambda: open_windows_game_controllers(self.enqueue_log)).pack(side="right", padx=4)

    def _build_gamepad_controls(self, parent, gs, is_ps: bool) -> dict:
        v = {
            "enabled": tk.BooleanVar(value=gs.enabled),
            "auto_register": tk.BooleanVar(value=gs.auto_register),
            "deadzone": tk.DoubleVar(value=gs.deadzone),
            "stick_sens": tk.DoubleVar(value=gs.stick_sensitivity),
            "trig_sens": tk.DoubleVar(value=gs.trigger_sensitivity),
            "invert_y": tk.BooleanVar(value=gs.invert_y),
            "rumble_en": tk.BooleanVar(value=gs.rumble_enabled),
            "rumble_int": tk.DoubleVar(value=gs.rumble_intensity),
            "touchpad": tk.BooleanVar(value=gs.touchpad_moves_cursor),
        }
        top_row = tk.Frame(parent, bg=BG_CARD)
        top_row.pack(fill="x")
        for txt, key in [("تفعيل", "enabled"), ("تسجيل تلقائي", "auto_register"), ("عكس Y", "invert_y"), ("اهتزاز راجع", "rumble_en")]:
            tk.Checkbutton(top_row, text=txt, variable=v[key], bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=6)
        if is_ps:
            tk.Checkbutton(top_row, text="التاتش باد تحرّك الماوس", variable=v["touchpad"], bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=6)

        self._slider_row(parent, "المنطقة الميتة للعصي (Deadzone):", v["deadzone"], 0.0, 0.35, 0.01)
        self._slider_row(parent, "حساسية العصي التناظرية:", v["stick_sens"], 0.3, 2.0, 0.05)
        self._slider_row(parent, "حساسية الزناد (L2/R2 أو LT/RT):", v["trig_sens"], 0.5, 2.0, 0.05)
        self._slider_row(parent, "قوة الاهتزاز الراجع للهاتف:", v["rumble_int"], 0.0, 1.0, 0.05)
        return v

    # -------------------- TAB 5: DISPLAY & WEBCAM --------------------
    def _build_media_tab(self):
        d_card = self._card(self.tab_media, "إعدادات بث شاشة الكمبيوتر إلى الهاتف")
        monitors = list_monitors()
        self.v_mon = tk.StringVar(value=monitors[min(len(monitors) - 1, max(0, self.cfg.display.monitor_index - 1))])
        self.v_res = tk.StringVar(value=f"{self.cfg.display.width}x{self.cfg.display.height}")
        self.v_fps = tk.IntVar(value=self.cfg.display.fps)
        self.v_qual = tk.IntVar(value=self.cfg.display.quality)
        self.v_touch = tk.BooleanVar(value=self.cfg.display.touch_enabled)

        row1 = tk.Frame(d_card, bg=BG_CARD)
        row1.pack(fill="x", pady=4)
        tk.Label(row1, text="الشاشة:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        self.mon_combo = ttk.Combobox(row1, textvariable=self.v_mon, values=monitors, state="readonly", width=26)
        self.mon_combo.pack(side="right", padx=6)
        tk.Label(row1, text="الدقة:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        ttk.Combobox(row1, textvariable=self.v_res, values=["854x480", "1280x720", "1600x900", "1920x1080"], state="readonly", width=12).pack(side="right", padx=6)

        row2 = tk.Frame(d_card, bg=BG_CARD)
        row2.pack(fill="x", pady=6)
        tk.Label(row2, text="FPS:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        tk.Spinbox(row2, from_=10, to=60, textvariable=self.v_fps, width=5).pack(side="right", padx=6)
        tk.Label(row2, text="جودة JPEG:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        tk.Spinbox(row2, from_=30, to=95, textvariable=self.v_qual, width=5).pack(side="right", padx=6)
        tk.Checkbutton(row2, text="السماح بالتحكم بالكمبيوتر باللمس من الهاتف", variable=self.v_touch, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=10)

        _, vdisp_msg = get_secondary_display_status()
        self.v_vdisp_status = tk.StringVar(value=vdisp_msg)
        tk.Label(d_card, textvariable=self.v_vdisp_status, bg=BG_CARD, fg=ACCENT_AMBER, font=("Segoe UI", 9), justify="right", wraplength=780).pack(anchor="e", pady=(6, 2))
        vrow = tk.Frame(d_card, bg=BG_CARD)
        vrow.pack(fill="x", pady=(2, 4))
        self._btn(vrow, "تعريف / تفعيل الهاتف كشاشة إضافية", ACCENT_GREEN, "#002112", self.action_enable_secondary_display).pack(side="right", padx=4)
        self._btn(vrow, "تحديث قائمة الشاشات", BG_ELEV, ACCENT_CYAN, self.action_refresh_monitors).pack(side="right", padx=4)
        self._btn(vrow, "إزالة الشاشة الإضافية", BG_ELEV, TEXT_MAIN, self.action_remove_secondary_display).pack(side="right", padx=4)
        self._btn(vrow, "دليل تعريف الشاشة الافتراضية", BG_ELEV, TEXT_DIM, self.engine.vdisplay.open_driver_guide_page).pack(side="left", padx=4)

        w_card = self._card(self.tab_media, "إعدادات كاميرا الويب الافتراضية (Zoom / Discord / OBS)")
        self.v_cam_fps = tk.IntVar(value=self.cfg.webcam.fps)
        self.v_cam_mirror = tk.BooleanVar(value=self.cfg.webcam.mirror_horizontal)
        self.v_cam_flip = tk.BooleanVar(value=self.cfg.webcam.flip_vertical)

        wrow = tk.Frame(w_card, bg=BG_CARD)
        wrow.pack(fill="x", pady=4)
        tk.Label(wrow, text="معدل الإطارات (FPS):", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        tk.Spinbox(wrow, from_=15, to=60, textvariable=self.v_cam_fps, width=5).pack(side="right", padx=6)
        tk.Checkbutton(wrow, text="انعكاس أفقي (مرآة)", variable=self.v_cam_mirror, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=10)
        tk.Checkbutton(wrow, text="قلب عمودي", variable=self.v_cam_flip, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=10)

        self._btn(self.tab_media, "حفظ إعدادات الشاشة والكاميرا", ACCENT_GREEN, "#002112", self._save_media_opts).pack(anchor="e", padx=14, pady=12)

    # -------------------- TAB 6: LOGS --------------------
    def _build_log_tab(self):
        self.log_box = scrolledtext.ScrolledText(
            self.tab_log, bg="#07090E", fg="#D6E2F0", font=("Consolas", 9), relief="flat", padx=10, pady=10
        )
        self.log_box.pack(fill="both", expand=True, padx=14, pady=(12, 8))
        bar = tk.Frame(self.tab_log, bg=BG_DARK)
        bar.pack(fill="x", padx=14, pady=(0, 10))
        self._btn(bar, "مسح السجل", BG_ELEV, TEXT_MAIN, lambda: self.log_box.delete("1.0", "end")).pack(side="right", padx=4)
        tk.Label(bar, text=f"ملف الإعدادات: {CONFIG_FILE}", bg=BG_DARK, fg=TEXT_DIM, font=("Consolas", 8)).pack(side="left")

    def _slider_row(self, parent, label: str, var: tk.DoubleVar, min_v: float, max_v: float, res: float):
        row = tk.Frame(parent, bg=BG_CARD)
        row.pack(fill="x", pady=2)
        tk.Label(row, text=label, bg=BG_CARD, fg=TEXT_MAIN, width=28, anchor="e").pack(side="right")
        tk.Scale(
            row, variable=var, from_=min_v, to=max_v, resolution=res, orient="horizontal",
            bg=BG_CARD, fg=ACCENT_CYAN, troughcolor=BG_ELEV, highlightthickness=0, length=260,
        ).pack(side="right", padx=8)

    # -------------------- ACTIONS & SAVING --------------------
    def _update_devices_ui(self, devices: List[AdbDevice]):
        self.detected_devices = devices
        self.devices_listbox.delete(0, "end")
        if not devices:
            self.devices_listbox.insert("end", "لم يتم اكتشاف أي هاتف عبر كابل USB بعد...")
            self.set_status("PHONE", "غير متصل")
            return
        for d in devices:
            self.devices_listbox.insert("end", d.display_label)
        ready = [d for d in devices if d.state == "device"]
        if ready:
            self.set_status("PHONE", f"{ready[0].model} ✓")
        else:
            self.set_status("PHONE", "بانتظار السماح")

    def _selected_device(self) -> AdbDevice | None:
        sel = self.devices_listbox.curselection()
        if sel and sel[0] < len(self.detected_devices):
            return self.detected_devices[sel[0]]
        for d in self.detected_devices:
            if d.state == "device":
                return d
        return self.detected_devices[0] if self.detected_devices else None

    def _on_phone_auto_detected(self, dev: AdbDevice):
        def worker():
            if self.cfg.file_bridge.enabled and not self.file_bridge.is_running:
                self._start_file_bridge()
            forward_ports_for_device(dev.serial, self.enqueue_log)
            if self.cfg.file_bridge.enabled:
                ok_health = check_file_bridge_health(self.cfg.file_bridge.port or FILE_BRIDGE_PORT)
                if ok_health:
                    reverse_file_bridge_port(dev.serial, self.enqueue_log, port=self.cfg.file_bridge.port or FILE_BRIDGE_PORT)
                    self.set_status("FILES", "يعمل ✓")
                else:
                    self.set_status("FILES", "تعذر التحقق")
            if self.cfg.general.auto_launch_phone_app:
                request_launch_phone_app(
                    dev.serial,
                    self.cfg.general.phone_package,
                    self.cfg.general.phone_activity,
                    self.enqueue_log,
                )
            if self.cfg.general.auto_connect_on_detect:
                time.sleep(0.6)
                self.engine.restart_hid_connection()
        threading.Thread(target=worker, daemon=True).start()

    def action_scan_devices(self):
        def worker():
            self.watcher.reset_handled()
            devs = list_adb_devices()
            self.root.after(0, lambda: self._update_devices_ui(devs))
            self.enqueue_log(f"[USB] تم الفحص: {len(devs)} جهاز مكتشف.")
        threading.Thread(target=worker, daemon=True).start()

    def action_request_phone_connect(self):
        dev = self._selected_device()
        if dev is None:
            messagebox.showinfo(APP_NAME, "لم يتم العثور على هاتف متصل بكابل USB. تأكد من تفعيل تصحيح أخطاء USB.")
            return
        if dev.state != "device":
            messagebox.showwarning(APP_NAME, f"الهاتف ({dev.model}) بحالة: {dev.state}. وافق على نافذة السماح على شاشة الهاتف أولاً.")
            return
        if not self.cfg.general.connect_any_installed_phone:
            self.cfg.general.preferred_serial = dev.serial
            save_config(self.cfg)
        self.watcher.reset_handled(dev.serial)
        self._on_phone_auto_detected(dev)

    def action_manual_forward(self):
        dev = self._selected_device()
        serial = dev.serial if dev and dev.state == "device" else ""
        threading.Thread(target=forward_ports_for_device, args=(serial, self.enqueue_log), daemon=True).start()

    def action_run_silent_bootstrap(self):
        if spawn_background_bootstrapper(force=True):
            self.enqueue_log("[DRIVERS] تم إطلاق فحص وتحميل التعريفات الصامت في الخلفية (راجع السجل بعد قليل).")
        else:
            self.enqueue_log("[DRIVERS] تعذر إطلاق أداة driver_bootstrapper.py.")

    def action_refresh_monitors(self):
        monitors = list_monitors()
        self.mon_combo["values"] = monitors
        idx = min(len(monitors) - 1, max(0, self.cfg.display.monitor_index - 1))
        if monitors:
            self.v_mon.set(monitors[idx])
        _, msg = get_secondary_display_status()
        self.v_vdisp_status.set(msg)
        self.enqueue_log(f"[DISPLAY] الشاشات المكتشفة: {len(monitors)}")

    def action_enable_secondary_display(self):
        def worker():
            try:
                w, h = map(int, self.v_res.get().split("x"))
            except Exception:
                w, h = 1280, 720
            ok, msg = self.engine.vdisplay.try_enable_secondary_display(w, h, int(self.v_fps.get()))
            self.enqueue_log(f"[DISPLAY] {msg}")
            def apply_ui():
                self.v_vdisp_status.set(msg)
                if ok:
                    monitors = list_monitors()
                    self.mon_combo["values"] = monitors
                    if len(monitors) >= 2:
                        self.cfg.display.monitor_index = 2
                        self.v_mon.set(monitors[1])
                        save_config(self.cfg)
                        self.engine.injector.update_monitor(2)
            self.root.after(0, apply_ui)
        threading.Thread(target=worker, daemon=True).start()

    def action_remove_secondary_display(self):
        self.engine.vdisplay.cleanup()
        self.cfg.display.monitor_index = 1
        save_config(self.cfg)
        self.engine.injector.update_monitor(1)
        self.action_refresh_monitors()

    def _save_general_opts(self):
        self.cfg.general.auto_detect_phone = self.v_auto_detect.get()
        self.cfg.general.connect_any_installed_phone = self.v_connect_any.get()
        self.cfg.general.auto_launch_phone_app = self.v_auto_launch.get()
        self.cfg.general.auto_connect_on_detect = self.v_auto_connect.get()
        self.cfg.general.auto_bootstrap_drivers = self.v_auto_bootstrap.get()
        self.cfg.general.auto_check_updates = self.v_auto_updates.get()
        self.cfg.general.auto_install_updates = self.v_auto_install_updates.get()
        self.cfg.general.run_in_background = self.v_run_bg.get()
        want_files = self.v_file_bridge.get()
        self.cfg.file_bridge.enabled = want_files
        if want_files and not self.file_bridge.is_running:
            self._start_file_bridge()
        elif not want_files and self.file_bridge.is_running:
            self.file_bridge.stop()
            self.set_status("FILES", "متوقف")
        save_config(self.cfg)

    def _start_file_bridge(self):
        if self.file_bridge.start():
            self.set_status("FILES", "يعمل ✓")
        else:
            self.set_status("FILES", "خطأ")

    def _apply_update_button_state(self, info: UpdateInfo | None, checking: bool = False, status_text: str = ""):
        if status_text:
            self.update_btn.configure(text=status_text, bg=BG_ELEV, fg=ACCENT_GREEN)
            return
        if checking:
            self.update_btn.configure(text="جاري فحص التحديثات...", bg=BG_ELEV, fg=ACCENT_AMBER)
            return
        if info is not None and info.has_update:
            self.update_btn.configure(
                text=f"🔔 تحديث جديد {info.tag_name}!",
                bg=ACCENT_GREEN,
                fg="#002112",
                activebackground=ACCENT_GREEN,
                activeforeground="#002112",
            )
            return
        self.update_btn.configure(
            text=f"التحديثات (v{APP_VERSION})",
            bg=BG_ELEV,
            fg=ACCENT_CYAN,
            activebackground=BG_ELEV,
            activeforeground=ACCENT_CYAN,
        )

    def action_open_or_check_updates(self):
        if self._installing_update:
            return
        if self._latest_update_info is not None and self._latest_update_info.has_update:
            self._show_update_dialog(self._latest_update_info)
            return
        self.action_check_updates(manual=True)

    def action_check_updates(self, manual: bool = True):
        if self._checking_updates or self._installing_update:
            return
        self._checking_updates = True
        self._apply_update_button_state(self._latest_update_info, checking=True)

        def worker():
            info = check_for_update(
                owner=self.cfg.general.update_owner,
                repo=self.cfg.general.update_repo,
                current_version=APP_VERSION,
            )

            def finish():
                self._checking_updates = False
                if info.error:
                    self._apply_update_button_state(self._latest_update_info, checking=False)
                    self.enqueue_log(f"[UPDATE] {info.error}")
                    if manual:
                        messagebox.showwarning(APP_NAME, info.error)
                    return

                self._latest_update_info = info
                self._apply_update_button_state(info, checking=False)

                if info.has_update:
                    self.enqueue_log(f"[UPDATE] يتوفر تحديث جديد لـ {APP_NAME}: {info.tag_name} (الحالي v{info.current_version}) -> {info.html_url}")
                    is_new_alert = info.tag_name != self.cfg.general.last_notified_update
                    if manual or is_new_alert:
                        self.tray.notify(
                            f"تحديث جديد لـ {APP_NAME} ({info.tag_name})",
                            "جاري التنزيل والتثبيت التلقائي..." if self.cfg.general.auto_install_updates else "اضغط لفتح صفحة الإصدار وتنزيل التحديث الجديد.",
                        )
                        self.cfg.general.last_notified_update = info.tag_name
                        save_config(self.cfg)
                        self._show_update_dialog(
                            info,
                            auto_start=self.cfg.general.auto_install_updates and not manual and bool(info.best_download_url),
                        )
                else:
                    self.enqueue_log(f"[UPDATE] البرنامج محدّث إلى آخر إصدار (v{APP_VERSION}) ✓")
                    if manual:
                        messagebox.showinfo(APP_NAME, f"برنامج {APP_NAME} محدّث إلى آخر إصدار متاح (v{APP_VERSION}) ✓")

            try:
                self.root.after(0, finish)
            except Exception:
                self._checking_updates = False

        threading.Thread(target=worker, daemon=True).start()

    def _show_update_dialog(self, info: UpdateInfo, auto_start: bool = False):
        win = tk.Toplevel(self.root)
        win.title(f"تحديث جديد متاح — {APP_NAME}")
        win.geometry("520x420")
        win.minsize(440, 320)
        win.configure(bg=BG_DARK)
        win.transient(self.root)
        win.grab_set()

        card = tk.Frame(win, bg=BG_CARD, padx=18, pady=16, highlightbackground=ACCENT_GREEN, highlightthickness=2)
        card.pack(fill="both", expand=True, padx=14, pady=14)

        tk.Label(
            card,
            text=f"🔔 يتوفر تحديث جديد لـ {APP_NAME}",
            bg=BG_CARD,
            fg=ACCENT_GREEN,
            font=("Segoe UI", 13, "bold"),
        ).pack(anchor="e")
        tk.Label(
            card,
            text=f"الإصدار الحالي: v{info.current_version}   ←   الإصدار الجديد: {info.tag_name}",
            bg=BG_CARD,
            fg=TEXT_MAIN,
            font=("Segoe UI", 10, "bold"),
        ).pack(anchor="e", pady=(6, 8))

        notes_text = info.notes.strip() or "يتوفر إصدار أحدث مع تحسينات وإصلاحات. سيتم التنزيل والتثبيت وإعادة التشغيل تلقائياً."
        if info.best_download_name:
            notes_text = f"حزمة التحديث: {info.best_download_name}\n\n{notes_text}"

        notes_box = scrolledtext.ScrolledText(
            card,
            height=8,
            bg="#07090E",
            fg=TEXT_MAIN,
            font=("Segoe UI", 9),
            relief="flat",
            wrap="word",
        )
        notes_box.insert("1.0", notes_text)
        notes_box.configure(state="disabled")
        notes_box.pack(fill="both", expand=True, pady=(0, 10))

        progress_var = tk.DoubleVar(value=0.0)
        status_var = tk.StringVar(value="جاهز للتنزيل والتثبيت التلقائي.")
        tk.Label(card, textvariable=status_var, bg=BG_CARD, fg=ACCENT_CYAN, font=("Segoe UI", 9, "bold")).pack(anchor="e", pady=(0, 4))
        pbar = ttk.Progressbar(card, variable=progress_var, maximum=100.0, mode="determinate")
        pbar.pack(fill="x", pady=(0, 12))

        btns = tk.Frame(card, bg=BG_CARD)
        btns.pack(fill="x")
        action_btn = self._btn(btns, "تنزيل وتثبيت تلقائي الآن", ACCENT_GREEN, "#002112", lambda: None)
        action_btn.pack(side="right", padx=4)
        browser_btn = self._btn(btns, "فتح صفحة الإصدار", BG_ELEV, ACCENT_CYAN, lambda: open_update_download(info, prefer_asset=True))
        browser_btn.pack(side="right", padx=4)
        close_btn = self._btn(btns, "لاحقاً", BG_ELEV, TEXT_DIM, win.destroy)
        close_btn.pack(side="left", padx=4)

        def start_download_and_install():
            if self._installing_update:
                return
            self._installing_update = True
            action_btn.configure(state="disabled", text="جاري التنزيل...")
            close_btn.configure(state="disabled")
            status_var.set("جاري الاتصال وتنزيل التحديث...")
            self._apply_update_button_state(info, status_text="⬇ جاري تنزيل التحديث...")

            def on_progress(done: int, total: int):
                def apply_prog():
                    if not win.winfo_exists():
                        return
                    if total > 0:
                        pct = min(100.0, (done / total) * 100.0)
                        progress_var.set(pct)
                        status_var.set(f"جاري التنزيل: {done / (1024 * 1024):.1f} / {total / (1024 * 1024):.1f} MB ({int(pct)}%)")
                        self._apply_update_button_state(info, status_text=f"⬇ جاري التنزيل {int(pct)}%")
                    else:
                        status_var.set(f"جاري التنزيل: {done / (1024 * 1024):.1f} MB...")
                try:
                    self.root.after(0, apply_prog)
                except Exception:
                    pass

            def worker():
                pkg_path, err = download_update_file(info, on_progress=on_progress)
                if err or pkg_path is None:
                    def on_err():
                        self._installing_update = False
                        self._apply_update_button_state(info, checking=False)
                        if win.winfo_exists():
                            status_var.set(err or "فشل تنزيل التحديث.")
                            action_btn.configure(state="normal", text="إعادة المحاولة")
                            close_btn.configure(state="normal")
                        self.enqueue_log(f"[UPDATE] {err}")
                    self.root.after(0, on_err)
                    return

                self._downloaded_update_path = pkg_path
                self.enqueue_log(f"[UPDATE] اكتمل تنزيل التحديث: {pkg_path} — بدء التثبيت التلقائي...")

                def notify_installing():
                    if win.winfo_exists():
                        progress_var.set(100.0)
                        status_var.set("اكتمل التنزيل — جاري التثبيت التلقائي...")
                    self._apply_update_button_state(info, status_text="⚙ جاري التثبيت...")
                self.root.after(0, notify_installing)

                ok, should_restart, msg = install_update_package(pkg_path, log_fn=self.enqueue_log)

                def on_done():
                    self._installing_update = False
                    self.enqueue_log(f"[UPDATE] {msg}")
                    if not ok:
                        self._apply_update_button_state(info, checking=False)
                        if win.winfo_exists():
                            status_var.set(msg)
                            action_btn.configure(state="normal", text="إعادة المحاولة")
                            close_btn.configure(state="normal")
                        return
                    if win.winfo_exists():
                        status_var.set(msg)
                    if should_restart:
                        try:
                            restart_current_app()
                            self.root.after(400, self.quit_app)
                        except Exception as exc:
                            self.enqueue_log(f"[UPDATE] تعذرت إعادة التشغيل التلقائي: {exc}")
                            if win.winfo_exists():
                                close_btn.configure(state="normal", text="إغلاق")
                    else:
                        self._apply_update_button_state(info, checking=False)
                        if win.winfo_exists():
                            close_btn.configure(state="normal", text="إغلاق")
                        messagebox.showinfo(APP_NAME, msg)
                        if win.winfo_exists():
                            win.destroy()

                self.root.after(0, on_done)

            threading.Thread(target=worker, daemon=True).start()

        action_btn.configure(command=start_download_and_install)
        if auto_start:
            win.after(600, start_download_and_install)

    def _toggle_autostart(self):
        ok = set_autostart_enabled(self.v_autostart.get(), self.enqueue_log)
        if not ok:
            self.v_autostart.set(is_autostart_enabled())

    def _save_mk_opts(self):
        m = self.cfg.mouse
        m.enabled = self.v_m_en.get()
        m.sensitivity = round(self.v_m_sens.get(), 2)
        m.scroll_speed = round(self.v_m_scroll.get(), 2)
        m.natural_scroll = self.v_m_nat.get()
        m.invert_x = self.v_m_invx.get()
        m.invert_y = self.v_m_invy.get()
        m.swap_buttons = self.v_m_swap.get()
        m.cursor_mode = self.v_c_mode.get()
        m.enable_mouse_keys_keepalive = self.v_c_mk.get()
        m.overlay_click_ring = self.v_c_ring.get()
        m.prefer_raw_sendinput_windows = self.v_c_raw.get()
        m.overlay_size = round(self.v_c_size.get(), 2)
        m.overlay_color = self.v_c_color.get()

        k = self.cfg.keyboard
        k.enabled = self.v_k_en.get()
        k.clipboard_fallback_unicode = self.v_k_uni.get()
        k.restore_clipboard_after_paste = self.v_k_rst.get()
        save_config(self.cfg)
        if self.cursor_rescue:
            self.cursor_rescue.notify_settings_changed()
        self.enqueue_log("[CFG] تم حفظ إعدادات الماوس والكيبورد وإنقاذ المؤشر بنجاح ✓")

    def _save_pads_opts(self):
        for gs, v in ((self.cfg.playstation, self.ps_vars), (self.cfg.xbox, self.xb_vars)):
            gs.enabled = v["enabled"].get()
            gs.auto_register = v["auto_register"].get()
            gs.deadzone = round(v["deadzone"].get(), 2)
            gs.stick_sensitivity = round(v["stick_sens"].get(), 2)
            gs.trigger_sensitivity = round(v["trig_sens"].get(), 2)
            gs.invert_y = v["invert_y"].get()
            gs.rumble_enabled = v["rumble_en"].get()
            gs.rumble_intensity = round(v["rumble_int"].get(), 2)
            gs.touchpad_moves_cursor = v["touchpad"].get()
        save_config(self.cfg)
        self.enqueue_log("[CFG] تم حفظ إعدادات ذراعي PlayStation وXbox بنجاح ✓")

    def _save_media_opts(self):
        d = self.cfg.display
        try:
            d.monitor_index = int(self.v_mon.get().split(":")[0])
        except Exception:
            d.monitor_index = 1
        try:
            w, h = map(int, self.v_res.get().split("x"))
            d.width, d.height = w, h
        except Exception:
            pass
        d.fps = int(self.v_fps.get())
        d.quality = int(self.v_qual.get())
        d.touch_enabled = self.v_touch.get()
        self.engine.injector.update_monitor(d.monitor_index)

        wcfg = self.cfg.webcam
        wcfg.fps = int(self.v_cam_fps.get())
        wcfg.mirror_horizontal = self.v_cam_mirror.get()
        wcfg.flip_vertical = self.v_cam_flip.get()
        save_config(self.cfg)
        self.enqueue_log("[CFG] تم حفظ إعدادات الشاشة والكاميرا بنجاح ✓")

    def _pump_logs(self):
        while not self.log_q.empty():
            self.log_box.insert("end", self.log_q.get_nowait())
            self.log_box.see("end")
        self.root.after(150, self._pump_logs)

    def hide_to_background(self):
        if self.tray.available:
            self.root.withdraw()
            self.enqueue_log("[BG] البرنامج يعمل الآن في الخلفية (شريط المهام) — سيُتّصل تلقائياً بأي هاتف USB.")
        else:
            self.root.iconify()
            self.enqueue_log("[BG] تم تصغير النافذة بالخلفية (ثبّت مكتبة pystray لإظهار أيقونة شريط المهام).")

    def show_window(self):
        self.root.deiconify()
        self.root.lift()
        try:
            self.root.focus_force()
        except Exception:
            pass

    def _on_close(self):
        if not self._quitting and self.cfg.general.run_in_background:
            self.hide_to_background()
            return
        self.quit_app()

    def quit_app(self):
        if self._quitting:
            return
        self._quitting = True
        self.tray.stop()
        if self.cursor_rescue:
            self.cursor_rescue.shutdown()
        self.watcher.stop()
        self.file_bridge.stop()
        self.engine.shutdown()
        self.root.destroy()


def run_cli():
    cfg = load_config()
    def log(m): print(f"[{time.strftime('%H:%M:%S')}] {m}", flush=True)
    eng = UsbHubPcEngine(lambda: cfg, log, lambda k, v: log(f"[{k}] {v}"))
    rescue = CursorRescueCoordinator(
        get_mouse_cfg=lambda: cfg.mouse,
        get_pos_fn=eng.injector.get_cursor_pos,
        log_fn=log,
        on_status_changed=lambda p, r: log(f"[CURSOR] {p} | {r}"),
        root=None,
    )
    watcher = PhoneUsbWatcher(
        get_settings_fn=lambda: cfg.general,
        log_fn=log,
        on_devices_changed=lambda devs: log(f"[USB] الأجهزة: {len(devs)}"),
        on_phone_ready=lambda dev: (
            forward_ports_for_device(dev.serial, log),
            request_launch_phone_app(dev.serial, cfg.general.phone_package, cfg.general.phone_activity, log) if cfg.general.auto_launch_phone_app else None,
            eng.restart_hid_connection() if cfg.general.auto_connect_on_detect else None,
        ),
        on_phone_disconnected=lambda _s: eng.restart_hid_connection() if cfg.general.auto_connect_on_detect else None,
    )
    file_bridge = FileBridgeServer(
        host=FILE_BRIDGE_HOST,
        port=cfg.file_bridge.port or FILE_BRIDGE_PORT,
        max_upload_bytes=max(1, int(cfg.file_bridge.max_upload_mb)) * 1024 * 1024,
        log_fn=log,
    )
    rescue.start()
    watcher.start()
    eng.start_hid()
    if cfg.file_bridge.enabled:
        file_bridge.start()
    if cfg.general.auto_bootstrap_drivers:
        spawn_background_bootstrapper()
    if cfg.general.auto_check_updates:
        def _cli_update_check():
            info = check_for_update(cfg.general.update_owner, cfg.general.update_repo, APP_VERSION)
            if info.has_update:
                log(f"[UPDATE] يتوفر تحديث جديد لـ {APP_NAME}: {info.tag_name} -> {info.html_url}")
                if cfg.general.auto_install_updates and info.best_download_url:
                    log(f"[UPDATE] جاري تنزيل وتثبيت التحديث تلقائياً ({info.best_download_name})...")
                    pkg, err = download_update_file(info)
                    if pkg is not None and not err:
                        ok, should_restart, msg = install_update_package(pkg, log_fn=log)
                        log(f"[UPDATE] {msg}")
                        if ok and should_restart:
                            restart_current_app()
                            os._exit(0)
                    elif err:
                        log(f"[UPDATE] {err}")
            elif info.error:
                log(f"[UPDATE] {info.error}")
        threading.Thread(target=_cli_update_check, daemon=True).start()
    log(eng.injector.active_mouse_backend_label())
    if "--display" in sys.argv:
        eng.start_display_stream()
    if "--vcam" in sys.argv:
        eng.start_virtual_webcam()
    try:
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        rescue.shutdown()
        watcher.stop()
        file_bridge.stop()
        eng.shutdown()


if __name__ == "__main__":
    # Ensure relative imports always resolve even when launched from a shortcut
    script_dir = str(Path(__file__).resolve().parent)
    if script_dir not in sys.path:
        sys.path.insert(0, script_dir)

    if "--install-drivers" in sys.argv:
        install_system_drivers(print)
        req = os.path.join(script_dir, "requirements.txt")
        install_python_packages(print, req if os.path.isfile(req) else None)
    elif HAS_TK and "--cli" not in sys.argv:
        start_bg = ("--background" in sys.argv) or ("--minimized" in sys.argv)
        root = tk.Tk()
        UsbHubDesktopApp(root, start_in_background=start_bg)
        root.mainloop()
    else:
        run_cli()
