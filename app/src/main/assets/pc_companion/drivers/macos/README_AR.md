# تعريفات نظام macOS (`pc_companion/drivers/macos/`)

يحتوي هذا المجلد فقط على ملفات نظام **macOS** عند التصدير من GitHub:
1. **`platform-tools-latest-darwin.zip`** — أداة **ADB** الرسمية من Google.
2. **`install_drivers.sh`** — يفك ضغط حزمة `platform-tools` المرفقة أو يثبتها عبر Homebrew ويجهز `python-tk`.

> **ملاحظة:** لكي يعمل التحكم بالماوس والكيبورد على macOS، فعّل صلاحية **Accessibility** من `System Settings → Privacy & Security → Accessibility`.
