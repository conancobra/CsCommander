# CsCommander

CsCommander is a Windows and Linux desktop file manager with two side-by-side
file panels. It is an independent project and is not affiliated with or
endorsed by Ghisler Software.

The project is currently in beta.

## Documentation

- [Technical documentation](docs/TECHNICAL.md) – architecture, flows, security,
  build details, and known limitations.
- [Portable Windows build](docs/PORTABLE.md) – BAT + JAR distribution.
- [Contributing](CONTRIBUTING.md)
- [Agent and maintainer instructions](AGENTS.md)

## Features

### File management

- Browse local folders in two independent panels.
- Copy, move, rename, delete, and create folders.
- Select multiple entries and mark items with Space or a click on the icon.
- Sort by name, extension, size, or modified date. The selected column and
  direction are global: they apply to both panels and every folder, and are
  remembered across refreshes and restarts.
- Selecting a drive in one panel follows the other panel's current folder when
  that panel is already on the same drive.
- When you leave a folder, the cursor stays on the folder you came from.
- Show hidden files and folders by default. Toggle their visibility from a
  file row's context menu.
- Search for files by name and optional content; preview and apply batch
  renames.
- Compare file contents and compare or synchronize directories.
- Browse supported ZIP, RAR, ISO, TAR, 7z, and other archives inside the
  current panel.

### Previews

Automatic preview is enabled by default and shows supported selected files in
the opposite panel.

- Press F3 or click the green toolbar button to show or close a preview. If F3
  closes the current preview, automatic preview is disabled until the next F3.
- Use the button in the preview header to return to that panel's directory
  listing.
- Images: PNG, JPG, GIF, and BMP. Large images are fitted to the preview area;
  smaller images are shown at their native size.
- PDF: page-by-page preview.
- Text: read-only preview for TXT, BAT, and other files detected as text.
  Previews are limited to 2 MB per file.
- Audio and video: MP4 and JavaFX-supported formats use the built-in player.
  AVI, MPG/MPEG, WMV, and ASF use the optional VLC media engine and play
  inside the opposite panel.
- FTP/SFTP files can be previewed through a temporary download.

### Editing

- F4 opens the selected file in an editor.
- Text-like files (including `.html`, `.json`, `.xml`, `.bat`, and `.cmd`) are
  opened as plain text. On Windows, Notepad is preferred.
- `.bat` and `.cmd` files are never executed by F4.
- FTP/SFTP files are downloaded, edited locally, and uploaded again when the
  temporary file changes.

### FTP / FTPS / SFTP

- Browse FTP, explicit FTPS, and SFTP connections in either panel.
- Upload and download files, and perform supported remote file operations.
- Compare and synchronize a local directory with a remote directory.
- Validate SFTP host keys using the user's OpenSSH `~/.ssh/known_hosts` file.
- Only one remote connection is active at a time; connecting in the other
  panel moves the connection there.

**Credential storage:** Saved connection profile passwords are stored in the
operating system's Java Preferences store without encryption. Avoid saving
passwords on shared or untrusted Windows accounts.

## Keyboard shortcuts

| Shortcut | Action |
| --- | --- |
| F3 | Show or close preview; toggle automatic preview |
| F4 | Edit the selected file (text files open in a plain editor) |
| F5 | Copy to the other panel |
| F6 | Move to the other panel |
| F7 | Create a folder |
| F8 / Delete | Delete selected items (local: Recycle Bin; remote: permanent) |
| Alt+F7 | Search for files |
| Ctrl+F | Reconnect the last FTP/SFTP connection |
| Alt+W | Play/pause media preview, otherwise toggle automatic preview |
| Enter | Open the selected folder, archive, or file |
| Backspace | Go to the parent folder |
| Tab | Switch panels |
| Space | Mark or unmark the focused item |
| Context Menu | Open the selected row's context menu |
| Click on the icon | Mark or unmark an item |

## Build and run

Requirements: JDK 27 and Maven 3.9 or newer. Run Maven commands from the
project root, the directory containing `pom.xml`.

Build the project and run its tests:

```bash
mvn --batch-mode clean verify
```

Run the application from source:

```bash
mvn javafx:run
```

The build also creates a fat JAR:

```text
target/cscommander-0.2.2-beta-jar-with-dependencies.jar
```

Run it with:

```bash
java -cp target/cscommander-0.2.2-beta-jar-with-dependencies.jar com.cscommander.Launcher
```

### Portable Windows build (BAT + JAR)

The local portable distribution is a folder with a Windows batch file and the
fat JAR:

```text
CsCommanderPortable/
├─ CsCommander.bat
└─ CsCommander.jar
```

Build and refresh it with:

```powershell
mvn --batch-mode clean package
Copy-Item `
  target\cscommander-0.2.2-beta-jar-with-dependencies.jar `
  CsCommanderPortable\CsCommander.jar `
  -Force
Compress-Archive `
  -Path CsCommanderPortable\* `
  -DestinationPath CsCommanderPortable.zip `
  -Force
```

Double-click `CsCommanderPortable\CsCommander.bat`. It starts with `javaw`, so
no console window stays open. Java 27+ with `javaw` on `PATH` is required.
Settings are stored in the Windows Java Preferences store and do not travel
with the folder. See [docs/PORTABLE.md](docs/PORTABLE.md) for details.

## Download and install

GitHub Actions builds x64 packages for Windows and Linux. For a published
version, use the [latest GitHub release](https://github.com/conancobra/CsCommander/releases/latest).

- **Windows online setup:** run `CsCommander-Online-Setup.exe`. It downloads the
  Windows application and verifies its SHA-256 hash.
- **Optional media support:** the online setup can also download the official
  VideoLAN runtime for embedded AVI/MPG playback. Uncheck the media-support
  option to skip that additional download; you can install it later by running
  setup again.
- **Windows offline installer:** use `CsCommander-<version>.msi` if you need to
  install without a network connection.
- **Windows app-image artifact:** `CsCommander-Windows-x64.zip` contains a
  jpackage application image with its own Java runtime. Its launcher is
  `CsCommander.exe`. This is separate from the BAT + JAR portable build above.
- **Linux app image:** download the Linux artifact from the
  [Actions page](https://github.com/conancobra/CsCommander/actions) and run
  `CsCommander/bin/CsCommander`.

The Windows app package includes its own Java runtime. VLC media support is
downloaded directly from VideoLAN and verified with SHA-256. See
[third-party notices](THIRD-PARTY-NOTICES.md) for its license and source links.
Windows installers are currently unsigned.

## Known limitations

- Remote-to-remote transfers are not supported; one panel must be local.
- Transfer progress for remote copies is byte-based, but local copy/move and
  ZIP operations run on the UI thread and may briefly block the window.
- Transfer cancellation and a persistent transfer queue are not implemented
  yet. Cancelling a remote transfer closes the connection.
- Local deletes use the Recycle Bin; remote deletes are permanent.
- SMB, WebDAV, cloud providers, and a built-in text editor are not implemented
  yet.
- FTP/SFTP behavior still needs broader testing against real servers.
- Passwords saved in profiles or for `Ctrl+F` are stored unencrypted.

## License

CsCommander is distributed under the MIT License. See [LICENSE](LICENSE).
