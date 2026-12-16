@echo off
cd /d "%~dp0"
call "%~dp0build.bat" || exit /b 1
if exist dist rmdir /s /q dist
mkdir dist
jar --create --file dist\RemoteDesktop.jar --main-class app.Main --manifest manifest.txt -C out .
if errorlevel 1 (echo Dong goi THAT BAI & exit /b 1)
copy /y dist-files\*.bat dist\ >nul
echo Xong. Chep ca thu muc desktop\dist sang may khac, chay Chay.bat.
