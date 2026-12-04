@echo off
setlocal
title CsCommander
where java >nul 2>nul
if errorlevel 1 (
  echo Java 27 is required. Install JDK 27 and try again.
  pause
  exit /b 1
)
java -jar "%~dp0target\cscommander-0.2.1-beta.jar"
if errorlevel 1 (
  echo.
  echo CsCommander could not be started. Check that the JAR is in the target folder.
  pause
)
