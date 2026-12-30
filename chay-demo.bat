@echo off
rem Mo hop the ao va phan mem can tin. Lan dau can mang de tai Gradle va JavaFX.
cd /d "%~dp0"
call gradlew.bat -q installDist
if errorlevel 1 (
    echo.
    echo Build bi loi, xem dong bao loi o tren.
    echo Neu cua so card-host cu dang mo thi tat no di roi chay lai.
    pause
    exit /b 1
)
start "card-host - hop the ao, de nguyen cua so nay" cmd /k card-host\build\install\card-host\bin\card-host.bat
timeout /t 3 /nobreak >nul
start "" /min cmd /c canteen-desktop\build\install\canteen-desktop\bin\canteen-desktop.bat
