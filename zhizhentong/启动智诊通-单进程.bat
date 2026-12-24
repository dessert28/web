@echo off
REM ============================================================
REM  Zhidao single-process launcher (Windows)
REM
REM  Builds frontend/dist, then starts Spring Boot on :8080.
REM  Spring Boot serves both the SPA and /api from one process,
REM  like the jsj2434 project.
REM
REM  All real logic lives in scripts\start.ps1 -Single.
REM ============================================================

setlocal
cd /d "%~dp0"

where powershell >nul 2>&1
if errorlevel 1 (
    echo.
    echo [ERROR] PowerShell not found.
    echo         This launcher needs Windows PowerShell 5.1 or later.
    echo.
    pause
    exit /b 1
)

if not exist "scripts\start.ps1" (
    echo.
    echo [ERROR] scripts\start.ps1 is missing.
    echo         Make sure the project was not partially copied.
    echo.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\start.ps1" -Single

if errorlevel 1 (
    echo.
    echo [ERROR] Launcher exited with an error. See messages above.
    echo.
    pause
)

endlocal
