@echo off
rem ==============================================================================
rem CsCommander starter – builds the latest changes and starts the application.
rem ==============================================================================
echo Baue die neuesten Änderungen ...
mvn clean package -q
if errorlevel 1 (
    echo Build fehlgeschlagen. Drücken Sie eine Taste, um fortzufahren …
    pause >nul
    exit /b 1
)
echo Starte CsCommander …
java -cp "target\cscommander-0.2.2-beta-jar-with-dependencies.jar" com.cscommander.CsCommanderApp