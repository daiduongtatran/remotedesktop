@echo off
net session >nul 2>nul
if errorlevel 1 (
  echo Hay bam chuot phai file nay, chon "Run as administrator".
  pause
  exit /b 1
)
netsh advfirewall firewall delete rule name="Remote Desktop TCP" >nul 2>nul
netsh advfirewall firewall delete rule name="Remote Desktop UDP" >nul 2>nul
netsh advfirewall firewall add rule name="Remote Desktop TCP" dir=in action=allow protocol=TCP localport=5000 profile=any
netsh advfirewall firewall add rule name="Remote Desktop UDP" dir=in action=allow protocol=UDP localport=5001 profile=any
echo Da mo cong TCP 5000 va UDP 5001.
pause
