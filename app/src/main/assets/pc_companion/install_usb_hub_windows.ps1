<#
  Mezu Controller X — مثبّت الكمبيوتر التلقائي الشامل لنظام Windows
  يثبّت Python وADB وتعريف ViGEmBus ومكتبات التحكم وبث الشاشة والكاميرا الافتراضية،
  ينسخ جميع ملفات البرنامج إلى %LOCALAPPDATA%\USBHubControl،
  ينشئ اختصاراً على سطح المكتب وفي قائمة ابدأ، ثم يشغّل البرنامج مباشرةً.
#>
$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "   Mezu Controller X — التثبيت التلقائي للبرنامج والتعريفات" -ForegroundColor Cyan
Write-Host "=====================================================" -ForegroundColor Cyan

$InstallDir = Join-Path $env:LOCALAPPDATA "USBHubControl"
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null

# 1) التحقق من صلاحية المسؤول لتثبيت التعريفات (ViGEmBus)
$IsAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $IsAdmin) {
    Write-Host "[!] تنبيه: يُنصح بالتشغيل كمسؤول لتثبيت تعريف ViGEmBus لذراعي Xbox وPlayStation." -ForegroundColor Yellow
}

# 2) تثبيت Python (إن لم يكن مثبتاً) ثم نسخ مجلد تعريفات Windows فقط وتشغيله
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$WinDriversSrc = Join-Path $ScriptDir "drivers\windows"
$WinDriversDst = Join-Path $InstallDir "drivers\windows"
if (Test-Path $WinDriversSrc) {
    New-Item -ItemType Directory -Force -Path $WinDriversDst | Out-Null
    Copy-Item -Path (Join-Path $WinDriversSrc "*") -Destination $WinDriversDst -Recurse -Force
}

$HasWinget = Get-Command winget -ErrorAction SilentlyContinue
if (-not (Get-Command python -ErrorAction SilentlyContinue)) {
    if ($HasWinget) {
        Write-Host "[1/4] جاري تثبيت Python 3..." -ForegroundColor Green
        winget install --id Python.Python.3.12 -e --accept-source-agreements --accept-package-agreements
    } else {
        Write-Host "[!] أداة winget غير متوفرة — ثبّت Python 3 يدوياً." -ForegroundColor Yellow
    }
} else {
    Write-Host "[1/4] Python مثبت مسبقاً ✓" -ForegroundColor Green
}

Write-Host "[2/4] تثبيت تعريفات Windows (ADB + ViGEmBus) من drivers\windows\..." -ForegroundColor Green
$WinDriverScript = Join-Path $WinDriversDst "install_drivers.ps1"
if (Test-Path $WinDriverScript) {
    & powershell -ExecutionPolicy Bypass -File $WinDriverScript -InstallRoot $InstallDir
} elseif ($HasWinget) {
    if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
        winget install --id Google.PlatformTools -e --accept-source-agreements --accept-package-agreements
    }
    winget install --id Nefarius.ViGEmBus -e --accept-source-agreements --accept-package-agreements
}

# تحديث متغيرات البيئة PATH للجلسة الحالية (مع أولوية platform-tools المرفقة)
$LocalAdbDir = Join-Path $WinDriversDst "platform-tools"
$env:Path = [System.Environment]::GetEnvironmentVariable("Path","Machine") + ";" + [System.Environment]::GetEnvironmentVariable("Path","User")
if (Test-Path (Join-Path $LocalAdbDir "adb.exe")) {
    $env:Path = "$LocalAdbDir;$env:Path"
}

# 3) نسخ جميع ملفات البرنامج إلى مجلد التثبيت
Write-Host "[3/4] نسخ ملفات البرنامج إلى $InstallDir..." -ForegroundColor Green
$FilesToCopy = @(
    "usb_hub_pc.py",
    "config.py",
    "cursor_rescue.py",
    "native_mouse.py",
    "background_helper.py",
    "driver_bootstrapper.py",
    "driver_manager.py",
    "pc_updater.py",
    "virtual_display.py",
    "file_bridge_server.py",
    "adb_watcher.py",
    "devices.py",
    "requirements.txt",
    "app_icon.ico",
    "app_icon.png",
    "app_icon_512.png",
    "start_usb_hub.bat",
    "UNINSTALL_WINDOWS.bat",
    "README_AR.md"
)
foreach ($file in $FilesToCopy) {
    $src = Join-Path $ScriptDir $file
    if (Test-Path $src) {
        Copy-Item -Path $src -Destination (Join-Path $InstallDir $file) -Force
    }
}

# 4) تثبيت مكتبات Python
Write-Host "[4/4] جاري تثبيت مكتبات التحكم وبث الشاشة والكاميرا..." -ForegroundColor Green
$ReqPath = Join-Path $InstallDir "requirements.txt"
if (Get-Command python -ErrorAction SilentlyContinue) {
    python -m pip install --upgrade pip | Out-Null
    python -m pip install -r $ReqPath
} else {
    Write-Host "[!] لم يُعثر على python في PATH. أعد تشغيل المثبّت بعد تثبيت Python." -ForegroundColor Red
}

# 5) إنشاء اختصار على سطح المكتب وفي قائمة ابدأ
try {
    $WshShell = New-Object -ComObject WScript.Shell
    $Desktop = [Environment]::GetFolderPath("Desktop")
    $StartMenu = Join-Path ([Environment]::GetFolderPath("Programs")) "Mezu Controller X"
    New-Item -ItemType Directory -Force -Path $StartMenu | Out-Null

    foreach ($ShortcutPath in @(
        (Join-Path $Desktop "Mezu Controller X.lnk"),
        (Join-Path $StartMenu "Mezu Controller X.lnk")
    )) {
        $Shortcut = $WshShell.CreateShortcut($ShortcutPath)
        $Shortcut.TargetPath = Join-Path $InstallDir "start_usb_hub.bat"
        $Shortcut.WorkingDirectory = $InstallDir
        $Shortcut.Description = "Mezu Controller X — مركز التحكم وبث الشاشة والأذرع"
        $IconPath = Join-Path $InstallDir "app_icon.ico"
        if (Test-Path $IconPath) {
            $Shortcut.IconLocation = "$IconPath,0"
        }
        $Shortcut.Save()
    }
    Write-Host "[✓] تم إنشاء الاختصار على سطح المكتب وقائمة ابدأ." -ForegroundColor Cyan
} catch {
    Write-Host "[!] تعذر إنشاء الاختصار: $_" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "اكتمل التثبيت بنجاح داخل: $InstallDir" -ForegroundColor Green
Write-Host "جاري تشغيل Mezu Controller X الآن..." -ForegroundColor Cyan
$MainPy = Join-Path $InstallDir "usb_hub_pc.py"
if ((Test-Path $MainPy) -and (Get-Command python -ErrorAction SilentlyContinue)) {
    Start-Process -FilePath "python" -ArgumentList "`"$MainPy`"" -WorkingDirectory $InstallDir
}
