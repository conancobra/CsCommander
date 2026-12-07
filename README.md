# CsCommander

CsCommander is a desktop file manager with a dual-pane workflow inspired by classic commander-style file managers. It is an independent project and is not affiliated with or endorsed by Ghisler Software.

## Technology

- Java 27
- Maven 3.9+
- JavaFX 27
- JUnit 5
- Modular Java application with a platform-specific runtime image

## Current development milestone

The `feature/ftp-ftps-sftp` branch contains the following working implementation:

### Local file management
- Two independent file panels with separate current paths
- Directory navigation, parent navigation, direct path entry and directory chooser
- File and folder listing with size and modification date
- Multi-selection in both panels
- Copy and move between local panels, including recursive folder operations
- Permanent delete with confirmation and folder creation
- Rename and file properties from the context menu
- Hidden-file visibility toggle and live filename filter per panel
- ZIP archive creation and extraction with path traversal protection
- Browse ZIP, RAR, ISO, TAR, 7z and other supported archives in the current pane as virtual folders
- Folder icons and distinct blue folder names

### FTP / FTPS / SFTP
- FTP, explicit FTPS and SFTP connections
- Integrated remote browsing: the connected remote directory is displayed directly in one of the two file panels
- Saved connection profiles for protocol, host, port, username, password and initial directory
- Remote directory navigation, upload, download, folder creation, rename and recursive delete
- Recursive folder transfers between local and remote panels
- Visible transfer progress windows for local/remote transfers and folder synchronization
- Local/remote directory comparison with selectable file synchronization in either direction
- FTP controls remain attached to the pane displaying the remote files
- SFTP host keys are checked against the user's OpenSSH `~/.ssh/known_hosts` file

**Credential storage note:** Saved FTP profile passwords are currently stored in the operating system Java Preferences store without encryption. Do not save passwords on a shared or untrusted Windows account.

### Keyboard shortcuts
- F5: copy to the other panel
- F6: move to the other panel
- F7: create a folder
- F8 / Delete: delete selected items
- Alt+F7: search for files by name and optional content
- Enter: open folder or file
- Backspace: parent directory
- Tab: switch active panel
- Space: mark/unmark a local item

## Build and run

Requirements: JDK 27 and Maven 3.9 or newer.

Build and run tests:

```bash
mvn --batch-mode clean verify
```

Run directly from source:

```bash
mvn javafx:run
```

Create a self-contained application image:

```bash
mvn --batch-mode javafx:jlink
```

The application image is written to `target/CsCommander/`; the zipped runtime is written to `target/CsCommander-runtime.zip`.

## Download a packaged application

GitHub Actions builds platform-specific application packages. Open the repository's **Actions** tab, select the latest successful **Build desktop applications** run, and download the artifact for your operating system. Extract the ZIP completely before starting the application.

- Windows x64: start `CsCommander/bin/CsCommander.bat`
- Linux x64: start `CsCommander/bin/CsCommander`

The package includes its own Java runtime and JavaFX libraries. Use the package matching your operating system.

## Known limitations and next development areas

- Remote-to-remote transfers are not yet supported; one panel must be local.
- Transfer progress currently advances by completed items, not by bytes within a large file.
- Transfer cancellation and a persistent transfer queue are not yet implemented.
- FTP profiles are stored locally; password encryption and a dedicated credential manager remain future work.
- SMB, WebDAV, cloud providers, text editor, media player and advanced customization are not implemented yet.
- Runtime behavior against different FTP/SFTP servers still requires broader real-server testing.

## Roadmap

1. Strengthen file operations, transfer error handling, progress and cancellation.
2. Add bookmarks, navigation history, sorting and richer filters.
3. Expand archive writing and archive-to-pane transfers.
4. Add SMB and WebDAV providers.
5. Add cloud integrations and device transfer.
6. Add a text editor and media player.
7. Improve customization, operating-system integration, automated tests and release hardening.

## License

MIT. See [LICENSE](LICENSE).
