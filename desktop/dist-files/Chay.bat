@echo off
cd /d "%~dp0"
where javaw >nul 2>nul
if errorlevel 1 (
  echo Chua cai Java. Hay cai JDK/JRE 17 tro len roi chay lai.
  pause
  exit /b 1
)
start "" javaw --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -jar RemoteDesktop.jar
