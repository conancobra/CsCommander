@echo off
setlocal
set "APP=%~dp0target\CsCommander\bin\CsCommander.bat"
if not exist "%APP%" (
  echo CsCommander runtime not found.
  echo First build it with: mvn clean verify javafx:jlink
  pause
  exit /b 1
)
call "%APP%"
