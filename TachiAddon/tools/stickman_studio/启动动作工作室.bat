@echo off
chcp 65001 >nul
python "%~dp0studio_server.py" --open
if errorlevel 1 pause
