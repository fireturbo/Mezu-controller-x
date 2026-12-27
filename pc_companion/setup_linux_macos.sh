#!/usr/bin/env bash
set -euo pipefail

echo "====================================================="
echo "   Mezu Controller X — تثبيت برنامج الكمبيوتر (Linux / macOS)"
echo "====================================================="

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INSTALL_DIR="$HOME/.local/share/usb-hub-control"
BIN_DIR="$HOME/.local/bin"
mkdir -p "$INSTALL_DIR" "$BIN_DIR"

# 1) تحديد النظام ونسخ مجلد التعريفات الخاص به فقط ثم تثبيته
if [[ "$(uname)" == "Darwin" ]]; then
  OS_KEY="macos"
else
  OS_KEY="linux"
fi

if [[ -d "$SCRIPT_DIR/drivers/$OS_KEY" ]]; then
  mkdir -p "$INSTALL_DIR/drivers/$OS_KEY"
  cp -rf "$SCRIPT_DIR/drivers/$OS_KEY/"* "$INSTALL_DIR/drivers/$OS_KEY/"
  if [[ -f "$INSTALL_DIR/drivers/$OS_KEY/install_drivers.sh" ]]; then
    chmod +x "$INSTALL_DIR/drivers/$OS_KEY/install_drivers.sh"
    bash "$INSTALL_DIR/drivers/$OS_KEY/install_drivers.sh"
  fi
fi

# 2) نسخ جميع ملفات البرنامج
for f in usb_hub_pc.py config.py driver_manager.py driver_bootstrapper.py pc_updater.py virtual_display.py file_bridge_server.py adb_watcher.py devices.py cursor_rescue.py native_mouse.py background_helper.py requirements.txt README_AR.md app_icon.png app_icon_512.png app_icon.ico; do
  if [[ -f "$SCRIPT_DIR/$f" ]]; then
    cp -f "$SCRIPT_DIR/$f" "$INSTALL_DIR/$f"
  fi
done

# 3) تثبيت مكتبات Python
python3 -m pip install --upgrade pip || true
python3 -m pip install --break-system-packages -r "$INSTALL_DIR/requirements.txt" || python3 -m pip install -r "$INSTALL_DIR/requirements.txt"

# 4) إنشاء أمر التشغيل usb-hub-control
cat > "$BIN_DIR/usb-hub-control" <<EOF
#!/usr/bin/env bash
exec python3 "$INSTALL_DIR/usb_hub_pc.py" "\$@"
EOF
chmod +x "$BIN_DIR/usb-hub-control"

# 5) إنشاء اختصار تطبيق وأيقونة على Linux + ملاحظة صلاحية /dev/uinput لمؤشر الماوس الحقيقي
if [[ "$(uname)" == "Linux" ]]; then
  mkdir -p "$HOME/.local/share/applications" "$HOME/.local/share/icons/hicolor/512x512/apps" "$HOME/.local/share/icons/hicolor/256x256/apps"
  if [[ -f "$INSTALL_DIR/app_icon_512.png" ]]; then
    cp -f "$INSTALL_DIR/app_icon_512.png" "$HOME/.local/share/icons/hicolor/512x512/apps/usb-hub-control.png"
  fi
  if [[ -f "$INSTALL_DIR/app_icon.png" ]]; then
    cp -f "$INSTALL_DIR/app_icon.png" "$HOME/.local/share/icons/hicolor/256x256/apps/usb-hub-control.png"
  fi
  cat > "$HOME/.local/share/applications/usb-hub-control.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Mezu Controller X
Comment=Mezu Controller X — مركز التحكم وبث الشاشة والأذرع
Exec=$BIN_DIR/usb-hub-control
Icon=usb-hub-control
Terminal=false
Categories=Utility;HardwareSettings;
EOF
  if [[ ! -w /dev/uinput ]]; then
    echo ""
    echo "[!] لتفعيل فأرة USB الحقيقية بالنواة على Linux (X11 و Wayland)، نفّذ مرة واحدة ثم أعد تسجيل الدخول:"
    echo "    echo 'KERNEL==\"uinput\", MODE=\"0660\", GROUP=\"input\", OPTIONS+=\"static_node=uinput\"' | sudo tee /etc/udev/rules.d/99-usb-hub-uinput.rules"
    echo "    sudo udevadm control --reload-rules && sudo udevadm trigger && sudo usermod -aG input \"\$USER\""
  fi
fi

echo ""
echo "[✓] اكتمل التثبيت بنجاح داخل: $INSTALL_DIR"
echo "لتشغيل البرنامج: $BIN_DIR/usb-hub-control"
echo "للتشغيل في الخلفية: $BIN_DIR/usb-hub-control --background"
