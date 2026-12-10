@echo off
setlocal
title CsCommander - Neue Feature-Branch erstellen

echo.
echo ==========================================
echo   CsCommander - Neue Feature-Branch
echo ==========================================
echo.

REM Sicherstellen, dass die BAT-Datei im Repository-Ordner liegt
git rev-parse --show-toplevel >nul 2>&1
if errorlevel 1 (
    echo FEHLER: Diese BAT-Datei muss im CsCommander-Git-Ordner liegen.
    echo.
    pause
    exit /b 1
)

REM Prüfen, ob ungespeicherte Änderungen vorhanden sind
git diff --quiet
if errorlevel 1 goto DIRTY
git diff --cached --quiet
if errorlevel 1 goto DIRTY
for /f "delims=" %%A in ('git ls-files --others --exclude-standard') do goto DIRTY

REM Auf main wechseln
echo [1/4] Wechsle auf main ...
git switch main
if errorlevel 1 goto ERROR

REM main vom GitHub-Server aktualisieren
echo.
echo [2/4] Aktualisiere main von GitHub ...
git pull --ff-only origin main
if errorlevel 1 goto ERROR

REM Branch-Namen abfragen
echo.
echo [3/4] Namen der neuen Branch eingeben.
echo Beispiel: feature/content-compare
set "BRANCH="
set /p "BRANCH=Branch-Name: "

if not defined BRANCH (
    echo FEHLER: Es wurde kein Branch-Name eingegeben.
    goto ERROR
)

REM Prüfen, ob die Branch lokal oder remote bereits existiert
git show-ref --verify --quiet "refs/heads/%BRANCH%"
if not errorlevel 1 (
    echo FEHLER: Diese Branch existiert bereits lokal.
    goto ERROR
)
git show-ref --verify --quiet "refs/remotes/origin/%BRANCH%"
if not errorlevel 1 (
    echo FEHLER: Diese Branch existiert bereits auf GitHub.
    goto ERROR
)

REM Neue Branch vom aktuellen main erstellen
echo.
echo [4/4] Erstelle neue Branch ...
git switch -c "%BRANCH%"
if errorlevel 1 goto ERROR

REM Neue Branch zu GitHub hochladen und Tracking einrichten
echo.
echo Veröffentliche die Branch auf GitHub ...
git push -u origin "%BRANCH%"
if errorlevel 1 (
    echo.
    echo HINWEIS: Die lokale Branch wurde erstellt, aber nicht erfolgreich
    echo auf GitHub veröffentlicht. Du kannst es später mit diesem Befehl versuchen:
    echo git push -u origin "%BRANCH%"
    pause
    exit /b 1
)

echo.
echo ==========================================
echo   ERFOLG!
echo ==========================================
echo Neue Branch: %BRANCH%
echo Sie basiert auf dem aktuellen main und ist mit GitHub verbunden.
echo.
git branch --show-current
echo.
pause
exit /b 0

:DIRTY
echo FEHLER: Es gibt ungespeicherte, vorgemerkte oder neue Dateien.
echo Bitte zuerst committen oder die Aenderungen anderweitig sichern.
echo Es wurde nichts umgeschaltet oder geloescht.
echo.
git status --short
pause
exit /b 1

:ERROR
echo.
echo Vorgang abgebrochen. Bitte die obige Meldung pruefen.
pause
exit /b 1
