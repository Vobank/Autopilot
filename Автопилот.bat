@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo Запускаю админку Автопилота...
echo Откроется в браузере. Это окно можно свернуть.
"%~dp0venv\Scripts\python.exe" "%~dp0admin.py"
pause
