@echo off
chcp 65001 >nul
title محول USB — برنامج الكمبيوتر
echo جاري تشغيل برنامج محول USB على الكمبيوتر...
python "%~dp0usb_hub_pc.py"
pause
