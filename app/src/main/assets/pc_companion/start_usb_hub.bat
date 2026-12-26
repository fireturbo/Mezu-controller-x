@echo off
chcp 65001 >nul
title Mezu Controller X — برنامج الكمبيوتر
echo جاري تشغيل برنامج Mezu Controller X على الكمبيوتر...
python "%~dp0usb_hub_pc.py"
pause
