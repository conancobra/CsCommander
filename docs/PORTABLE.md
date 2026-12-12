# Portable Windows-Version (BAT + JAR)

CsCommander wird für die lokale portable Auslieferung als Ordner mit einer
Windows-Stapeldatei und einem Fat JAR ausgeliefert:

```text
CsCommanderPortable/
├─ CsCommander.bat
└─ CsCommander.jar
```

Die BAT startet die Anwendung mit `javaw`, damit nach dem Start kein
Konsolenfenster offen bleibt. Beim Doppelklick kann kurz ein CMD-Fenster
aufblitzen; das ist bei dieser Startvariante nicht vollständig vermeidbar.

> Die portable Version enthält **keine** Java-Runtime. Auf dem Zielrechner muss
> Java 27 oder neuer installiert sein und `javaw` im `PATH` liegen.

---

## 1. Voraussetzungen

- Windows 10/11 (x64)
- JDK/JRE 27+ mit `javaw.exe`
- Optional: VLC 3.x für AVI/MPG/WMV/ASF-Wiedergabe

Prüfen:

```powershell
java -version
where.exe javaw
```

`java -version` muss eine Version 27 oder höher melden.

---

## 2. Portable Version bauen

Im Projektverzeichnis (dort, wo `pom.xml` liegt):

```powershell
mvn --batch-mode clean package
```

Anschließend das erzeugte Fat JAR kopieren:

```powershell
Copy-Item `
  target\cscommander-0.2.2-beta-jar-with-dependencies.jar `
  CsCommanderPortable\CsCommander.jar `
  -Force
```

Die BAT bleibt unverändert. Optional ZIP erzeugen:

```powershell
Compress-Archive `
  -Path CsCommanderPortable\* `
  -DestinationPath CsCommanderPortable.zip `
  -Force
```

`CsCommanderPortable/` und `CsCommanderPortable.zip` sind bewusst in
`.gitignore` eingetragen. Sie sind Build-Artefakte und gehören nicht ins
Repository.

---

## 3. Inhalt der BAT

`CsCommanderPortable/CsCommander.bat`:

```bat
@echo off
setlocal
set "SCRIPT_DIR=%~dp0"
cd /d "%SCRIPT_DIR%"
if not exist "CsCommander.jar" (
    echo Error: CsCommander.jar was not found.
    pause
    exit /b 1
)
where javaw >nul 2>&1
if errorlevel 1 (
    echo Error: Java ^(javaw^) was not found. Install Java 27 or newer.
    pause
    exit /b 1
)
start "" javaw -cp "CsCommander.jar" com.cscommander.Launcher %*
```

Eigenschaften:

- wechselt in den Ordner der BAT,
- prüft JAR und `javaw`,
- startet asynchron über `start ""`,
- übergibt Kommandozeilenargumente an die Anwendung,
- zeigt bei Fehlern eine Meldung und wartet auf eine Taste.

Der Einstiegspunkt ist `com.cscommander.Launcher`, nicht direkt
`CsCommanderApp`. Das ist der stabile Launcher für paketierte Anwendungen.

---

## 4. Starten

1. `CsCommanderPortable\CsCommander.bat` doppelklicken.
2. Beim ersten Start öffnet sich das Hauptfenster; ein Intro-Video wird nur
   abgespielt, wenn eine passende `intro.mp4` vorhanden ist.
3. Die Einstellungen werden im Windows-Benutzerprofil gespeichert, nicht im
   Portable-Ordner.

---

## 5. Einstellungen und Daten

Java Preferences liegen unter dem Benutzerprofil, auf Windows typischerweise
unter:

```text
HKEY_CURRENT_USER\Software\JavaSoft\Prefs\com\cscommander
```

Das betrifft u. a.:

- zuletzt geöffnete Verzeichnisse,
- Fenstergröße und -position,
- gespeicherte FTP-/SFTP-Profile,
- die letzte FTP-Verbindung für `Ctrl+F`.

**Wichtig:** Die portable Version ist damit nicht vollständig portabel.
Einstellungen wandern nicht mit dem Ordner. Außerdem werden Passwörter
unverschlüsselt in Preferences gespeichert. Auf fremden oder gemeinsam
genutzten Windows-Konten keine Passwörter speichern.

Temporäre Dateien (Remote-Vorschau, FTP-Bearbeitung, Archiv-Einzeleinträge)
liegen im Temp-Verzeichnis des Benutzers und werden beim Prozessende
automatisch entfernt, sofern Windows dies zulässt.

---

## 6. Optionale VLC-Unterstützung

Für AVI, MPG/MPEG, WMV und ASF kann libVLC verwendet werden. Die Anwendung
sucht in dieser Reihenfolge:

1. `%CSCOMMANDER_VLC_HOME%`
2. `vlc` neben `CsCommander.jar`
3. `vlc` im Elternverzeichnis
4. `%ProgramFiles%\VideoLAN\VLC`
5. `%ProgramFiles(x86)%\VideoLAN\VLC`

Ein gültiger VLC-Ordner enthält:

```text
vlc/
├─ libvlc.dll
└─ plugins/
```

Beispiel für eine portable VLC-Einbettung:

```text
CsCommanderPortable/
├─ CsCommander.bat
├─ CsCommander.jar
└─ vlc/
   ├─ libvlc.dll
   └─ plugins/
```

Die VLC-Dateien sind nicht Teil des Repositorys. Lizenz- und
Quellenhinweise stehen in [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md).

---

## 7. Testcheckliste

Nach dem Kopieren des JAR:

- [ ] BAT startet ohne dauerhaft offenes Konsolenfenster.
- [ ] Hauptfenster erscheint; beide Panels zeigen ein Verzeichnis.
- [ ] F3 zeigt eine Vorschau im gegenüberliegenden Panel.
- [ ] Erneutes F3 schließt die Vorschau und deaktiviert die Automatik.
- [ ] F4 öffnet eine `.bat`-Datei in Notepad, ohne sie auszuführen.
- [ ] F5/F6 kopieren bzw. verschieben eine kleine Testdatei.
- [ ] Erfolgston ist hörbar (FTP-Verbindung, Kopieren/Verschieben).
- [ ] F7 erstellt einen Ordner.
- [ ] F8 verschiebt eine Testdatei in den Papierkorb.
- [ ] FTP/FTPS/SFTP-Verbindung funktioniert (falls verfügbar).
- [ ] Schließen beendet die Anwendung sauber.

---

## 8. Fehlerbehebung

### „CsCommander.jar was not found“

Das Fat JAR wurde nicht nach `CsCommanderPortable\CsCommander.jar` kopiert.
Build und Kopierschritt wiederholen.

### „Java (javaw) was not found“

Java 27+ installieren und prüfen, ob `javaw` im `PATH` liegt. Gegebenenfalls
`JAVA_HOME` setzen und die `bin`-Ordner in den `PATH` aufnehmen.

### Es passiert nichts nach dem Doppelklick

- BAT in einer Eingabeaufforderung starten, um Fehlermeldungen zu sehen.
- Prüfen, ob `javaw` vorhanden ist.
- Prüfen, ob das JAR vollständig kopiert wurde (ca. 29 MB).
- Prüfen, ob eine Sicherheitssoftware den Start blockiert.

### VLC-Medien werden nicht abgespielt

- Prüfen, ob `libvlc.dll` und `plugins/` vorhanden sind.
- `CSCOMMANDER_VLC_HOME` auf den VLC-Ordner setzen.
- Alternatives VLC installieren.
- Für MP4/M4V reicht in der Regel die JavaFX-Wiedergabe.

### Portable Einstellungen „fehlen“ auf einem anderen Rechner

Das ist erwartet. Java Preferences sind benutzer- und rechnergebunden. Für
echte Portabilität müsste die Anwendung auf eine Konfigurationsdatei im
Anwendungsordner umgestellt werden.

---

## 9. Abgrenzung zum jpackage-App-Image

Die CI erzeugt zusätzlich ein jpackage-App-Image mit eigener Java-Runtime und
`CsCommander.exe`. Das ist ein separates Auslieferungsformat:

| | BAT + JAR | jpackage-App-Image |
| --- | --- | --- |
| Java-Runtime | muss installiert sein | enthalten |
| Start | `CsCommander.bat` / `javaw` | `CsCommander.exe` |
| Konsole | kein dauerhaftes Fenster | GUI-Launcher |
| Ort | lokaler Portable-Ordner | CI-Artefakt / Release-ZIP |
| Einstellungen | Java Preferences | Java Preferences |

Die BAT+JAR-Variante ist die lokale Portable-Auslieferung. Das App-Image wird
vom Release-Workflow für Installer und Online-Setup verwendet.
