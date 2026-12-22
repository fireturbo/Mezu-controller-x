@echo off
chcp 65001 >nul
title إلغاء تثبيت محول USB
echo جاري إزالة برنامج محول USB من الكمبيوتر...
set "INSTALL_DIR=%LOCALAPPDATA%\USBHubControl"
del "%USERPROFILE%\Desktop\USB Hub Control.lnk" 2>nul
rmdir /s /q "%APPDATA%\Microsoft\Windows\Start Menu\Programs\USB Hub Control" 2>nul
if exist "%INSTALL_DIR%" rmdir /s /q "%INSTALL_DIR%"
echo تمت إزالة البرنامج بنجاح. (بقيت تعريفات النظام مثل Python وADB وViGEmBus كما هي).
pause
