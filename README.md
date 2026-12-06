# CsCommander

CsCommander is an independent desktop file manager inspired by the observable workflows of classic dual-pane commander applications, including Total Commander for Android. It is not affiliated with or endorsed by Ghisler Software. No proprietary Total Commander source code, assets, or branding are included.

## Technology
- Java 27
- Maven 3.9+
- JavaFX 27
- JUnit 5
- Modular Java application with a platform-specific runtime image

## Current milestone: 0.2.2-beta — Standalone desktop pilot
- Two independent file panels with separate current paths
- Directory navigation, parent navigation, direct path entry and directory chooser
- File/folder listing with size and modification date
- Multi-selection
- Copy between panels, including recursive directory copy
- Move between panels
- Permanent delete with confirmation
- Create folder
- Rename and properties from the row context menu
- Hidden-file toggle
- Live filename filter in each panel
- ZIP creation and safe extraction (path traversal protection)
- First remote-browser phase: FTP, explicit FTPS and SFTP connection support in a separate window
- Remote directory listing, upload, download, create folder, rename, and delete files / empty folders
- Remote operations run in background tasks; credentials are kept in memory only
- SFTP server host keys are checked against the user's OpenSSH `~/.ssh/known_hosts` file
- Keyboard shortcuts: F5 copy, F6 move, F7 new folder, F8/Delete delete, Enter open, Backspace parent, Tab switch panel

## Download and start — no separate Java installation required

Every successful GitHub Actions build creates a self-contained application for its operating system. The package includes its own Java runtime and JavaFX libraries.

1. Open the repository's **Actions** tab.
2. Open the latest successful **Build desktop applications** run.
3. Download the matching artifact:
   - `CsCommander-Windows-x64` for Windows 10/11 64-bit
   - `CsCommander-Linux-x64` for Linux 64-bit
4. Extract the downloaded ZIP completely.
5. Start the application:
   - Windows: open `CsCommander/bin/CsCommander.bat`
   - Linux: run `./CsCommander/bin/CsCommander`

The runtime package is operating-system-specific. Do not use the Windows package on Linux or vice versa. The ZIP contains the full runtime image; do not move the executable out of its folder.

## Build from source

Requirements: JDK 27 and Maven 3.9 or newer.

```bash
mvn --batch-mode clean verify
mvn --batch-mode javafx:jlink
```

The self-contained application image is written to `target/CsCommander/`; the zipped runtime is written to `target/CsCommander-runtime.zip`.

To run the application directly from the source project during development:

```bash
mvn javafx:run
```

SMB/WebDAV, RAR support, full-content search, editor, media player, cloud integrations, saved remote connection profiles, dual-pane F5/F6 remote transfers, transfer progress/cancellation and advanced customization are not yet implemented.

## Roadmap
1. Phase 1 — Core dual-pane file manager (current)
2. Phase 2 — Reliable file operations, queues, conflict policies, progress and cancellation
3. Phase 3 — Search and archive browsing/creation/extraction (ZIP; RAR subject to library and licensing support)
4. Phase 4 — History, bookmarks, sorting, filters, keyboard and context-menu parity
5. Phase 5 — FTP, SFTP, SMB and WebDAV providers (FTP/FTPS/SFTP first remote-browser phase added on feature branch)
6. Phase 6 — Cloud adapters and device transfer
7. Phase 7 — Audio/video player and playlists
8. Phase 8 — Text editor
9. Phase 9 — Customization and OS integration
10. Phase 10 — Automated tests, packaging, security and release hardening

## Reference notes
The supplied decompiler archive identifies the Android package `com.ghisler.android.TotalCommander` and includes `TotalCommander.java`, `FileOperationService.java`, `ConfigurationActivity.java`, `DirBrowseActivity.java`, media-player classes, Android manifest/resources, German help and Smali output. Its reconstruction notes warn that Java reconstruction is incomplete and generated bodies are not guaranteed semantically equivalent. CsCommander therefore targets documented and observable behavior rather than copying decompiled implementation details.

## License
MIT. See [LICENSE](LICENSE).
