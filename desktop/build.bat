@echo off
cd /d "%~dp0"
if not exist out mkdir out
(dir /s /b src\*.java & dir /s /b ..\shared\src\*.java) > sources.txt
javac --release 17 -encoding UTF-8 -d out @sources.txt
set ERR=%ERRORLEVEL%
del sources.txt
if %ERR% neq 0 (echo Bien dich THAT BAI & exit /b %ERR%)

rem Phan bat phim Windows (Win, Alt+Tab): can JDK 22 tro len. Khong co thi bo qua, app van chay.
javac --release 22 -encoding UTF-8 -cp out -d out native\winhook\WindowsKeyHook.java >nul 2>nul
if errorlevel 1 (
    echo Luu y: khong bien dich duoc phan bat phim Windows ^(can JDK 22 tro len^). App van chay, nhung khong bat duoc phim Windows/Alt+Tab.
) else (
    echo Da bien dich phan bat phim Windows.
)
echo Bien dich thanh cong.
exit /b 0
