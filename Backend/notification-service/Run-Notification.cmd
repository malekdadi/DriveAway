@echo off
setlocal
cd /d "%~dp0"

if not defined PORT set PORT=8088
if not defined EUREKA_SERVER_URL set EUREKA_SERVER_URL=http://localhost:8761/eureka/

echo Starting DriveAway Notification Service (Flask + MongoDB) on port %PORT%...
if exist ".venv\Scripts\python.exe" (
    ".venv\Scripts\python.exe" app.py
) else (
    uv run --python 3.12 --with-requirements requirements.txt python app.py
)
