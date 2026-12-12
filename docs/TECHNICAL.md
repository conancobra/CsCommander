# CsCommander – Technische Dokumentation

Stand: 12. Dezember 2026  
Version im Quellcode: `0.2.2-beta`  
Zielgruppe: Entwickler, Maintainer und fortgeschrittene Anwender

Diese Dokumentation beschreibt den tatsächlichen Aufbau und das Verhalten der
Anwendung. Sie ergänzt die anwenderorientierte [README](../README.md) und die
Portable-Anleitung [PORTABLE.md](PORTABLE.md).

---

## 1. Überblick

CsCommander ist ein Dateimanager mit zwei nebeneinanderliegenden Dateibereichen
(Dual-Pane). Das Projekt ist ein eigenständiger JavaFX-Client und steht in
keiner Verbindung zu Ghisler Software oder Total Commander.

Die Anwendung kombiniert:

- lokale Dateiverwaltung in zwei unabhängigen Panels,
- Vorschauen für Text, Bilder, PDF, Audio und Video,
- das Bearbeiten von Textdateien mit einem externen Editor,
- das Durchsuchen und Bearbeiten von Archiven,
- FTP-, FTPS- und SFTP-Verbindungen,
- Verzeichnis- und Inhaltsvergleiche inklusive Synchronisation,
- rekursive Suche und Multi-Rename,
- eine portable Windows-Auslieferung als `CsCommander.bat` + `CsCommander.jar`.

### 1.1 Nicht-Ziele des aktuellen Stands

- Kein Ersatz für einen vollständigen Total-Commander-Klon.
- Keine Remote-zu-Remote-Transfers.
- Keine persistente Transfer-Queue und keine bytegenaue Wiederaufnahme.
- Kein integrierter Texteditor; F4 startet einen externen Editor.
- Keine verschlüsselte Ablage von Zugangsdaten.
- Keine vollständige Internationalisierung über ResourceBundles. Die
  Oberfläche ist englisch, die Texte sind im Quellcode hinterlegt.

---

## 2. Technologie-Stack

| Komponente | Version / Vorgabe | Zweck |
| --- | --- | --- |
| Java | 27 (`maven.compiler.release=27`) | Laufzeit und Sprachlevel |
| JavaFX | 27.0.1 | UI, Media, Swing-Einbettung |
| Maven | 3.9 oder neuer | Build und Tests |
| JUnit Jupiter | 5.14.2 | Unit-Tests |
| Apache PDFBox | 3.0.8 | PDF-Rendering |
| Apache Commons Net | 3.12.0 | FTP und explizites FTPS |
| sshj (hierynomus) | 0.39.0 | SFTP und Known-Hosts-Prüfung |
| JNA | 5.17.0 | libVLC-Bridge und Windows-Fensterreparatur |
| Arcana | 1.0.6 | Lesen und Entpacken verschiedener Archivformate |
| Maven Assembly Plugin | 3.8.0 | Fat JAR mit Abhängigkeiten |
| JavaFX Maven Plugin | 0.0.8 | `javafx:run` und `javafx:jlink` |

### 2.1 Java-Module

`src/main/java/module-info.java` deklariert:

```java
module com.cscommander {
    requires javafx.controls;
    requires javafx.media;
    requires javafx.swing;
    requires java.desktop;
    requires java.prefs;
    requires com.sun.jna;
    requires org.apache.commons.net;
    requires com.hierynomus.sshj;
    requires arcana;
    requires org.apache.pdfbox;

    exports com.cscommander;
}
```

Wird eine neue Abhängigkeit eingeführt, muss das Modul hier ergänzt werden.
`javafx.swing` und `java.desktop` werden u. a. für `SwingFXUtils`,
`FileSystemView`, `SwingNode`, `Desktop` und `Recycle Bin` benötigt.

---

## 3. Projektstruktur

```text
CsCommander/
├─ .github/workflows/build.yml       CI: Build, jpackage, MSI, Release
├─ docs/
│  ├─ TECHNICAL.md                   diese Datei
│  └─ PORTABLE.md                    BAT+JAR-Portable-Anleitung
├─ src/main/java/
│  ├─ module-info.java
│  └─ com/cscommander/
│     ├─ CsCommanderApp.java         Hauptfenster, FilePane, Dialoge, Flows
│     ├─ Launcher.java               stabiler Einstiegspunkt
│     ├─ MediaPreview.java           Vorschau-Renderer
│     ├─ LibVlcPlayer.java           optionale libVLC-Anbindung
│     ├─ FileIcons.java              gecachte Dateisystem-Icons
│     ├─ SoundPlayer.java            Benachrichtigungston
│     ├─ WindowsWindowFrame.java     native Windows-Rahmenreparatur (derzeit ungenutzt)
│     ├─ RemoteBrowserWindow.java    alte separate FTP-UI (derzeit ungenutzt)
│     ├─ archive/ArchiveService.java
│     ├─ fs/FileOperations.java
│     ├─ fs/FileSearchService.java
│     ├─ fs/MultiRenameService.java
│     └─ net/RemoteConnectionService.java
├─ src/main/resources/
│  ├─ cscommander.css                Styling
│  └─ boing.mp3                      Benachrichtigungston
├─ src/test/java/...                 JUnit-Tests
├─ CsCommanderPortable/              generiert, nicht versioniert
├─ pom.xml
├─ README.md
├─ AGENTS.md
└─ CONTRIBUTING.md
```

### 3.1 Größe und Verantwortlichkeiten

`CsCommanderApp.java` ist bewusst eine große Klasse, weil die komplette
UI-Logik, Panels, Dialoge und Transfer-Flows dort gebündelt sind. Die
nicht-UI-Logik ist in Services ausgelagert:

- `FileOperations`: lokale Kopier-, Verschiebe- und Löschoperationen.
- `FileSearchService`: rekursive Namens- und Inhaltssuche.
- `MultiRenameService`: Vorschau und atomar abgesicherte Batch-Umbenennung.
- `ArchiveService`: Archivindex, sicheres Entpacken, ZIP-Erzeugung.
- `RemoteConnectionService`: protokollneutraler FTP/FTPS/SFTP-Zugriff.
- `MediaPreview`: Darstellung und Wiedergabe.
- `SoundPlayer`: Erfolgston mit Fallbacks.
- `FileIcons`: gecachte System-Icons.

---

## 4. Build, Tests und Start

### 4.1 Voraussetzungen

- JDK 27 (Temurin oder kompatibel)
- Maven 3.9+
- Windows oder Linux
- Für Portable Windows: `javaw` im `PATH`
- Optional: VLC 3.x mit `libvlc.dll` und `plugins/` für AVI/MPG/WMV/ASF

PowerShell-Skripte in diesem Projekt sollten mit
`powershell -NoProfile -ExecutionPolicy Bypass -File ...` ausgeführt werden,
wenn die lokale Execution Policy dies verlangt.

### 4.2 Wichtige Befehle

| Befehl | Ergebnis |
| --- | --- |
| `mvn --batch-mode clean verify` | Build, Tests, Fat JAR |
| `mvn clean package` | Build und Fat JAR ohne expliziten Verify-Schritt |
| `mvn javafx:run` | Start aus den Quellen über das Modul |
| `mvn clean verify javafx:jlink` | Schlankes Runtime-Image unter `target/CsCommander` |
| `java -cp target/cscommander-0.2.2-beta-jar-with-dependencies.jar com.cscommander.Launcher` | Start des Fat JAR |

Das Assembly-Plugin erzeugt:

```text
target/cscommander-0.2.2-beta-jar-with-dependencies.jar
```

Manifest-Hauptklasse ist `com.cscommander.Launcher`. Die Portable-BAT startet
bewusst mit `javaw -cp ... com.cscommander.Launcher`, damit kein
Konsolenfenster offen bleibt.

### 4.3 Einstiegspunkte

Es gibt zwei Startklassen:

- `com.cscommander.Launcher` – empfohlener, stabiler Einstiegspunkt für
  Paketierung und Portable-JAR. `Launcher` erbt nicht von `Application` und
  ruft `Application.launch(CsCommanderApp.class, args)` auf.
- `com.cscommander.CsCommanderApp` – die eigentliche JavaFX-Anwendung. Die
  Klasse besitzt zusätzlich eine `main`-Methode, die `launch(args)` aufruft.

`start.bat` startet `CsCommanderApp` direkt mit `java` und ist ein
Entwickler-Hilfsskript. `run.cmd` bevorzugt eine bereits vorhandene
jpackage-EXE und fällt auf das Fat JAR zurück. `run-linux.sh` startet ein mit
`javafx:jlink` erzeugtes Runtime-Image.

---

## 5. Laufzeitarchitektur

### 5.1 Startsequenz

1. `Launcher.main` startet die JavaFX-Anwendung.
2. `CsCommanderApp.start(Stage)` versucht, ein optionales Intro-Video zu
   starten.
3. Wenn ein Intro läuft, wird das Hauptfenster nach 250 ms aufgebaut, damit
   das Splash-Fenster zuerst zeichnen kann.
4. `buildMainWindow` erzeugt beide `FilePane`-Instanzen, lädt Fenster- und
   Verzeichnis-Einstellungen, baut die UI und registriert Shortcuts.
5. Sobald Intro und Hauptfenster bereit sind, wird das Hauptfenster
   eingeblendet. Ein maximierter Zustand wird nachträglich wiederhergestellt.
6. Beim Schließen werden Preferences gespeichert und offene Remote-Verbindungen
   in einem Daemon-Thread geschlossen, damit ein hängendes Netzwerk die
   Fensterschließung nicht blockiert.

Das Intro ist optional. Es wird in dieser Reihenfolge gesucht:

1. System-Property `-Dcscommander.intro=/pfad/datei.mp4`
2. `intro.mp4` im Arbeitsverzeichnis
3. `intro.mp4` neben der laufenden JAR bzw. dem Klassenpfad
4. Ressource `/intro.mp4` im JAR (wird in eine Temp-Datei extrahiert)

Im Repository ist derzeit kein `intro.mp4` enthalten; ohne Datei startet die
Anwendung direkt.

### 5.2 Hauptfenster

Das Root-Layout ist ein `BorderPane`:

- `center`: `SplitPane` mit `leftPane` und `rightPane`
- `bottom`: vertikale Leiste mit
  - Funktionsleiste (`F3 Preview`, `F4 Edit`, `F5 Copy`, `F6 Move`,
    `F7 New folder`, `F8 Delete`, `Pack ZIP`, `Extract ZIP`,
    `Multi-rename`, `Find files`, `Refresh`, `Swap panes`),
  - Funktionsauswahl (`None`, `FTP / SFTP`, `Directory Sync`, `File Sync`),
  - Statusleiste.

Das Fenster ist dekoriert (`StageStyle.DECORATED`), skalierbar und hat
Mindestgrößen von 640 × 420 Pixeln. Die gespeicherte Geometrie wird auf den
aktuell sichtbaren Bildschirmbereich begrenzt. Nur normale Fenstergrenzen
werden gespeichert; ein maximierter Zustand überschreibt die normale Größe
nicht.

### 5.3 Zentraler Zustand

`CsCommanderApp` hält u. a.:

- `leftPane`, `rightPane`, `activePane`
- `automaticPreviewEnabled` und `previewToggleButton`
- `ftpPane` und `lastFtpPane` (maximal eine aktive Remote-Verbindung)
- `selectedFunction` und `functionSelector`
- `status` (Statusleiste)
- `mainStage`, `introStage`, `introPlayer`
- `introFinished`, `mainReady`, `restoreMaximizedOnShow`

`FilePane` ist eine innere Klasse und hält den Zustand eines Panels:

- lokales Verzeichnis (`currentDirectory`),
- Remote-Modus (`remoteMode`, `remoteConnection`, `remoteDirectory`),
- Archiv-Modus (`archivePath`, `archiveDirectory`, `archiveIndex`,
  `archiveTemporary`, `archiveHistory`),
- Tabellen-, Filter- und Markierungszustand,
- Media-Preview-Zustand.

### 5.4 Threading-Modell

- Alle UI-Änderungen laufen auf dem JavaFX Application Thread.
- Netzwerk-, Archiv- und Suchoperationen laufen in `Task`-Instanzen auf
  benannten Daemon-Threads.
- Ergebnisse werden über `setOnSucceeded`, `setOnFailed` oder
  `Platform.runLater` zurück auf die UI gebracht.
- Der Verbindungsabbau beim Fensterschließen läuft in einem eigenen
  Daemon-Thread.
- Lokale Kopier-/Verschiebevorgänge, ZIP-Erzeugung und ZIP-Extraktion laufen
  derzeit synchron auf dem UI-Thread. Bei großen Datenmengen kann die
  Oberfläche dadurch kurzzeitig einfrieren.

---

## 6. Das `FilePane`

Jedes Panel kann sich in genau einem von drei Modi befinden:

1. **Lokal**: normales Dateisystem.
2. **Remote**: FTP, FTPS oder SFTP.
3. **Archiv**: schreibgeschützte virtuelle Ordnerstruktur innerhalb eines
   Archivs.

### 6.1 Datenmodell

`FileEntry` ist ein Record mit:

```java
Path path, String remotePath, String archiveEntryPath,
String name, boolean directory, long size,
String modified, long modifiedMillis
```

Daraus ergeben sich:

- `remote()`: `remotePath != null`
- `archive()`: `archiveEntryPath != null`
- `isParent()`: künstlicher `..`-Eintrag
- `baseName()`: Name ohne Endung für die Namensspalte
- `extension()`: Endung für die Spalte `Ext`

`DriveEntry` beschreibt ein Laufwerk/einen Root-Pfad für die Laufwerksauswahl.
`ArchiveState` speichert den Navigationszustand für verschachtelte Archive.

### 6.2 Tabellenansicht

Die Tabelle hat vier Spalten:

| Spalte | Inhalt |
| --- | --- |
| `Name` | Dateiname ohne Endung, mit Icon; Ordner blau, markierte Einträge rot |
| `Ext` | Dateiendung; bei Ordnern leer |
| `Size` | menschenlesbare Größe; Ordner zeigen `<DIR>` |
| `Modified` | Zeitstempel `yyyy-MM-dd HH:mm` |

Eigenschaften:

- Sortierung: `..` zuerst, dann Ordner, dann Dateien; innerhalb der Gruppen
  nach gewählter Spalte oder fallunabhängig nach Name.
- Die gewählte Sortierspalte (`Name`, `Ext`, `Size`, `Modified`) und Richtung
  werden global in den Preferences gespeichert. Eine Änderung gilt sofort für
  beide Panels und für alle Ordner, auch bei `↻`, Pfadwechsel und Neustart.
- Mehrfachauswahl ist aktiv.
- Die Spaltenbreite wird über
  `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN` verteilt.
- Ein Filterfeld über der Tabelle filtert die sichtbaren Einträge nach
  Teilstring (fallunabhängig). `..` bleibt immer sichtbar.
- Versteckte Dateien sind standardmäßig sichtbar (`showHidden = true`).
  Über das Kontextmenü einer Zeile lassen sie sich ausblenden.

### 6.3 Markierungen

Markierungen sind unabhängig von der Tabellenauswahl:

- `Space` markiert bzw. entmarkiert den fokussierten Eintrag.
- Ein Klick auf die linken 28 Pixel einer Zeile (Icon-Bereich) markiert bzw.
  entmarkiert den Eintrag.
- Markierte Einträge werden rot dargestellt.
- Für lokale, Remote- und Archiveinträge existieren getrennte Mengen:
  `markedPaths`, `markedRemotePaths`, `markedArchivePaths`.
- `selectedEntries()` priorisiert Markierungen. Gibt es keine Markierungen,
  werden die Tabellenauswahl und danach der fokussierte Eintrag verwendet.
- `selectedPaths()` liefert nur lokale Pfade und ignoriert Remote-/Archiveinträge.
  Lokale Operationen arbeiten daher nie versehentlich auf Remote-Pfaden.

### 6.4 Navigation

- Doppelklick oder `Enter`: Ordner öffnen, Archiv öffnen, Datei starten.
- `Backspace` oder `↑`: Elternverzeichnis.
- Pfadfeld: direkte Eingabe eines lokalen Pfads oder Remote-Pfads; bei
  Archiven schreibgeschützt.
- Laufwerksauswahl: Zeigt das andere Panel dasselbe Laufwerk, wird dessen
  aktuelles Verzeichnis übernommen. Andernfalls wird das zuletzt verwendete
  Verzeichnis dieses Laufwerks im aktuellen Panel wiederhergestellt.
- `…`: lokalen Ordner auswählen.
- `↻`: neu laden.
- `Tab`: Panel wechseln.
- `Swap panes`: tauscht linkes und rechtes Panel inklusive Zustand.
- Beim Verlassen eines Ordners (`Backspace`, `↑` oder `..`) bleibt der Fokus
  auf dem soeben verlassenen Ordner, sofern er im Elternverzeichnis noch
  vorhanden ist. Das gilt auch für Remote- und Archivverzeichnisse.

Das Pfadfeld zeigt bei Remote-Verbindungen `FTP: /pfad`. Bei Platzmangel wird
der Pfad mit führendem `..` gekürzt; beim Fokussieren erscheint der volle Pfad.

### 6.5 Kontextmenü

Das Zeilen-Kontextmenü bietet:

- `Open`
- `Open with...` (Windows: `rundll32.exe shell32.dll,OpenAs_RunDLL`)
- `Share / Show in Explorer` (Windows: `explorer.exe /select,...`)
- `View in opposite pane`
- `Edit (F4)`
- `Rename`
- `Properties`
- `Toggle hidden files`

Die Menü-Taste (`CONTEXT_MENU`) öffnet das Kontextmenü des ausgewählten
Eintrags.

### 6.6 Icons

`FileIcons` verwendet `javax.swing.filechooser.FileSystemView`, um die vom
Betriebssystem gelieferten Icons zu laden. Die Icons werden pro Endung
gecacht. Lokale Dateien erhalten das System-Icon, Ordner das Ordner-Icon.
Remote- und Archiveinträge haben keinen lokalen Pfad und fallen auf ein
generisches Datei-Icon zurück.

---

## 7. Lokale Dateioperationen

### 7.1 `FileOperations`

`FileOperations` ist eine statische Utility-Klasse:

- `copy(source, target)`
  - normalisiert beide Pfade,
  - verweigert identische Quelle und Ziel,
  - verweigert das Kopieren eines Verzeichnisses in sich selbst oder in ein
    Unterverzeichnis,
  - kopiert symbolische Links als Links, ohne sie zu durchlaufen,
  - erzeugt Zielverzeichnisse rekursiv,
  - verwendet `REPLACE_EXISTING` und `COPY_ATTRIBUTES`.
- `move(source, target)`
  - versucht zuerst `Files.move(..., REPLACE_EXISTING)`,
  - fällt bei `AtomicMoveNotSupportedException` auf `copy` + `delete` zurück.
- `delete(path)`
  - löscht rekursiv über `walkFileTree`,
  - folgt symbolischen Links standardmäßig nicht,
  - meldet Fehler aus dem Verzeichnisbesuch weiter.

### 7.2 Löschen über die UI

`F8`/`Delete` löscht lokale Einträge nicht über `FileOperations.delete`, sondern
verschiebt sie über `java.awt.Desktop.moveToTrash` in den Papierkorb. Wenn der
Papierkorb nicht unterstützt wird, erscheint eine Fehlermeldung. Remote-Einträge
werden dagegen nach Bestätigung **endgültig und rekursiv** gelöscht.

`FileOperations.delete` wird intern u. a. beim Verschieben von Remote-Daten
verwendet, um die lokale Quelle nach einem Upload zu entfernen.

### 7.3 Kopieren und Verschieben zwischen Panels

`F5` und `F6` rufen `transfer(move)` auf:

- Sind beide Panels lokal, werden die Einträge einzeln kopiert bzw. verschoben.
  Bei existierendem Ziel fragt die Anwendung pro Eintrag nach.
- Ist genau ein Panel remote, wird ein FTP/FTPS/SFTP-Transfer gestartet.
- Sind beide Panels remote, wird der Vorgang mit dem Hinweis abgelehnt, dass
  Remote-zu-Remote nicht unterstützt wird.
- Nach erfolgreichem lokalem Transfer oder Remote-Transfer wird
  `SoundPlayer.notifySuccess()` ausgelöst.

Der lokale Transfer läuft synchron. Der Remote-Transfer läuft in einem
Hintergrund-Task mit Fortschrittsdialog, Datei- und Gesamtfortschritt,
Geschwindigkeitsanzeige und Abbruchmöglichkeit. Ein Abbruch schließt die
Remote-Verbindung, da ein laufender FTP-Datenstrom nicht zuverlässig weiter
verwendet werden kann.

---

## 8. Vorschau (`MediaPreview`)

### 8.1 Unterstützte Typen

| Typ | Endungen / Erkennung | Renderer |
| --- | --- | --- |
| Bild | `png`, `jpg`, `jpeg`, `gif`, `bmp` | JavaFX `Image`/`ImageView` |
| PDF | `pdf` | PDFBox, 120 DPI pro Seite |
| Text | `txt`, `bat` sowie heuristisch erkannte Textdateien | `TextArea`, read-only |
| Audio | `mp3`, `m4a`, `aac`, `wav`, `aif`, `aiff` | JavaFX `MediaPlayer` |
| Video | `mp4`, `m4v`, `mov`, `fxm`, `flv`, `mpg`, `mpeg`, `avi`, `wmv`, `asf` | JavaFX oder libVLC |

Die Text-Heuristik (`isLikelyTextFile`) liest die ersten 8192 Bytes:

- leere Dateien gelten als Text,
- UTF-16-BOM gilt als Text,
- ein Null-Byte führt zu „kein Text“,
- mehr als 1 % Steuerzeichen (außer Tab, LF, CR, FF) führt zu „kein Text“.

Damit werden auch `.html`, `.json`, `.xml`, `.css`, `.js`, `.bat` und ähnliche
Dateien als Text erkannt, ohne eine feste Endungsliste zu benötigen.

### 8.2 Textdarstellung

- Maximale Vorschaugröße: 2 MB pro Datei.
- Bei Überschreitung wird der Inhalt abgeschnitten und ein Hinweis angezeigt.
- Encoding-Erkennung:
  - UTF-8-BOM,
  - UTF-16 LE/BE mit BOM,
  - `.bat`-Dateien werden als Windows-1252 gelesen,
  - sonst wird zuerst strikt UTF-8 versucht, bei Fehlern Windows-1252.
- Die Darstellung ist read-only und monospace.

### 8.3 F3-Verhalten

`automaticPreviewEnabled` ist standardmäßig `true`.

- Bei aktivierter automatischer Vorschau zeigt die Auswahl einer
  unterstützten lokalen Datei eine Vorschau im gegenüberliegenden Panel.
- `F3` auf einer Datei:
  - Ist die Datei im anderen Panel bereits als Vorschau sichtbar, wird die
    Vorschau geschlossen und die automatische Vorschau deaktiviert.
  - Andernfalls wird die automatische Vorschau aktiviert und die Datei im
    anderen Panel angezeigt.
- Ein erneutes `F3` aktiviert die Vorschau also wieder.
- Der grüne Toolbar-Button zeigt den aktiven Zustand an.
- `Show file list` im Vorschaukopf schließt die Vorschau und zeigt wieder die
  Dateiliste.

### 8.4 Remote-Vorschau

F3 auf einer Remote-Datei lädt die Datei in eine temporäre Datei und zeigt sie
im gegenüberliegenden lokalen Panel an. Der Pfad wird pro Remote-Pfad in
`remotePreviewCache` gecacht. Die Temp-Dateien werden mit `deleteOnExit`
markiert; der Cache wird nicht während der Laufzeit geleert.

Archiveinträge werden nicht direkt in der Vorschau angezeigt. Die Anwendung
weist darauf hin, dass die Datei zuerst in ein lokales Panel kopiert werden
muss. Eine direkte Archivvorschau wäre ein möglicher Ausbau.

### 8.5 Bilder

- Große Bilder werden auf den verfügbaren Bereich verkleinert.
- Kleine Bilder werden nicht vergrößert (`scale <= 1`).
- Die Größenanpassung reagiert auf Größenänderungen des Panels und auf das
  Laden des Bildes.

### 8.6 PDF

- PDFBox lädt das Dokument und rendert Seiten mit 120 DPI.
- Navigation über `‹ Previous` und `Next ›`.
- Die Seitennummer wird als `Page x / y` angezeigt.
- Beim Schließen wird das Dokument freigegeben; laufende Render-Tasks werden
  berücksichtigt.

### 8.7 Audio und Video

- JavaFX-Medien werden nach `setOnReady` automatisch gestartet. Die
  Play/Pause-Schaltfläche und `Alt+W` steuern die Wiedergabe.
- Für bestimmte Videoformate wird unter Windows libVLC bevorzugt:
  `mpg`, `mpeg`, `avi`, `wmv`, `asf`, `mov`.
- Ist libVLC für diese Formate nicht verfügbar, erscheint ein Hinweis; es gibt
  in diesem Zweig keinen JavaFX-Fallback.
- VLC wird erst nach Klick auf `Play` gestartet. Das Bild wird über eine
  AWT-`Canvas` in einem `SwingNode` dargestellt.

### 8.8 libVLC-Suche

`LibVlcPlayer.findVlcDirectory()` prüft:

1. Umgebungsvariable `CSCOMMANDER_VLC_HOME`
2. `vlc` neben der laufenden JAR/Klasse
3. `vlc` im Elternverzeichnis
4. `%ProgramFiles%\VideoLAN\VLC`
5. `%ProgramFiles(x86)%\VideoLAN\VLC`

Ein Kandidat wird nur akzeptiert, wenn `libvlc.dll` und ein `plugins`-Ordner
vorhanden sind. Beim Laden werden `jna.library.path`, der JNA-Suchpfad und
`SetDllDirectoryW` gesetzt. libVLC wird mit `--ignore-config`,
`--no-video-title-show` und `--plugin-path` initialisiert.

### 8.9 Aufräumen

`MediaPreview.close()`:

- setzt ein `closed`-Flag,
- stoppt und disposed JavaFX-`MediaPlayer`,
- schließt libVLC-Player,
- schließt das PDF-Dokument, sofern kein Render-Task mehr läuft.

---

## 9. Bearbeiten mit F4

`F4` ruft `FilePane.editSelected()` bzw. `editEntry(...)` auf.

Für lokale Dateien:

1. `MediaPreview.isTextFile(file)` entscheidet, ob die Datei als Text gilt.
2. Unter Windows wird für Textdateien bevorzugt
   `%WINDIR%\System32\notepad.exe` gestartet.
3. Danach wird `Desktop.Action.EDIT` versucht.
4. Für Nicht-Textdateien wird `Desktop.open` als letzter Ausweg verwendet.
5. Wenn kein Editor gestartet werden kann, erscheint ein Hinweis.

**Wichtig:** `.bat`- und `.cmd`-Dateien werden von F4 als Text in Notepad
geöffnet und **nicht ausgeführt**. Das Ausführen passiert nur beim Öffnen mit
`Enter`/Doppelklick über `cmd.exe /c start ...`.

Für Remote-Dateien:

1. Die Datei wird in eine Temp-Datei heruntergeladen.
2. Der Editor wird geöffnet.
3. Ein Hintergrund-Thread beobachtet die Temp-Datei (maximal ca. 48 Stunden,
   Prüfintervall 2 Sekunden).
4. Ändert sich der Zeitstempel, wird die Datei automatisch zum Remote-Pfad
   hochgeladen; bei Erfolg ertönt der Benachrichtigungston.

Archiveinträge können nicht direkt bearbeitet werden; sie müssen zuerst lokal
kopiert werden.

---

## 10. Archive

### 10.1 Unterstützte Formate

`ArchiveService.isBrowsableArchive` erkennt u. a.:

`zip`, `rar`, `cbr`, `iso`, `img`, `tar`, `tgz`, `tbz`, `tbz2`, `txz`,
`tzst`, `7z`, `jar`, `war`, `ear`, `apk`, `cpio`, `ar`, `deb`, `rpm`, `cab`,
`chm`, `wim`, `dmg`, `lha`, `lzh`, `xar`, `gz`, `gzip`, `bz`, `bz2`, `xz`,
`lzma`, `z`, `zst`, `zstd`, `lz`, `lz4`, `br` sowie Kombinationen wie
`.tar.gz`, `.tar.bz2`, `.tar.xz`, `.tar.zst`, `.tar.lz4`, `.tar.lzma`,
`.tar.br`.

Das tatsächliche Lesen übernimmt Arcana. Nicht jedes theoretisch erkannte
Format muss von der installierten Arcana-Version vollständig unterstützt
werden.

### 10.2 Browsen

- `openForBrowsing` liest die Archivstruktur einmalig und baut einen
  `ArchiveIndex` mit Ordnern und Einträgen.
- Unsichere Einträge (absolute Pfade, Laufwerkspfade, `..`) werden ignoriert.
- Ordner werden vor Dateien sortiert.
- Die Indizierung läuft in einem Hintergrund-Task.
- Das Archivpanel ist schreibgeschützt. Umbenennen, Löschen und Erstellen sind
  dort nicht möglich.
- Verschachtelte Archive werden in eine temporäre Datei extrahiert und als
  weiteres virtuelles Archiv geöffnet.

### 10.3 Extrahieren und Kopieren

- `Extract ZIP` erwartet genau eine lokale `.zip`-Datei.
- `Copy to other pane` und `Extract…` arbeiten auf markierten/ausgewählten
  Archiveinträgen.
- `ArchiveService.extractSelection` extrahiert das komplette Archiv in ein
  temporäres Verzeichnis und kopiert anschließend die ausgewählten Einträge.
  Das ist robust, aber bei sehr großen Archiven speicher- und zeitintensiv.
- Vor dem Kopieren werden doppelte Zielnamen und existierende Ziele geprüft.
  Existierende Ziele werden nur nach Bestätigung ersetzt.
- `extractEntry` extrahiert ebenfalls das komplette Archiv und kopiert dann
  einen einzelnen Eintrag.

### 10.4 Pfad-Sicherheit

Archivpfade werden normalisiert und geprüft:

- `..`-Segmente werden abgelehnt,
- absolute Pfade und Laufwerkspfade werden abgelehnt,
- Ziele müssen innerhalb des Zielverzeichnisses bleiben,
- ZIP-Extraktion prüft zusätzlich `ZipEntry`-Pfade gegen Path Traversal
  („Zip Slip“).

### 10.5 ZIP-Erzeugung

`createZip`:

- akzeptiert lokale Dateien und Verzeichnisse,
- erzeugt Verzeichniseinträge mit abschließendem `/`,
- überspringt das Ausgabe-ZIP selbst,
- verweigert ein Archiv, das sich selbst enthält,
- verwendet einen 64-KB-Puffer,
- läuft synchron auf dem UI-Thread.

---

## 11. FTP, FTPS und SFTP

### 11.1 Protokolle

`RemoteConnectionService.Protocol` kennt:

- `FTP` – unverschlüsselt,
- `FTPS` – explizites FTPS über TLS (`FTPSClient("TLS", false)`),
- `SFTP` – SSH-Dateitransfer über sshj.

FTP/FTPS:

- Passive Mode,
- binärer Dateityp,
- UTF-8-Kontrollkanal,
- 15 Sekunden Connect-/Default-Timeout,
- FTPS mit Endpoint-Checking, `PBSZ 0` und `PROT P`.

SFTP:

- 15 Sekunden Timeout,
- Passwort-Authentifizierung,
- Host-Key-Prüfung ausschließlich über die OpenSSH-`known_hosts` des
  Benutzers (`ssh.loadKnownHosts()`).

### 11.2 Eine Verbindung pro Anwendung

Die UI unterstützt bewusst nur **eine** aktive Remote-Verbindung:

- `ftpPane` zeigt auf das Panel mit der Verbindung.
- Wird im anderen Panel eine neue Verbindung aufgebaut, wird die alte
  Verbindung geschlossen und das alte Panel auf lokal zurückgesetzt.
- `Disconnect` in der Funktionsleiste schließt die Verbindung und setzt die
  Funktion auf `None`.
- `Ctrl+F` versucht, die zuletzt gespeicherte Verbindung im aktiven Panel
  wiederherzustellen.
- Beim Fensterschließen werden linke und rechte Verbindung (falls
  unterschiedlich) in einem Daemon-Thread geschlossen.

### 11.3 Verbindungsdialog und Profile

Der Dialog erfasst:

- Protokoll,
- Server,
- Port (Standard 21 bzw. 22),
- Benutzername,
- Passwort,
- Startverzeichnis,
- optional „Save as profile“ und Profilname.

Profile werden in Java Preferences gespeichert. Der Schlüssel ist der
Base64-URL-kodierte Profilname ohne Padding; gespeichert werden `.name`,
`.protocol`, `.host`, `.port`, `.username`, `.password` und `.directory`.

Die zuletzt verwendete Verbindung wird zusätzlich unter
`last-ftp-connection` gespeichert, inklusive Passwort, damit `Ctrl+F` sie
wiederherstellen kann.

### 11.4 Remote-Operationen

`RemoteConnectionService` bietet:

- `list(directory)` – Verzeichnis lesen, sortiert (Ordner zuerst),
- `changeDirectory(path)` – Verzeichnis wechseln,
- `currentDirectory()` – aktueller Remote-Pfad,
- `download(remotePath, localFile[, progress])`,
- `upload(localFile, remotePath)`,
- `createDirectory(name)` / `createDirectory(parent, name)`,
- `delete(entry)` und `deleteRecursively(entry)`,
- `uploadDirectory(localDirectory, remoteDirectory)`,
- `downloadDirectory(remoteDirectory, localDirectory[, progress])`,
- `remoteDirectorySize(remoteDirectory)`,
- `rename(entry, newName)`,
- `close()`.

Alle Methoden sind `synchronized`, da eine Verbindung von UI-Threads und
Hintergrund-Tasks genutzt wird. Der Dienst ist `AutoCloseable` und schließt
aktive Download-Streams, SFTP, SSH und FTP.

### 11.5 Transfer-Fortschritt und Abbruch

- Der Remote-Transfer-Dialog zeigt Dateiname, Dateigröße, Dateifortschritt,
  Gesamtfortschritt, übertragene Bytes und Geschwindigkeit.
- Der Fortschritt basiert auf tatsächlich übertragenen Bytes, nicht nur auf
  abgeschlossenen Dateien.
- Der Dialog ist nicht modal (`Modality.NONE`).
- Schließen des Dialogs oder Klick auf `CLOSE` bricht den Task ab und schließt
  die Verbindung.
- Nach Erfolg wird der Ton abgespielt und beide Panels werden aktualisiert.

### 11.6 Remote-Löschen

Remote-Löschen ist endgültig. Nach einer Bestätigung wird rekursiv gelöscht.
Es gibt keinen Papierkorb und keine Wiederherstellung.

### 11.7 Grenzen

- Keine Remote-zu-Remote-Transfers.
- Keine persistente Queue.
- Kein Resume.
- Keine Bandbreitenbegrenzung.
- Keine Schlüsseldatei-Authentifizierung im UI (nur Passwort).
- Keine Bearbeitung der `known_hosts` in der Anwendung.
- Nur eine Verbindung gleichzeitig.

---

## 12. Suche und Multi-Rename

### 12.1 Dateisuche

`FileSearchService.search`:

- startet im gewählten Verzeichnis,
- optional rekursiv (`maxDepth = 1` oder `Integer.MAX_VALUE`),
- Name wird als Wildcard-Muster interpretiert (`*`, `?`),
- `*.*` wird als `*` behandelt,
- Groß-/Kleinschreibung wird ignoriert,
- optional werden Verzeichnisnamen einbezogen (nur wenn kein Inhaltstext
  gesucht wird),
- Inhaltssuche liest Dateien zeilenweise als UTF-8 und sucht
  fallunabhängig nach dem Suchtext,
- nicht lesbare oder binäre Dateien werden übersprungen,
- Abbruch über `BooleanSupplier`,
- Fortschrittsmeldung alle 100 besuchten Einträge.

Die Suche läuft im Hintergrund. `Go to` oder Doppelklick auf ein Ergebnis
navigiert zum Elternverzeichnis und selektiert den Treffer.

### 12.2 Multi-Rename

`MultiRenameService`:

- Maske mit Tokens:
  - `[N]` – bisheriger Dateiname ohne Endung,
  - `[E]` – bisherige Endung,
  - `[C]` – laufende Nummer,
  - `[C:n]` – laufende Nummer mit Breite `n`,
- optionale Suche/Ersetzung nach der Maskenexpansion,
- Vorschau wird bei jeder Änderung neu berechnet,
- Zielnamen werden validiert:
  - nicht leer, nicht `.`/`..`,
  - keine Pfadtrenner, kein Null-Zeichen,
  - keine doppelten Zielnamen (case-insensitiv),
  - keine Kollision mit existierenden Zielen,
- Anwendung erfolgt zweiphasig über temporäre Namen, damit zyklische
  Umbenennungen möglich sind,
- bei Fehlern wird versucht, bereits umbenannte Dateien zurückzurollen.

Multi-Rename ist nur für lokale Dateien verfügbar.

---

## 13. Vergleiche und Synchronisation

### 13.1 Inhaltsvergleich lokaler Dateien

`File Sync` vergleicht die aktuellen lokalen Verzeichnisse rekursiv:

- Dateien werden über `Files.mismatch` byteweise verglichen.
- Nicht vorhandene Dateien werden als „Left only“/„Right only“ gemeldet.
- Doppelklick auf „Different content“ öffnet eine zeilenweise
  Gegenüberstellung, sofern beide Dateien Text, ≤ 5 MB und ohne Null-Bytes
  sind.
- Unterschiedliche Zeilen werden rot markiert.

### 13.2 Lokale Verzeichnissynchronisation

`Directory Sync` mit zwei lokalen Panels:

- ermittelt relative Pfade links und rechts,
- berücksichtigt auch leere Ordner,
- Zustände: `Identical`, `Different (size)`, `Different (date)`,
  `Left only`, `Right only`,
- Richtung global (`Left → Right`, `Right → Left`) und pro Zeile wählbar,
- Optionen: Unterverzeichnisse, leere Ordner, Datum ignorieren,
  byteweiser Inhaltsvergleich,
- Synchronisation kopiert ausgewählte Einträge und überschreibt Ziele,
- es werden **keine** Dateien gelöscht, die nur im Ziel existieren.

### 13.3 Lokal-zu-Remote-Synchronisation

`Directory Sync` mit einem lokalen und einem Remote-Panel:

- sammelt lokale und Remote-Dateien relativ zur jeweiligen Wurzel,
- Zustände: `FTP only`, `Local only`, `Different (size)`,
  `Check (date)`, `Identical`,
- Richtung `Local → FTP` oder `FTP → Local`,
- überträgt ausgewählte Unterschiede,
- legt fehlende Remote-Elternverzeichnisse an,
- überschreibt vorhandene Zieldateien,
- löscht keine nicht ausgewählten oder nur im Ziel vorhandenen Dateien.

---

## 14. Ton und Statusfeedback

`SoundPlayer.notifySuccess()` wird u. a. ausgelöst bei:

- erfolgreicher FTP/FTPS/SFTP-Verbindung,
- erfolgreichem Reconnect,
- erfolgreichem lokalem Kopieren/Verschieben,
- erfolgreichem Remote-Transfer,
- erfolgreichem Upload nach einer FTP-Dateibearbeitung.

Der Ton ist best-effort:

1. gebündelte Ressource `/boing.mp3`,
2. falls nicht abspielbar: `%USERPROFILE%\Downloads\boing.mp3`,
3. falls nicht vorhanden: generierter Zweiklang,
4. letzter Fallback: AWT-Beep bzw. Windows-Systemton.

Die Ressource wird bei Ausführung aus einem JAR in eine temporäre Datei
kopiert, damit JavaFX Media sie als reguläre Datei öffnen kann.

Die Statusleiste zeigt laufende Aktionen, Pfade, Markierungszahlen und
Ergebnisse. Fehler erscheinen zusätzlich als modale `Alert`-Dialoge.

---

## 15. Preferences und Persistenz

Alle Einstellungen liegen im Java-Preferences-Benutzerbaum von
`com.cscommander` (auf Windows typischerweise unter
`HKEY_CURRENT_USER\Software\JavaSoft\Prefs\com\cscommander`).

### 15.1 Knoten und Schlüssel

| Knoten | Schlüssel | Bedeutung |
| --- | --- | --- |
| `directories` | `left`, `right` | zuletzt geöffnetes Verzeichnis je Panel |
| `directories` | `left.drive.<hash>`, `right.drive.<hash>` | letztes Verzeichnis je Laufwerk |
| `directories` | `sort.column` | globale Sortierspalte (`name`, `extension`, `size`, `modified`) |
| `directories` | `sort.direction` | globale Sortierrichtung (`ASCENDING`, `DESCENDING`) |
| `window` | `x`, `y`, `width`, `height`, `maximized` | Fenstergeometrie |
| `remote-profiles` | `<base64url(name)>.name/.protocol/.host/.port/.username/.password/.directory` | gespeicherte FTP-Profile |
| `last-ftp-connection` | `protocol`, `host`, `port`, `username`, `password`, `directory`, `pane` | letzte Verbindung für `Ctrl+F` |

Der Laufwerks-Hash ist der unsigned Hex-Hash des kleingeschriebenen
Root-Pfads.

### 15.2 Portable-Einschränkung

Java Preferences sind **nicht portabel**. Beim Kopieren des Portable-Ordners
auf einen anderen Rechner oder in ein anderes Benutzerprofil wandern die
Einstellungen nicht mit. Insbesondere gespeicherte FTP-Profile und die letzte
Verbindung bleiben im jeweiligen Windows-Benutzerprofil zurück.

### 15.3 Sicherheit

Passwörter werden im Preferences-Store **unverschlüsselt** abgelegt – sowohl
in gespeicherten Profilen als auch in `last-ftp-connection`. Auf gemeinsam
genutzten oder nicht vertrauenswürdigen Windows-Konten sollten keine Passwörter
gespeichert werden.

---

## 16. UI, Styling und Sprache

- Die Oberfläche ist englisch.
- Die Spalte für Dateiendungen heißt `Ext`.
- Die Texte sind direkt im Java-Code hinterlegt; es gibt keine
  ResourceBundle-Lokalisierung.
- Deutsche Code-Kommentare sind zulässig.
- Das Styling liegt in `src/main/resources/cscommander.css`.
- Wichtige Style-Klassen:
  - `app-root` – dunkler Rahmen,
  - `file-pane` / `active-pane` – Dateipanel und aktives Panel,
  - `path-toolbar`, `toolbar`, `statusbar`,
  - `preview-toggle-active` – grüner F3-Button,
  - `media-preview*` – Vorschau,
  - Tabellen- und Zellen-Styles.
- Markierte Einträge werden rot (`#c00000`) dargestellt; Ordnernamen sind blau
  (`#1976d2`).
- Das aktive Panel erhält eine gelbliche Auswahl (`#f0df9b`).

---

## 17. Windows-spezifische Integration

- `FileSystemView` liefert Explorer-Icons.
- `java.awt.Desktop.moveToTrash` nutzt den Windows-Papierkorb.
- `.exe`, `.bat`, `.cmd`, `.com`, `.lnk` werden beim Öffnen über
  `cmd.exe /c start "" <pfad>` gestartet.
- `Open with...` verwendet `rundll32.exe`.
- `Share / Show in Explorer` verwendet `explorer.exe /select,`.
- `openInEditor` bevorzugt `notepad.exe`.
- `WindowsWindowFrame` ist eine JNA-basierte Reparaturroutine, die den nativen
  `WS_OVERLAPPEDWINDOW`-Stil wiederherstellt. Sie wird derzeit **nicht** aus
  `CsCommanderApp` aufgerufen und ist damit toter, aber potenziell nützlicher
  Code. Auf Nicht-Windows-Systemen ist sie ein No-op.
- `RemoteBrowserWindow` ist eine ältere, separate FTP-Fensterimplementierung.
  Sie wird nicht mehr instanziiert; die aktive FTP-UI lebt in `FilePane`.
  Die Klasse wird nur noch als Package-Anker für den Preferences-Knoten
  `remote-profiles` referenziert.

---

## 18. Fehlerbehandlung und Logging

- Es gibt kein Logging-Framework. Diagnosemeldungen gehen über
  `System.err` (Intro, Fensterreparatur, VLC).
- Benutzerfehler werden über `Alert` (ERROR/INFORMATION/CONFIRMATION) und die
  Statusleiste angezeigt.
- Netzwerk- und Dateifehler werden als `IOException` mit Klartextmeldung
  weitergereicht.
- Hintergrund-Tasks setzen `setOnFailed` und zeigen die Ursache an.
- Beim Fensterschließen werden Preferences-Flush-Fehler bewusst ignoriert,
  damit das Schließen nicht blockiert.

---

## 19. Sicherheitsaspekte

### 19.1 Archiv-Extraktion

- Schutz gegen Path Traversal und Zip Slip.
- Absolute Pfade und Laufwerkspfade werden abgelehnt.
- Ziele werden gegen das Zielverzeichnis geprüft.
- Symlinks werden beim Kopieren als Links behandelt, nicht verfolgt.

### 19.2 Remote-Verbindungen

- FTPS prüft das Serverzertifikat per Endpoint-Checking.
- SFTP akzeptiert nur Hosts, die in der OpenSSH-`known_hosts` des Benutzers
  stehen.
- Passwörter werden nur im Speicher gehalten und – wenn der Benutzer speichert
  – unverschlüsselt in Preferences abgelegt.
- Remote-Löschen ist endgültig.

### 19.3 Dateiausführung

- `Enter`/Doppelklick auf `.bat`, `.cmd`, `.exe`, `.com`, `.lnk` führt die
  Datei aus.
- `F4` öffnet Textdateien in einem Editor und führt sie nicht aus.
- Diese Unterscheidung ist bewusst und sollte bei Änderungen erhalten bleiben.

### 19.4 Temp-Dateien

- Remote-Vorschauen, Remote-Bearbeitungen, Archiv-Einzeleinträge und
  Intro-/Sound-Ressourcen werden in temporäre Dateien geschrieben.
- Die Dateien sind mit `deleteOnExit` markiert, werden aber erst beim
  Prozessende automatisch entfernt.
- Der Remote-Preview-Cache bleibt während der Laufzeit bestehen.

---

## 20. Tests und CI

### 20.1 Unit-Tests

Aktuell existieren sieben Tests:

- `FileOperationsTest` (5 Tests):
  - Verzeichnisbaum kopieren,
  - Datei verschieben,
  - Verzeichnisbaum löschen,
  - Kopieren in ein eigenes Unterverzeichnis ablehnen,
  - identische Quelle/Ziel ablehnen.
- `ArchiveServiceTest` (2 Tests):
  - ZIP erzeugen und entpacken,
  - Zip-Slip-Eintrag ablehnen.

Es gibt keine automatisierten UI-, FTP- oder SFTP-Integrationstests.

`maven-surefire-plugin` ist mit `useModulePath=false` konfiguriert, damit die
Tests im Classpath-Modus laufen.

### 20.2 GitHub Actions

`.github/workflows/build.yml`:

- Matrix: `windows-latest`, `ubuntu-latest`
- JDK 27 (Temurin), Maven-Cache
- `mvn --batch-mode clean verify`
- jpackage-App-Image `CsCommander` (App-Version `0.2.3`)
- Windows: MSI-Installer mit Per-User-Installation, Verzeichnisauswahl,
  Startmenü, Shortcut und Upgrade-UUID
- Tags `v*`: zusätzlich Online-Setup und Release-Upload
- Artefakte: App-Image, MSI, optional Online-Setup und Windows-ZIP

Wartungshinweise:

- Die CI verwendet `--app-version 0.2.3`, während `pom.xml` derzeit
  `0.2.2-beta` ist. Diese Werte sollten bei einem Release bewusst
  synchronisiert werden.
- Der CI-Schritt für das Online-Setup liest `setup/OnlineSetup.cs`. Diese Datei
  ist im aktuellen Repository nicht enthalten; Tag-Builds, die den
  Online-Setup-Schritt ausführen, benötigen sie.
- Die CI übergibt derzeit kein `--icon` an jpackage. Das reparierte
  `cscommander_csc.ico` wird von der CI also nicht automatisch verwendet.

---

## 21. Paketierung und Auslieferung

### 21.1 Fat JAR

`mvn clean package` erzeugt das Assembly-JAR mit allen Laufzeitabhängigkeiten.
Es ist die Grundlage für:

- die Portable-BAT,
- `start.bat`,
- den Fallback in `run.cmd`.

### 21.2 Portable Windows-Version

Details stehen in [PORTABLE.md](PORTABLE.md). Kurzfassung:

- `CsCommanderPortable/CsCommander.bat`
- `CsCommanderPortable/CsCommander.jar`
- Start über `javaw`, damit kein Konsolenfenster offen bleibt
- Voraussetzung: Java 27+ mit `javaw` im `PATH`

`CsCommanderPortable/` und `CsCommanderPortable.zip` sind in `.gitignore`
ausgeschlossen und werden lokal bzw. aus dem Build erzeugt.

### 21.3 jpackage / jlink

- `mvn javafx:jlink` erzeugt ein Runtime-Image unter `target/CsCommander`.
- Die CI erzeugt zusätzlich ein jpackage-App-Image und einen MSI-Installer.
- Das jpackage-App-Image enthält eine eigene Java-Runtime und einen
  `CsCommander.exe`-Launcher. Es ist von der BAT+JAR-Portable-Version zu
  unterscheiden.

### 21.4 Versionen

- `pom.xml`: `0.2.2-beta`
- Statustext beim Start: `CsCommander 0.2.2-beta ready ...`
- Portable-JAR-Dateiname enthält `0.2.2-beta`
- CI-App-Version: `0.2.3`

Versionen sind derzeit an mehreren Stellen hartkodiert. Bei einem Release
müssen `pom.xml`, CI, Statusmeldung und Portable-JAR-Name angepasst werden.

---

## 22. Bekannte Einschränkungen und technische Schulden

- `CsCommanderApp` ist sehr groß und enthält UI, Dialoge und Geschäftslogik.
  Weitere Services sollten ausgelagert werden.
- Lokale Kopier-/Verschiebevorgänge und ZIP-Operationen blockieren den
  JavaFX-Thread.
- Kein Fortschritt und keine Abbruchmöglichkeit bei lokalen Kopien.
- Remote-zu-Remote-Transfers fehlen.
- Keine persistente Transfer-Queue, kein Resume.
- Nur eine Remote-Verbindung gleichzeitig.
- SFTP unterstützt im UI nur Passwort-Authentifizierung.
- Passwörter liegen unverschlüsselt in Preferences.
- Die Textsuche ist auf UTF-8 ausgelegt; andere Encodings werden nicht
  erkannt.
- Der Inhaltsvergleich im Detaildialog ist auf 5 MB und Textdateien begrenzt.
- Der Remote-Preview-Cache wird nicht geleert.
- `WindowsWindowFrame` ist ungenutzt.
- `RemoteBrowserWindow` ist eine Altlast und nicht in die Haupt-UI eingebunden.
- Die CI-Online-Setup-Quelle fehlt im Repository.
- Es gibt keine UI- oder Integrationstests.

---

## 23. Erweiterungspunkte

### Neue Dateioperation

1. Testbare Logik in `com.cscommander.fs` ergänzen.
2. UI-Aktion in `CsCommanderApp` bzw. `FilePane` verdrahten.
3. Bei destruktiven Operationen Bestätigung und Fehlerbehandlung ergänzen.
4. Tests für Pfadgrenzen und Fehlerfälle schreiben.
5. `module-info.java` nur bei neuen Modulabhängigkeiten anpassen.

### Neuer Vorschautyp

1. `MediaPreview.supports` und den Konstruktor-Switch erweitern.
2. Renderer implementieren und `close()` sauber aufräumen.
3. Bei Hintergrundarbeit `Task` und `closed`-Flag beachten.
4. F3-/Remote-Preview-Pfade prüfen.

### Neues Remote-Protokoll

1. `RemoteConnectionService.Protocol` erweitern.
2. Verbindungsaufbau, Listing, Upload, Download, Löschen, Rename und
   Verzeichnisoperationen implementieren.
3. Timeouts und Fehlerbehandlung vereinheitlichen.
4. UI-Dialog und Port-Defaults ergänzen.
5. Sicherheitsmodell (Host-Key, TLS, Credentials) dokumentieren.

### Neue UI-Funktion

1. Button/Shortcut in `CsCommanderApp` ergänzen.
2. `FilePane`-Zustand und Auswahlregeln berücksichtigen.
3. Statusmeldung und Fehlerdialog vorsehen.
4. Englische UI-Texte verwenden.
5. Bei Hintergrundarbeit keine UI-Zugriffe außerhalb des FX-Threads.

---

## 24. Tastatur- und Mausreferenz

| Eingabe | Aktion |
| --- | --- |
| `F3` | Vorschau anzeigen/schließen; automatische Vorschau umschalten |
| `F4` | Ausgewählte Datei bearbeiten (Textdateien im Editor, nicht ausführen) |
| `F5` | In das andere Panel kopieren |
| `F6` | In das andere Panel verschieben |
| `F7` | Ordner erstellen |
| `F8` / `Delete` | Auswahl löschen (lokal: Papierkorb; remote: endgültig) |
| `Alt+F7` | Dateisuche |
| `Ctrl+F` | Letzte FTP-Verbindung wiederherstellen |
| `Alt+W` | Wiedergabe Play/Pause, sonst Vorschau umschalten |
| `Enter` | Ordner/Archiv/Datei öffnen |
| `Backspace` | Elternverzeichnis |
| `Tab` | Panel wechseln |
| `Space` | Fokussierten Eintrag markieren/entmarkieren |
| `Context Menu` | Kontextmenü des ausgewählten Eintrags |
| Linksklick auf Icon (≤ 28 px) | Eintrag markieren/entmarkieren |
| Doppelklick | Eintrag öffnen |

---

## 25. Glossar

| Begriff | Bedeutung |
| --- | --- |
| Pane / Panel | Eine der beiden Dateilisten |
| Aktives Panel | Panel mit Fokus; Ziel für Shortcuts und Funktionsleiste |
| Markierung | Von der Auswahl unabhängige Dateimarkierung (rot) |
| Remote | FTP-, FTPS- oder SFTP-Verzeichnis |
| Archivmodus | Schreibgeschütztes Browsen innerhalb eines Archivs |
| Fat JAR | JAR mit allen Laufzeitabhängigkeiten |
| Portable | BAT + JAR, Start über `javaw`, kein gebündeltes Java |
| App-Image | jpackage-Paket mit eigener Java-Runtime und EXE-Launcher |
