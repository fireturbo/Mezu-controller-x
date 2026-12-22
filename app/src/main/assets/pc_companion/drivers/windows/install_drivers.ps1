<#
  مثبّت تعريفات Windows فقط (يستخدم الملفات المحلية المرفقة داخل drivers\windows\ أولاً دون إنترنت،
  وفي حال عدم وجود ملف معين يتحول تلقائياً للتنزيل الرسمي أو winget).
#>
param(
    [string]$InstallRoot = (Join-Path $env:LOCALAPPDATA "USBHubControl")
)
$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$DriversDir = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "[WIN-DRIVERS] فحص وتثبيت تعريفات نظام Windows..." -ForegroundColor Cyan

# 1) Android Platform Tools (ADB)
$TargetPlatformTools = Join-Path $DriversDir "platform-tools"
$LocalAdbZip = Get-ChildItem -Path $DriversDir -Filter "platform-tools*.zip" -ErrorAction SilentlyContinue | Select-Object -First 1
if ($LocalAdbZip) {
    Write-Host "  [+] فك ضغط حزمة ADB المرفقة: $($LocalAdbZip.Name)" -ForegroundColor Green
    if (-not (Test-Path (Join-Path $TargetPlatformTools "adb.exe"))) {
        Expand-Archive -Path $LocalAdbZip.FullName -DestinationPath $DriversDir -Force
    }
} elseif (-not (Test-Path (Join-Path $TargetPlatformTools "adb.exe")) -and -not (Get-Command adb -ErrorAction SilentlyContinue)) {
    if (Get-Command winget -ErrorAction SilentlyContinue) {
        Write-Host "  [+] تثبيت ADB عبر winget..." -ForegroundColor Green
        winget install --id Google.PlatformTools -e --accept-source-agreements --accept-package-agreements
    }
} else {
    Write-Host "  [✓] ADB جاهز." -ForegroundColor Green
}

# Add bundled platform-tools to user PATH if present
if (Test-Path (Join-Path $TargetPlatformTools "adb.exe")) {
    $env:Path = "$TargetPlatformTools;$env:Path"
}

# 2) ViGEmBus Driver (Xbox 360 & PlayStation DS4)
$vbQuery = sc.exe query ViGEmBus 2>&1 | Out-String
if ($vbQuery -match "RUNNING|STOPPED|STATE") {
    Write-Host "  [✓] تعريف ViGEmBus مثبت مسبقاً." -ForegroundColor Green
} else {
    $LocalViGEm = Get-ChildItem -Path $DriversDir -Filter "ViGEmBus*.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $LocalViGEm) {
        $LocalViGEm = Get-ChildItem -Path $DriversDir -Filter "ViGEmBus*.msi" -ErrorAction SilentlyContinue | Select-Object -First 1
    }
    if ($LocalViGEm) {
        Write-Host "  [+] تثبيت تعريف ViGEmBus المرفق: $($LocalViGEm.Name)" -ForegroundColor Green
        if ($LocalViGEm.Extension -ieq ".msi") {
            Start-Process -FilePath "msiexec.exe" -ArgumentList "/i `"$($LocalViGEm.FullName)`" /qn /norestart" -Verb RunAs -Wait
        } else {
            Start-Process -FilePath $LocalViGEm.FullName -ArgumentList "/quiet /norestart" -Verb RunAs -Wait
        }
    } elseif (Get-Command winget -ErrorAction SilentlyContinue) {
        Write-Host "  [+] تثبيت تعريف ViGEmBus عبر winget..." -ForegroundColor Green
        winget install --id Nefarius.ViGEmBus -e --accept-source-agreements --accept-package-agreements
    } else {
        Write-Host "  [!] لم يُعثر على مثبّت ViGEmBus محلياً ولا على winget — نزّله من drivers_manifest.json." -ForegroundColor Yellow
    }
}
Write-Host "[WIN-DRIVERS] اكتملت معالجة تعريفات Windows." -ForegroundColor Cyan
