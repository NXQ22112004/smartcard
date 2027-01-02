@echo off
rem Chay toan bo bai kiem thu roi mo bao cao gop trong trinh duyet.
cd /d "%~dp0"
call gradlew.bat cleanTest test --continue
if exist build\bao-cao-kiem-thu\index.html start "" build\bao-cao-kiem-thu\index.html
pause
