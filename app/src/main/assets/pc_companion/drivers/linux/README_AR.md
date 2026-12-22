# تعريفات نظام Linux (`pc_companion/drivers/linux/`)

يحتوي هذا المجلد فقط على تعريفات وملفات صلاحيات نظام **Linux** عند التصدير من GitHub:
1. **`platform-tools-latest-linux.zip`** — أداة **ADB** الرسمية من Google.
2. **`99-usb-hub-control.rules`** — قواعد `udev` لمنح صلاحيات USB و`/dev/uinput` دون تشغيل البرنامج بصلاحية `root`.
3. **`install_drivers.sh`** — يثبّت الحزم المحلية وقواعد `udev` و`v4l2loopback` للكاميرا الافتراضية تلقائياً.
