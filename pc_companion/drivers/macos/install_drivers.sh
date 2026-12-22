#!/usr/bin/env bash
set -euo pipefail

DRIVERS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
echo "[MACOS-DRIVERS] فحص وتثبيت أدوات نظام macOS..."

ZIP_FILE="$(find "$DRIVERS_DIR" -maxdepth 1 -name "platform-tools*.zip" | head -n 1 || true)"
if [[ -n "$ZIP_FILE" && ! -f "$DRIVERS_DIR/platform-tools/adb" ]]; then
  echo "  [+] فك ضغط حزمة ADB المرفقة: $(basename "$ZIP_FILE")"
  unzip -qo "$ZIP_FILE" -d "$DRIVERS_DIR" || true
  chmod +x "$DRIVERS_DIR/platform-tools/adb" 2>/dev/null || true
elif ! command -v adb >/dev/null 2>&1 && [[ ! -f "$DRIVERS_DIR/platform-tools/adb" ]]; then
  if command -v brew >/dev/null 2>&1; then
    echo "  [+] تثبيت android-platform-tools عبر Homebrew..."
    brew install --cask android-platform-tools || true
  else
    echo "  [!] لم يُعثر على Homebrew ولا على ملف platform-tools محلي."
  fi
fi

if command -v brew >/dev/null 2>&1; then
  brew list python-tk >/dev/null 2>&1 || brew install python-tk || true
fi

echo ""
echo "[!] تذكير macOS: لعمل الماوس والكيبورد، فعّل صلاحية Accessibility للتطبيق/Terminal من:"
echo "    System Settings -> Privacy & Security -> Accessibility"
echo "[MACOS-DRIVERS] اكتمل إعداد macOS."
