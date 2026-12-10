@echo off
rem ==============================================================================
rem CsCommander Portable – Launcher for Windows
rem ==============================================================================
rem Ensure we use the bundled JAR and a stable working directory.
rem ---------------------------------------------------------------
rem This launcher assumes:
rem   - CsCommander.jar is in the same directory as this batch file
rem   - A compatible JDK/JRE is available on the system PATH
rem ---------------------------------------------------------------

set "SCRIPT_DIR=%~dp0"
set "APP_DIR=%SCRIPT_DIR%"

rem Change to the application directory so relative resources (e.g. intro.mp4, cscommander.css)
rem resolve correctly when the JAR is extracted or run from this folder.
cd /d "%APP_DIR%"

rem Verify the JAR exists
if not exist "CsCommander.jar" (
    echo Fehler: CsCommander.jar wurde nicht gefunden.
    echo Erwartet im Verzeichnis: %APP_DIR%
    pause
    exit /b 1
)

rem Verify Java is available
java -version >nul 2>&1
if errorlevel 1 (
    echo Es wurde kein JDK/JRE gefunden, das von der PATH-Umgebungsvariable erkannt wird.
    echo Bitte installieren Sie Java 17 oder höher, oder legen Sie einen eigenen JRE-Bereich fest.
    pause
    exit /b 1
)

rem Run the application
rem The main class is com.cscommander.Launcher (defined in pom.xml javafx-maven-plugin configuration)
java -cp "CsCommander.jar" com.cscommander.Launcher %*
