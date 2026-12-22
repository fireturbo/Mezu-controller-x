#!/usr/bin/env bash
set -euo pipefail

DRIVERS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
echo "[LINUX-DRIVERS] فحص وتثبيت تعريفات وصلاحيات نظام Linux..."

# 1) فك ضغط حزمة ADB المرفقة محلياً إن وجدت
ZIP_FILE="$(find "$DRIVERS_DIR" -maxdepth 1 -name "platform-tools*.zip" | head -n 1 || true)"
if [[ -n "$ZIP_FILE" && ! -f "$DRIVERS_DIR/platform-tools/adb" ]]; then
  echo "  [+] فك ضغط حزمة ADB المرفقة: $(basename "$ZIP_FILE")"
  unzip -qo "$ZIP_FILE" -d "$DRIVERS_DIR" || true
  chmod +x "$DRIVERS_DIR/platform-tools/adb" 2>/dev/null || true
fi

# 2) تثبيت أي حزم .deb محلية مرفقة في المجلد
if command -v dpkg >/dev/null 2>&1; then
  shopt -s nullglob
  DEBS=("$DRIVERS_DIR"/*.deb)
  if (( ${#DEBS[@]} > 0 )); then
    echo "  [+] تثبيت حزم .deb المحلية..."
    sudo dpkg -i "${DEBS[@]}" || sudo apt-get install -f -y || true
  fi
fi

# 3) تثبيت حزم النظام المطلوبة (تشمل v4l2loopback للكاميرا الافتراضية)
if command -v apt-get >/dev/null 2>&1; then
  sudo apt-get update -y || true
  sudo apt-get install -y python3 python3-pip python3-tk adb v4l2loopback-dkms xdotool unzip || true
elif command -v dnf >/dev/null 2>&1; then
  sudo dnf install -y python3 python3-pip python3-tkinter android-tools xdotool unzip || true
elif command -v pacman >/dev/null 2>&1; then
  sudo pacman -S --noconfirm python python-pip tk android-tools xdotool unzip || true
fi

# 4) تثبيت قواعد udev لصلاحيات USB و /dev/uinput بدون روت
if [[ -f "$DRIVERS_DIR/99-usb-hub-control.rules" ]] && [[ -d /etc/udev/rules.d ]]; then
  echo "  [+] تثبيت قواعد udev (99-usb-hub-control.rules)..."
  sudo cp -f "$DRIVERS_DIR/99-usb-hub-control.rules" /etc/udev/rules.d/99-usb-hub-control.rules || true
  sudo udevadm control --reload-rules 2>/dev/null || true
  sudo udevadm trigger 2>/dev/null || true
  sudo modprobe uinput 2>/dev/null || true
  sudo modprobe v4l2loopback 2>/dev/null || true
fi

echo "[LINUX-DRIVERS] اكتمل إعداد تعريفات وصلاحيات Linux."
