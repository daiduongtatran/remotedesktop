@echo off
cd /d "%~dp0"
java --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -cp out app.Main
