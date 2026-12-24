"""
محول USB — برنامج الكمبيوتر المتكامل (Windows / Linux / macOS)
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

from adb_watcher import AdbDevice, PhoneUsbWatcher, forward_ports_for_device, list_adb_devices, request_launch_phone_app
from config import CONFIG_FILE, AppConfig, load_config, save_config
from cursor_rescue import CursorRescueCoordinator
from driver_manager import (
    inspect_all_components,
    install_python_packages,
    install_system_drivers,
    open_windows_game_controllers,
)
from devices import WEBCAM_PORT, UsbHubPcEngine, list_monitors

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
    def __init__(self, root: tk.Tk):
        self.root = root
        self.root.title("محول USB — مركز التحكم بالكمبيوتر")
        self.root.geometry("920x680")
        self.root.minsize(820, 600)
        self.root.configure(bg=BG_DARK)

        self.cfg: AppConfig = load_config()
        self.log_q: queue.Queue[str] = queue.Queue()
        self.detected_devices: List[AdbDevice] = []
        self.selected_serial = tk.StringVar(value=self.cfg.general.preferred_serial)

        self.status_vars = {
            "PHONE": tk.StringVar(value="بانتظار كابل USB"),
            "HID": tk.StringVar(value="متوقف"),
            "DISPLAY": tk.StringVar(value="متوقف"),
            "VCAM": tk.StringVar(value="متوقف"),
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
        )

        self._setup_styles()
        self._build_layout()
        self._pump_logs()
        self.refresh_drivers_view()

        self.cursor_rescue.start()
        self.watcher.start()
        if self.cfg.general.auto_connect_on_detect:
            self.engine.start_hid()

        self.root.protocol("WM_DELETE_WINDOW", self._on_close)
        self.enqueue_log("تم تشغيل برنامج «محول USB». وصّل هاتفك بكابل USB مع تفعيل تصحيح أخطاء USB.")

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
        tk.Label(header, text="محول USB — مركز التحكم بالكمبيوتر", bg=BG_CARD, fg=TEXT_MAIN, font=("Segoe UI", 15, "bold")).pack(anchor="e")
        tk.Label(
            header,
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

        # General auto-connect checkboxes
        opts = tk.Frame(phone_card, bg=BG_CARD)
        opts.pack(fill="x", pady=(10, 0))
        self.v_auto_detect = tk.BooleanVar(value=self.cfg.general.auto_detect_phone)
        self.v_auto_launch = tk.BooleanVar(value=self.cfg.general.auto_launch_phone_app)
        self.v_auto_connect = tk.BooleanVar(value=self.cfg.general.auto_connect_on_detect)
        for text, var in [
            ("اكتشاف الهاتف تلقائياً عند توصيل الكابل", self.v_auto_detect),
            ("فتح تطبيق «محول USB» على الهاتف تلقائياً", self.v_auto_launch),
            ("بدء جسر التحكم تلقائياً", self.v_auto_connect),
        ]:
            tk.Checkbutton(
                opts, text=text, variable=var, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV,
                activebackground=BG_CARD, activeforeground=TEXT_MAIN, command=self._save_general_opts,
            ).pack(anchor="e")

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
        self._btn(btns, "إدارة أذرع Windows (joy.cpl)", BG_ELEV, TEXT_MAIN, lambda: open_windows_game_controllers(self.enqueue_log)).pack(side="right", padx=4)

        note = self._card(self.tab_drivers, "ملاحظات التثبيت")
        tk.Label(
            note,
            text=(
                "• على Windows: يتم تثبيت Android Platform Tools (ADB) وتعريف ViGEmBus (لذراعي Xbox 360 وPlayStation DualShock 4)\n"
                "  ومكتبات Python تلقائياً عبر winget وpip. شغّل البرنامج أو المثبّت كمسؤول عند تثبيت تعريف ViGEmBus.\n"
                "• للكاميرا الافتراضية على Windows: ثبّت OBS Studio مرة واحدة ليظهر خيار الكاميرا في Zoom وDiscord وTeams."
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

        mode_row = tk.Frame(r_card, bg=BG_CARD)
        mode_row.pack(fill="x", pady=2)
        tk.Label(mode_row, text="وضع إظهار السهم العائم:", bg=BG_CARD, fg=TEXT_MAIN, font=("Segoe UI", 9, "bold")).pack(side="right", padx=4)
        for lbl, val in [
            ("تلقائي عند فصل الماوس", "auto"),
            ("ظاهر دائماً", "always"),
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
        ttk.Combobox(row1, textvariable=self.v_mon, values=monitors, state="readonly", width=26).pack(side="right", padx=6)
        tk.Label(row1, text="الدقة:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        ttk.Combobox(row1, textvariable=self.v_res, values=["854x480", "1280x720", "1600x900", "1920x1080"], state="readonly", width=12).pack(side="right", padx=6)

        row2 = tk.Frame(d_card, bg=BG_CARD)
        row2.pack(fill="x", pady=6)
        tk.Label(row2, text="FPS:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        tk.Spinbox(row2, from_=10, to=60, textvariable=self.v_fps, width=5).pack(side="right", padx=6)
        tk.Label(row2, text="جودة JPEG:", bg=BG_CARD, fg=TEXT_MAIN).pack(side="right", padx=4)
        tk.Spinbox(row2, from_=30, to=95, textvariable=self.v_qual, width=5).pack(side="right", padx=6)
        tk.Checkbutton(row2, text="السماح بالتحكم بالكمبيوتر باللمس من الهاتف", variable=self.v_touch, bg=BG_CARD, fg=TEXT_MAIN, selectcolor=BG_ELEV, activebackground=BG_CARD).pack(side="right", padx=10)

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
            forward_ports_for_device(dev.serial, self.enqueue_log)
            if self.cfg.general.auto_launch_phone_app:
                request_launch_phone_app(
                    dev.serial,
                    self.cfg.general.phone_package,
                    self.cfg.general.phone_activity,
                    self.enqueue_log,
                )
            if self.cfg.general.auto_connect_on_detect:
                self.engine.start_hid()
        threading.Thread(target=worker, daemon=True).start()

    def action_scan_devices(self):
        def worker():
            devs = list_adb_devices()
            self.root.after(0, lambda: self._update_devices_ui(devs))
            self.enqueue_log(f"[USB] تم الفحص: {len(devs)} جهاز مكتشف.")
        threading.Thread(target=worker, daemon=True).start()

    def action_request_phone_connect(self):
        dev = self._selected_device()
        if dev is None:
            messagebox.showinfo("محول USB", "لم يتم العثور على هاتف متصل بكابل USB. تأكد من تفعيل تصحيح أخطاء USB.")
            return
        if dev.state != "device":
            messagebox.showwarning("محول USB", f"الهاتف ({dev.model}) بحالة: {dev.state}. وافق على نافذة السماح على شاشة الهاتف أولاً.")
            return
        self.cfg.general.preferred_serial = dev.serial
        save_config(self.cfg)
        self.watcher.reset_handled(dev.serial)
        self._on_phone_auto_detected(dev)

    def action_manual_forward(self):
        dev = self._selected_device()
        serial = dev.serial if dev and dev.state == "device" else ""
        threading.Thread(target=forward_ports_for_device, args=(serial, self.enqueue_log), daemon=True).start()

    def _save_general_opts(self):
        self.cfg.general.auto_detect_phone = self.v_auto_detect.get()
        self.cfg.general.auto_launch_phone_app = self.v_auto_launch.get()
        self.cfg.general.auto_connect_on_detect = self.v_auto_connect.get()
        save_config(self.cfg)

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

    def _on_close(self):
        if self.cursor_rescue:
            self.cursor_rescue.shutdown()
        self.watcher.stop()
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
        ),
    )
    rescue.start()
    watcher.start()
    eng.start_hid()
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
        root = tk.Tk()
        UsbHubDesktopApp(root)
        root.mainloop()
    else:
        run_cli()
