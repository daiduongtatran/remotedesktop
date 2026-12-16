@echo off
cd /d "%~dp0"
if not exist out mkdir out
(dir /s /b src\*.java & dir /s /b ..\shared\src\*.java) > sources.txt
javac --release 17 -encoding UTF-8 -d out @sources.txt
set ERR=%ERRORLEVEL%
del sources.txt
if %ERR% neq 0 (echo Bien dich THAT BAI & exit /b %ERR%)
echo Bien dich thanh cong.
