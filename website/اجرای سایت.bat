@echo off
chcp 65001 >nul
title MoonGate - اجرای سایت
cd /d "%~dp0"

echo.
echo ====================================
echo   MoonGate - در حال اجرای سایت
echo ====================================
echo.

REM اگر پوشه node_modules نبود، اول نصب کن
if not exist "node_modules" (
    echo نصب وابسته‌ها برای اولین بار... کمی صبر کنید.
    call npm install
    if errorlevel 1 (
        echo.
        echo خطا در نصب. مطمئن شوید Node.js نصب است.
        pause
        exit /b 1
    )
)

REM سایت را بعد از چند ثانیه توی مرورگر باز کن
start "" /min cmd /c "timeout /t 4 >nul & start http://localhost:4321/"

echo سایت روی نشانی زیر باز می‌شود:
echo    http://localhost:4321/
echo.
echo برای بستن سایت این پنجره را ببندید یا Ctrl+C بزنید.
echo.

call npm run dev

pause
