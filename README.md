# CsCommander

CsCommander is a Windows and Linux desktop file manager with two side-by-side file panels. It is an independent project and is not affiliated with or endorsed by Ghisler Software.

The project is currently in beta.

## Features

### File management

- Browse local folders in two independent panels.
- Copy, move, rename, delete, and create folders.
- Select multiple entries and mark items with Space.
- Show hidden files and folders by default. Toggle their visibility from a file row's context menu.
- Search for files by name and optional content; preview and apply batch renames.
- Compare file contents and compare or synchronize directories.
- Browse supported ZIP, RAR, ISO, TAR, 7z, and other archives inside the current panel.

### Previews

Automatic preview is enabled by default and shows supported selected files in the opposite panel. Press F3 or click its green toolbar button to toggle automatic preview. Use the button in the preview header to return to that panel's directory listing.

- Images: PNG, JPG, GIF, and BMP. Large images are fitted to the preview area; smaller images are shown at their native size.
- PDF: page-by-page preview.
- Text and batch files: read-only preview, limited to 2 MB per file.
- Audio and video: manual playback controls. Playback does not start automatically. Supported formats depend on JavaFX and the available codecs.

### FTP / FTPS / SFTP

- Browse FTP, explicit FTPS, and SFTP connections in either panel.
- Upload and download files, and perform supported remote file operations.
- Compare and synchronize a local directory with a remote directory.
- Validate SFTP host keys using the user's OpenSSH `~/.ssh/known_hosts` file.

**Credential storage:** Saved connection profile passwords are stored in the operating system's Java Preferences store without encryption. Avoid saving passwords on shared or untrusted Windows accounts.

## Keyboard shortcuts

| Shortcut | Action |
| --- | --- |
| F3 | Toggle automatic content preview (green when enabled) |
| F4 | Edit the selected file with the system editor |
| F5 | Copy to the other panel |
| F6 | Move to the other panel |
| F7 | Create a folder |
| F8 / Delete | Delete selected items |
| Alt+F7 | Search for files |
| Enter | Open the selected folder or file |
| Backspace | Go to the parent folder |
| Tab | Switch panels |
| Space | Mark or unmark a local item |

## Build and run

Requirements: JDK 27 and Maven 3.9 or newer. Run Maven commands from the project root, the directory containing `pom.xml`.

Build the project and run its tests:

```bash
mvn --batch-mode clean verify
```

Run the application from source:

```bash
mvn javafx:run
```

## Download and install

GitHub Actions builds x64 packages for Windows and Linux. Open the [Actions page](https://github.com/conancobra/CsCommander/actions), choose a successful **Build desktop applications** run, and download the artifact for your operating system.

- **Windows installer:** open `installers/CsCommander-0.2.3.msi` from the downloaded artifact and follow the setup wizard.
- **Windows app image:** run `CsCommander/CsCommander.exe` from the extracted artifact.
- **Linux app image:** run `CsCommander/bin/CsCommander` from the extracted artifact.

Each package includes its own Java runtime. The Windows installer is currently unsigned.

## Known limitations

- Remote-to-remote transfers are not supported; one panel must be local.
- Transfer progress advances by completed items, not by bytes within a large file.
- Transfer cancellation and a persistent transfer queue are not implemented yet.
- SMB, WebDAV, cloud providers, and a built-in text editor are not implemented yet.
- FTP/SFTP behavior still needs broader testing against real servers.

## License

CsCommander is distributed under the MIT License. See [LICENSE](LICENSE).
