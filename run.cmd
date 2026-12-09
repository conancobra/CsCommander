@echo off
setlocal

:: CsCommander mit dem jpackage-gebildeten Icon starten.
:: Die CsCommander.exe enthält das neue schwarze "CsC"-Icon von links bis rechts.
:: Nutzung: einfacher als Java-Code-Modifikation und zeigt garantiert das neue Icon.
set "APP_DIR=%~dp0CsCommander"
if exist "%APP_DIR%\CsCommander.exe" (
  call "%APP_DIR%\CsCommander.exe"
  exit /b %errorlevel%
)

:: Fallback: Ursprünglicher Java-Start, falls exe nicht gefunden
java -cp .\target\cscommander-0.2.2-beta-jar-with-dependencies.jar com.cscommander.Launcher