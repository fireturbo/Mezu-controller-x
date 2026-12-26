@echo off
chcp 65001 >nul
title إلغاء تثبيت Mezu Controller X
echo جاري إزالة برنامج Mezu Controller X من الكمبيوتر...
set "INSTALL_DIR=%LOCALAPPDATA%\USBHubControl"
del "%USERPROFILE%\Desktop\Mezu Controller X.lnk" 2>nul
rmdir /s /q "%APPDATA%\Microsoft\Windows\Start Menu\Programs\Mezu Controller X" 2>nul
del "%USERPROFILE%\Desktop\USB Hub Control.lnk" 2>nul
rmdir /s /q "%APPDATA%\Microsoft\Windows\Start Menu\Programs\USB Hub Control" 2>nul
if exist "%INSTALL_DIR%" rmdir /s /q "%INSTALL_DIR%"
echo تمت إزالة البرنامج بنجاح. (بقيت تعريفات النظام مثل Python وADB وViGEmBus كما هي).
pause
