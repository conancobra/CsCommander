# AGENTS.md

Instructions for AI coding agents and maintainers working on CsCommander.

## 1. Read this first

- `README.md` – user-facing features, shortcuts, release notes.
- `docs/TECHNICAL.md` – detailed architecture, flows, security notes, and
  technical debt. Read the relevant section before changing behaviour.
- `docs/PORTABLE.md` – BAT + JAR portable distribution.
- `CONTRIBUTING.md` – contribution rules.

The repository is a JavaFX 27 / Java 27 Maven project. The UI language is
English. German code comments are acceptable.

## 2. Build, test, run

Run commands from the project root (the directory containing `pom.xml`).

| Task | Command |
| --- | --- |
| Full build + tests + fat JAR | `mvn --batch-mode clean verify` |
| Build + tests | `mvn clean package` |
| Run from source | `mvn javafx:run` |
| Run fat JAR | `java -cp target/cscommander-0.2.2-beta-jar-with-dependencies.jar com.cscommander.Launcher` |
| Create jlink image | `mvn clean verify javafx:jlink` |

There are currently 7 unit tests. Run `mvn clean package` (or `verify`) after
every code change that can affect behaviour. Do not claim success without a
successful build.

PowerShell scripts in this project must be invoked with:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File <script>
```

### Portable artifacts

`CsCommanderPortable/` and `CsCommanderPortable.zip` are generated and
git-ignored. After a successful build, update the local portable JAR:

```powershell
Copy-Item `
  target\cscommander-0.2.2-beta-jar-with-dependencies.jar `
  CsCommanderPortable\CsCommander.jar `
  -Force

Compress-Archive `
  -Path CsCommanderPortable\* `
  -DestinationPath CsCommanderPortable.zip `
  -Force
```

Keep `CsCommanderPortable/CsCommander.bat` on `javaw` so no console window
stays open. The portable build requires Java 27+ with `javaw` on `PATH`.

## 3. Architecture map

- `com.cscommander.Launcher` – stable entry point for packaged builds.
- `com.cscommander.CsCommanderApp` – JavaFX application, main window, global
  shortcuts, dialogs, transfer/sync flows, and the inner `FilePane` class.
- `com.cscommander.MediaPreview` – text/image/PDF/audio/video preview.
- `com.cscommander.LibVlcPlayer` – optional libVLC bridge via JNA.
- `com.cscommander.SoundPlayer` – success notification sound and fallbacks.
- `com.cscommander.FileIcons` – cached OS file icons.
- `com.cscommander.WindowsWindowFrame` – dormant native Windows frame repair.
- `com.cscommander.RemoteBrowserWindow` – legacy separate FTP window; only
  used as a Preferences package anchor.
- `com.cscommander.fs.FileOperations` – local copy/move/delete.
- `com.cscommander.fs.FileSearchService` – recursive name/content search.
- `com.cscommander.fs.MultiRenameService` – safe batch rename.
- `com.cscommander.archive.ArchiveService` – archive indexing, extraction,
  ZIP creation.
- `com.cscommander.net.RemoteConnectionService` – FTP/FTPS/SFTP.

`CsCommanderApp` is large by design. Prefer putting testable, non-UI logic in
the service packages. Add tests for destructive operations and path edge cases.

## 4. Invariants and project rules

### UI

- All user-visible strings must be English.
- Keep the column header `Ext` (not `Extension`).
- Do not add a resource bundle unless the project explicitly adopts i18n.
- Keep the classic dual-pane layout and the dark frame / yellow-button style.
- Drive selection: if the other pane already shows the selected drive, adopt
  its current directory instead of this pane's saved directory for that drive.

### F3 preview

- `automaticPreviewEnabled` starts as `true`.
- F3 on a file shown in the opposite pane closes the preview and disables
  automatic preview.
- The next F3 re-enables automatic preview and opens the preview.
- Local previews are shown in the opposite pane.
- Remote previews are downloaded to a temp file and cached by remote path.
- Archive entries are not previewed directly; the user must copy them local.

### F4 editor

- F4 must never execute `.bat`, `.cmd`, `.exe`, `.com`, or `.lnk` files.
- Text files are opened in a plain editor (Notepad on Windows) using
  `MediaPreview.isTextFile`.
- `Enter` / double-click may execute shell files; F4 must not.
- Remote F4 downloads to a temp file and polls for changes before uploading.

### FTP / FTPS / SFTP

- Only one remote connection is supported at a time (`ftpPane`).
- Connecting in the other pane closes/reset the previous remote pane.
- Do not run network operations on the JavaFX thread; use `Task` and daemon
  threads.
- Do not update UI from background threads without `Platform.runLater` or
  `Task` callbacks.
- Remote deletes are permanent; keep the confirmation.
- Remote-to-remote transfers are intentionally unsupported.
- Keep SFTP host-key verification enabled (`loadKnownHosts`).
- Keep FTPS endpoint checking enabled.

### Local file operations

- Keep `FileOperations` behind tests.
- Reject source == target and copying a directory into itself.
- Preserve symlink semantics: copy links as links, do not traverse them when
  deleting.
- Local delete through the UI uses the Recycle Bin; remote delete is permanent.
- Local copy/move currently run on the FX thread; do not make this worse
  without a follow-up plan.
- Sort column and direction are global (one setting shared by both panes and
  every directory), stored in Preferences as `sort.column`/`sort.direction`.
  Keep them applied after refresh and navigation.
- When navigating to the parent folder, the cursor returns to the folder that
  was left (`focusPathAfterRefresh` / remote / archive equivalents).

### Archives

- Keep path-traversal and Zip-Slip checks.
- Reject absolute paths, drive-letter paths, and `..` segments.
- Archive browsing is read-only.
- ZIP creation supports local files only.
- Extraction currently unpacks the whole archive to a temp directory; consider
  large-archive cost before expanding this flow.

### Preferences and secrets

- Preferences live under the `com.cscommander` user node.
- Passwords are stored unencrypted in Java Preferences. Do not add new secret
  storage without documenting the risk.
- Do not commit credentials, private paths, or user files.
- Portable builds do not carry preferences across machines.

### Module system

- `src/main/java/module-info.java` must be updated when adding a module
  dependency.
- Current `requires`: `javafx.controls`, `javafx.media`, `javafx.swing`,
  `java.desktop`, `java.prefs`, `com.sun.jna`, `org.apache.commons.net`,
  `com.hierynomus.sshj`, `arcana`, `org.apache.pdfbox`.

## 5. Where to make common changes

| Change | Location |
| --- | --- |
| Toolbar button / shortcut | `CsCommanderApp.buildTopBar`, `handleShortcut` |
| File list columns / sorting | `FilePane` constructor |
| Marking / selection | `FilePane.toggleMarked`, `selectedEntries`, `selectedPaths` |
| Local copy/move/delete | `CsCommanderApp.transfer`, `deleteSelected`, `FileOperations` |
| Preview type/renderer | `MediaPreview` |
| VLC lookup/playback | `LibVlcPlayer` |
| FTP/SFTP operations | `RemoteConnectionService` |
| FTP UI | `FilePane.showFunctionPanel`, `connectRemote` |
| Archive browse/extract/ZIP | `ArchiveService` |
| Find files | `FileSearchService`, `showFindFilesDialog` |
| Multi-rename | `MultiRenameService`, `multiRenameSelected` |
| Sync/compare | `compareAndSync`, `compareAndSyncLocalFolders`, `compareFilesByContent` |
| Styling | `src/main/resources/cscommander.css` |
| Sound | `SoundPlayer` |
| Preferences | `CsCommanderApp` (`Preferences.userNodeForPackage`) |

## 6. Coding conventions

- Java 27 language level, 4-space indentation, no wildcard imports unless the
  surrounding file already uses them.
- Prefer records for immutable data carriers.
- Keep service classes `final` with a private constructor if they are static
  utilities.
- Use `Task` for background work and daemon threads with descriptive names.
- Use `IOException` with clear user-facing messages for I/O failures.
- Keep UI text English; German comments are fine.
- Do not introduce a logging framework without a project decision.
- Keep changes minimal and consistent with the surrounding code.

## 7. Testing and verification

Before finishing a change:

1. `mvn --batch-mode clean verify` succeeds.
2. All unit tests pass.
3. The portable JAR is refreshed (if a behaviour change is delivered).
4. Manual smoke test:
   - start from source or JAR,
   - switch panels with Tab,
   - F3 preview on/off,
   - F4 on a `.bat` (must open editor, not execute),
   - F5/F6 on a temp file,
   - F7/F8,
   - archive browse/extract if touched,
   - FTP connect/download/upload if touched,
   - sound on success,
   - close the app cleanly.
5. `git status --short` contains no unintended generated files.

## 8. CI and release notes

`.github/workflows/build.yml` builds Windows and Linux app images, a Windows
MSI, and on `v*` tags an online setup plus release assets.

- CI uses app version `0.2.3`; `pom.xml` is `0.2.2-beta`. Keep versions in
  sync when preparing a release.
- The online-setup step expects `setup/OnlineSetup.cs`, which is currently not
  present in the repository. Verify this before creating a release tag.
- The CI does not pass `--icon` to jpackage yet.
- `CsCommander-Windows-x64.zip` is a jpackage app image with `CsCommander.exe`
  and a bundled runtime. It is not the BAT + JAR portable build.

## 9. Known technical debt

See `docs/TECHNICAL.md` section 22 for the full list. Highlights:

- Local copy/move and ZIP operations block the FX thread.
- No remote-to-remote transfer, persistent queue, or resume.
- Only one remote connection at a time.
- SFTP UI supports password auth only.
- Passwords are stored unencrypted in Java Preferences.
- Text search assumes UTF-8.
- Detail content compare is limited to 5 MB text files.
- Remote preview cache is not evicted.
- `WindowsWindowFrame` and `RemoteBrowserWindow` are unused/legacy.
- No UI or integration tests.

## 10. Definition of done

A task is done when:

- the requested behaviour is implemented,
- the build and tests pass,
- documentation is updated if behaviour or commands changed,
- the portable JAR is refreshed when delivering a runtime change,
- no generated artifacts or secrets are staged,
- the final response states what was changed, what was tested, and any
  remaining limitations.
