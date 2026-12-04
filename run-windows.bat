@echo off
setlocal
echo Starting CsCommander pilot...
java -version
if errorlevel 1 (
  echo Java 27 is required. Install JDK 27 and try again.
  pause
  exit /b 1
)
mvn -version
if errorlevel 1 (
  echo Maven 3.9 or newer is required. Install Maven and try again.
  pause
  exit /b 1
)
call mvn --batch-mode javafx:run
if errorlevel 1 pause
