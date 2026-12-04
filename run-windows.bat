@echo off
setlocal
set "APP=%~dp0target\CsCommander\bin\CsCommander.exe"
if not exist "%APP%" (
  echo CsCommander runtime not found.
  echo First build it with: mvn clean verify javafx:jlink
  pause
  exit /b 1
)
start "" "%APP%"
