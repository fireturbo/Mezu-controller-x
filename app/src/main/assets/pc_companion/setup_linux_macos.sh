#!/usr/bin/env bash
set -e

echo "====================================================="
echo "  محول USB — مثبّت Linux / macOS التلقائي"
echo "====================================================="

INSTALL_DIR="$HOME/.local/share/usb-hub-control"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$INSTALL_DIR"

cp "$SCRIPT_DIR/usb_hub_pc.py" "$SCRIPT_DIR/requirements.txt" "$SCRIPT_DIR/README_AR.md" "$INSTALL_DIR/" 2>/dev/null || true

if ! command -v adb >/dev/null 2>&1; then
  echo "[!] أداة adb غير مثبتة. ثبّتها عبر:"
  echo "    Ubuntu/Debian: sudo apt install -y adb python3-venv python3-tk"
  echo "    macOS: brew install android-platform-tools python-tk"
fi

echo "[1/2] إنشاء بيئة Python افتراضية وتثبيت المكتبات..."
python3 -m venv "$INSTALL_DIR/.venv"
"$INSTALL_DIR/.venv/bin/pip" install --upgrade pip
"$INSTALL_DIR/.venv/bin/pip" install pynput mss Pillow opencv-python numpy || true

echo "[2/2] إنشاء أمر تشغيل سريع..."
BIN_DIR="$HOME/.local/bin"
mkdir -p "$BIN_DIR"
cat > "$BIN_DIR/usb-hub-control" <<EOF
#!/usr/bin/env bash
exec "$INSTALL_DIR/.venv/bin/python" "$INSTALL_DIR/usb_hub_pc.py" "\$@"
EOF
chmod +x "$BIN_DIR/usb-hub-control"

echo "✓ اكتمل التثبيت! شغّل البرنامج بالأمر: usb-hub-control"
