<#
  محول USB — مثبّت الكمبيوتر التلقائي لنظام Windows
  يثبت المتطلبات والتعريفات اللازمة، ينسخ البرنامج إلى %LOCALAPPDATA%\USBHubControl،
  ينشئ اختصاراً على سطح المكتب، ثم يشغّل البرنامج مباشرةً.
#>
$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "   محول USB — تثبيت برنامج الكمبيوتر والتعريفات" -ForegroundColor Cyan
Write-Host "=====================================================" -ForegroundColor Cyan

$InstallDir = Join-Path $env:LOCALAPPDATA "USBHubControl"
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null

# 1) التحقق من صلاحية المسؤول لتثبيت التعريفات (ViGEmBus)
$IsAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $IsAdmin) {
    Write-Host "[!] تنبيه: يُنصح بالتشغيل كمسؤول لتثبيت تعريف ViGEmBus لذراعي Xbox وPlayStation." -ForegroundColor Yellow
}

# 2) التحقق من winget وتثبيت Python و ADB و ViGEmBus تلقائياً
$HasWinget = Get-Command winget -ErrorAction SilentlyContinue
if ($HasWinget) {
    if (-not (Get-Command python -ErrorAction SilentlyContinue)) {
        Write-Host "[1/4] جاري تثبيت Python 3..." -ForegroundColor Green
        winget install --id Python.Python.3.12 -e --accept-source-agreements --accept-package-agreements
    } else {
        Write-Host "[1/4] Python مثبت مسبقاً ✓" -ForegroundColor Green
    }

    if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
        Write-Host "[2/4] جاري تثبيت Android Platform Tools (ADB)..." -ForegroundColor Green
        winget install --id Google.PlatformTools -e --accept-source-agreements --accept-package-agreements
    } else {
        Write-Host "[2/4] ADB مثبت مسبقاً ✓" -ForegroundColor Green
    }

    Write-Host "[3/4] جاري تثبيت تعريف ViGEmBus لذراعي Xbox وPlayStation..." -ForegroundColor Green
    winget install --id Nefarius.ViGEmBus -e --accept-source-agreements --accept-package-agreements
} else {
    Write-Host "[!] أداة winget غير متوفرة — تأكد من تثبيت Python وADB وViGEmBus يدوياً." -ForegroundColor Yellow
}

# تحديث متغيرات البيئة PATH للجلسة الحالية
$env:Path = [System.Environment]::GetEnvironmentVariable("Path","Machine") + ";" + [System.Environment]::GetEnvironmentVariable("Path","User")

# 3) نسخ ملفات البرنامج إلى مجلد التثبيت
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
foreach ($file in @("usb_hub_pc.py", "requirements.txt", "start_usb_hub.bat", "README_AR.md")) {
    $src = Join-Path $ScriptDir $file
    if (Test-Path $src) {
        Copy-Item -Path $src -Destination (Join-Path $InstallDir $file) -Force
    }
}

# 4) تثبيت مكتبات Python
Write-Host "[4/4] جاري تثبيت مكتبات التحكم وبث الشاشة..." -ForegroundColor Green
$ReqPath = Join-Path $InstallDir "requirements.txt"
if (Get-Command python -ErrorAction SilentlyContinue) {
    python -m pip install --upgrade pip | Out-Null
    python -m pip install -r $ReqPath
} else {
    Write-Host "[!] لم يُعثر على python في PATH. أعد فتح المثبّت بعد تثبيت Python." -ForegroundColor Red
}

# 5) إنشاء اختصار على سطح المكتب
try {
    $Desktop = [Environment]::GetFolderPath("Desktop")
    $ShortcutPath = Join-Path $Desktop "USB Hub Control.lnk"
    $WshShell = New-Object -ComObject WScript.Shell
    $Shortcut = $WshShell.CreateShortcut($ShortcutPath)
    $Shortcut.TargetPath = Join-Path $InstallDir "start_usb_hub.bat"
    $Shortcut.WorkingDirectory = $InstallDir
    $Shortcut.Description = "محول USB — برنامج التحكم وبث الشاشة"
    $Shortcut.Save()
    Write-Host "[✓] تم إنشاء اختصار على سطح المكتب: USB Hub Control.lnk" -ForegroundColor Cyan
} catch {
    Write-Host "[!] تعذر إنشاء اختصار سطح المكتب: $_" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "اكتمل التثبيت بنجاح داخل: $InstallDir" -ForegroundColor Green
Write-Host "جاري تشغيل محول USB الآن..." -ForegroundColor Cyan
$MainPy = Join-Path $InstallDir "usb_hub_pc.py"
if ((Test-Path $MainPy) -and (Get-Command python -ErrorAction SilentlyContinue)) {
    Start-Process -FilePath "python" -ArgumentList "`"$MainPy`"" -WorkingDirectory $InstallDir
}
