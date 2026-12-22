#!/usr/bin/env bash
set -euo pipefail

echo "====================================================="
echo "   محول USB — تثبيت برنامج الكمبيوتر (Linux / macOS)"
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
for f in usb_hub_pc.py config.py driver_manager.py adb_watcher.py devices.py requirements.txt README_AR.md; do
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

# 5) إنشاء اختصار تطبيق على Linux
if [[ "$(uname)" == "Linux" ]]; then
  mkdir -p "$HOME/.local/share/applications"
  cat > "$HOME/.local/share/applications/usb-hub-control.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=USB Hub Control
Comment=محول USB — مركز التحكم وبث الشاشة والأذرع
Exec=$BIN_DIR/usb-hub-control
Terminal=false
Categories=Utility;HardwareSettings;
EOF
fi

echo ""
echo "[✓] اكتمل التثبيت بنجاح داخل: $INSTALL_DIR"
echo "لتشغيل البرنامج: $BIN_DIR/usb-hub-control"
