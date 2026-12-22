# تعريفات نظام Windows (`pc_companion/drivers/windows/`)

يحتوي هذا المجلد فقط على التعريفات الخاصة بنظام **Windows** عند التصدير من GitHub:
1. **`ViGEmBus_1.22.0_x64_x86_arm64.exe`** — تعريف نواة Windows لتشغيل ذراعي **Xbox 360** و**PlayStation DualShock 4** كأجهزة حقيقية داخل الألعاب و`joy.cpl`.
2. **`platform-tools-latest-windows.zip`** — أداة **ADB** الرسمية من Google للتعرف التلقائي على الهاتف وفتح أنفاق USB.
3. **`install_drivers.ps1`** — يثبّت الملفات المرفقة محلياً دون الحاجة للإنترنت أولاً، ثم يعتمد على `winget` فقط إذا كان أحد الملفات ناقصاً.

> **ملاحظة:** يقوم وورك فلو GitHub Actions (`build-pc-companion.yml`) بتنزيل الملفين الرسميين تلقائياً ووضعهما داخل هذا المجلد فقط داخل حزمة `usb-hub-pc-windows.zip`.
