# CsCommander

CsCommander is an independent desktop file-manager project inspired by the observable workflows of classic dual-pane commander applications, including Total Commander for Android. It is not affiliated with or endorsed by Ghisler Software. No proprietary Total Commander source code, assets, or branding are included.

## Technology
- Java 27
- Maven 3.9+
- JavaFX 27
- JUnit 5

## Current milestone: 0.2.0-beta — Pilot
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
- Keyboard shortcuts: F5 copy, F6 move, F7 new folder, F8/Delete delete, Enter open, Backspace parent, Tab switch panel

FTP/SFTP/SMB/WebDAV, RAR support, full-content search, editor, media player, cloud integrations, operation queues/progress and advanced customization are not yet implemented. ZIP creation and extraction are included in this pilot.

## Build and run
Requirements: JDK 27 and Maven 3.9 or newer. On Windows run `run-windows.bat`; on Linux run `chmod +x run-linux.sh && ./run-linux.sh`.

```bash
mvn clean verify
mvn javafx:run
```

## Roadmap
1. Phase 1 — Core dual-pane file manager (current)
2. Phase 2 — Reliable file operations, queues, conflict policies, progress and cancellation
3. Phase 3 — Search and archive browsing/creation/extraction (ZIP; RAR subject to library and licensing support)
4. Phase 4 — History, bookmarks, sorting, filters, keyboard and context-menu parity
5. Phase 5 — FTP, SFTP, SMB and WebDAV providers
6. Phase 6 — Cloud adapters and device transfer
7. Phase 7 — Audio/video player and playlists
8. Phase 8 — Text editor
9. Phase 9 — Customization and OS integration
10. Phase 10 — Automated tests, packaging, security and release hardening

## Reference notes
The supplied decompiler archive identifies the Android package `com.ghisler.android.TotalCommander` and includes `TotalCommander.java`, `FileOperationService.java`, `ConfigurationActivity.java`, `DirBrowseActivity.java`, media-player classes, Android manifest/resources, German help and Smali output. Its `ANDROID-RECONSTRUCTION.txt` explicitly warns that Java reconstruction is incomplete and generated bodies are not guaranteed semantically equivalent. CsCommander therefore targets documented and observable behavior rather than copying decompiled implementation details.

## License
MIT. See [LICENSE](LICENSE).
