package com.cscommander;

import javafx.application.Application;
import javafx.concurrent.Task;
import com.cscommander.net.RemoteConnectionService;
import com.cscommander.net.RemoteConnectionService.ConnectionSettings;
import com.cscommander.net.RemoteConnectionService.Protocol;
import com.cscommander.net.RemoteConnectionService.RemoteEntry;
import com.cscommander.fs.MultiRenameService;
import com.cscommander.fs.FileSearchService;
import com.cscommander.archive.ArchiveService;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.stage.StageStyle;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;
import javax.swing.filechooser.FileSystemView;

/** First working CsCommander milestone: independent dual-pane local file browsing. */
public class CsCommanderApp extends Application {
    private FilePane leftPane;
    private FilePane rightPane;
    private FilePane activePane;
    private boolean automaticPreviewEnabled = true;
    private Button previewToggleButton;
    private FilePane ftpPane;
    private FilePane lastFtpPane;
    private String selectedFunction = "None";
    private ComboBox<String> functionSelector;
    private final HBox functionOptionsPanel = new HBox(8);
    private final HBox archiveActionPanel = new HBox(8);
    private Label status;
    private Stage mainStage;
    private Stage introStage;
    private MediaPlayer introPlayer;
    private boolean introFinished;
    private boolean mainReady;
    private boolean restoreMaximizedOnShow;
    private final DateTimeFormatter dateFormat =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    @Override public void start(Stage stage) {
        mainStage = stage;
        boolean introStarted = startIntroSplash();
        if (!introStarted) introFinished = true;

        if (introStarted) {
            // Let the intro window paint (and the video start) before the
            // JavaFX thread is busy assembling the main window.
            PauseTransition delay = new PauseTransition(Duration.millis(250));
            delay.setOnFinished(event -> buildMainWindow(stage));
            delay.play();
        } else {
            buildMainWindow(stage);
        }
    }

    private void buildMainWindow(Stage stage) {
        Preferences panePrefs = Preferences.userNodeForPackage(CsCommanderApp.class).node("directories");
        leftPane = new FilePane(restoreDirectory(panePrefs, "left"), panePrefs, "left");
        rightPane = new FilePane(restoreDirectory(panePrefs, "right"), panePrefs, "right");
        activePane = leftPane;

        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        SplitPane panes = new SplitPane(leftPane, rightPane);
        panes.setDividerPositions(0.5);
        root.setCenter(panes);
        VBox bottomArea = new VBox(buildTopBar(stage), buildFunctionSelector(), buildStatusBar());
        root.setBottom(bottomArea);

        // Use the standard JavaFX decorated window (title bar and resize borders).
        stage.initStyle(StageStyle.DECORATED);
        stage.setResizable(true);

        // Fit the default window into the usable display area (excluding the taskbar).
        // The last normal window bounds are restored from user preferences below.
        javafx.geometry.Rectangle2D visualBounds = Screen.getPrimary().getVisualBounds();
        double initialWidth = Math.min(1280, visualBounds.getWidth() * 0.90);
        double initialHeight = Math.min(780, visualBounds.getHeight() * 0.85);
        Preferences windowPrefs = Preferences.userNodeForPackage(CsCommanderApp.class)
                .node("window");
        double savedWidth = windowPrefs.getDouble("width", initialWidth);
        double savedHeight = windowPrefs.getDouble("height", initialHeight);
        double savedX = windowPrefs.getDouble("x",
                visualBounds.getMinX() + (visualBounds.getWidth() - initialWidth) / 2);
        double savedY = windowPrefs.getDouble("y",
                visualBounds.getMinY() + (visualBounds.getHeight() - initialHeight) / 2);

        // Clamp saved geometry to the current usable display. This also handles
        // a monitor being disconnected or the Windows taskbar/display changing.
        double restoredWidth = Math.max(640, Math.min(savedWidth, visualBounds.getWidth()));
        double restoredHeight = Math.max(420, Math.min(savedHeight, visualBounds.getHeight()));
        double restoredX = Math.max(visualBounds.getMinX(),
                Math.min(savedX, visualBounds.getMaxX() - restoredWidth));
        double restoredY = Math.max(visualBounds.getMinY(),
                Math.min(savedY, visualBounds.getMaxY() - restoredHeight));
        boolean restoreMaximized = windowPrefs.getBoolean("maximized", false);

        Scene scene = new Scene(root, restoredWidth, restoredHeight);
        scene.getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/cscommander.css")).toExternalForm());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::handleShortcut);
        stage.setTitle("CsCommander");
        stage.setMinWidth(Math.min(640, restoredWidth));
        stage.setMinHeight(Math.min(420, restoredHeight));
        stage.setWidth(restoredWidth);
        stage.setHeight(restoredHeight);
        stage.setX(restoredX);
        stage.setY(restoredY);
        stage.setScene(scene);
        // The window is revealed once the intro has finished (or immediately
        // when no intro video is available); see revealMainWindowIfReady().

        // Persist normal bounds only while the window is not maximized, so the
        // maximized monitor dimensions never overwrite the user's normal size.
        Runnable saveNormalBounds = () -> {
            if (!stage.isMaximized() && !stage.isFullScreen()) {
                windowPrefs.putDouble("x", stage.getX());
                windowPrefs.putDouble("y", stage.getY());
                windowPrefs.putDouble("width", stage.getWidth());
                windowPrefs.putDouble("height", stage.getHeight());
            }
        };
        stage.xProperty().addListener((obs, oldValue, newValue) -> saveNormalBounds.run());
        stage.yProperty().addListener((obs, oldValue, newValue) -> saveNormalBounds.run());
        stage.widthProperty().addListener((obs, oldValue, newValue) -> saveNormalBounds.run());
        stage.heightProperty().addListener((obs, oldValue, newValue) -> saveNormalBounds.run());
        stage.maximizedProperty().addListener((obs, wasMaximized, isMaximized) -> {
            windowPrefs.putBoolean("maximized", isMaximized);
            if (!isMaximized) javafx.application.Platform.runLater(saveNormalBounds);
        });
        stage.setOnCloseRequest(event -> {
            // Never perform network shutdown on the JavaFX application thread.
            // A stalled FTP/FTPS/SFTP disconnect must not prevent the window from closing.
            RemoteConnectionService leftConnection = leftPane.remoteConnection;
            RemoteConnectionService rightConnection = rightPane.remoteConnection;
            Thread connectionCleanup = new Thread(() -> {
                if (leftConnection != null) leftConnection.close();
                if (rightConnection != null && rightConnection != leftConnection) rightConnection.close();
            }, "connection-shutdown");
            connectionCleanup.setDaemon(true);
            connectionCleanup.start();

            windowPrefs.putBoolean("maximized", stage.isMaximized());
            saveNormalBounds.run();
            panePrefs.put("left", leftPane.currentDirectory.toString());
            panePrefs.put("right", rightPane.currentDirectory.toString());
            try {
                windowPrefs.flush();
                panePrefs.flush();
            } catch (java.util.prefs.BackingStoreException ignored) { }
        });

        restoreMaximizedOnShow = restoreMaximized;

        // On startup, place the cursor on the parent-directory entry
        // in the left pane, ready for immediate keyboard navigation.
        leftPane.focusParentAfterRefresh = true;
        rightPane.focusParentAfterRefresh = true;
        refreshBoth();
        leftPane.activate();
        mainReady = true;
        revealMainWindowIfReady();
    }

    /**
     * Plays the intro video on a small splash window while the main window is
     * being built. Returns {@code true} when a video is actually playing.
     */
    private boolean startIntroSplash() {
        Path video = resolveIntroVideo();
        if (video == null) return false;
        try {
            Media media = new Media(video.toUri().toString());
            MediaPlayer player = new MediaPlayer(media);
            MediaView view = new MediaView(player);
            view.setPreserveRatio(true);
            double width = 960;
            double height = 540;
            view.setFitWidth(width);
            view.setFitHeight(height);

            StackPane root = new StackPane(view);
            root.setStyle("-fx-background-color: black;");
            Scene scene = new Scene(root, width, height);
            scene.setOnMouseClicked(event -> finishIntro());
            scene.setOnKeyPressed(event -> finishIntro());

            Stage splash = new Stage(StageStyle.UNDECORATED);
            splash.setTitle("CsCommander");
            splash.setAlwaysOnTop(true);
            splash.setScene(scene);
            javafx.geometry.Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
            splash.setX(bounds.getMinX() + (bounds.getWidth() - width) / 2);
            splash.setY(bounds.getMinY() + (bounds.getHeight() - height) / 2);

            player.setOnEndOfMedia(this::finishIntro);
            player.setOnError(() -> {
                MediaPlayer failedPlayer = introPlayer;
                System.err.println("Intro video could not be played: "
                        + (failedPlayer == null || failedPlayer.getError() == null
                                ? "unknown error" : failedPlayer.getError().getMessage()));
                finishIntro();
            });

            introPlayer = player;
            introStage = splash;
            splash.show();
            player.play();
            return true;
        } catch (RuntimeException ex) {
            System.err.println("Intro video could not be opened: " + ex.getMessage());
            return false;
        }
    }

    /** Skips the intro and reveals the main window as soon as it is ready. */
    private void finishIntro() {
        if (introFinished) return;
        introFinished = true;
        revealMainWindowIfReady();
    }

    private void revealMainWindowIfReady() {
        if (!introFinished || !mainReady || mainStage == null || mainStage.isShowing()) return;
        if (introPlayer != null) {
            introPlayer.stop();
            introPlayer.dispose();
            introPlayer = null;
        }
        if (introStage != null) {
            introStage.close();
            introStage = null;
        }
        mainStage.show();
        if (restoreMaximizedOnShow) {
            javafx.application.Platform.runLater(() -> mainStage.setMaximized(true));
        }
        javafx.application.Platform.runLater(() -> {
            leftPane.restoreParentFocusIfNeeded();
            leftPane.focusList();
        });
        // Startup message to verify changes are active - show in status bar
        if (status != null) {
            status.setText("CsCommander 0.2.2-beta ready - changes compiled successfully. Press F3 for preview.");
        }
    }

    /**
     * Finds the intro video. A path passed with {@code -Dcscommander.intro=...}
     * wins, followed by an {@code intro.mp4} next to the running application.
     * Finally the copy bundled in the application resources is extracted to a
     * temporary file so it can be played even from inside a jar.
     */
    private Path resolveIntroVideo() {
        String override = System.getProperty("cscommander.intro");
        if (override != null && !override.isBlank()) {
            Path path = Path.of(override);
            if (Files.isRegularFile(path)) return path;
        }

        List<Path> candidates = new ArrayList<>();
        candidates.add(Path.of(System.getProperty("user.dir", "."), "intro.mp4"));
        try {
            Path codeSource = Path.of(CsCommanderApp.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            Path directory = Files.isDirectory(codeSource) ? codeSource : codeSource.getParent();
            if (directory != null) candidates.add(directory.resolve("intro.mp4"));
        } catch (Exception ignored) {
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) return candidate;
        }

        java.net.URL resource = getClass().getResource("/intro.mp4");
        if (resource == null) return null;
        try {
            if ("file".equalsIgnoreCase(resource.getProtocol())) {
                return Path.of(resource.toURI());
            }
            Path temp = Files.createTempFile("cscommander-intro", ".mp4");
            temp.toFile().deleteOnExit();
            try (var input = resource.openStream()) {
                Files.copy(input, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return temp;
        } catch (Exception ex) {
            System.err.println("Bundled intro video could not be read: " + ex.getMessage());
            return null;
        }
    }

    private HBox buildTopBar(Stage stage) {
        previewToggleButton = button("F3  Preview", e -> {
            if (activePane != null) activePane.viewSelected();
        });
        updatePreviewToggleAppearance();
        Button edit = button("F4  Edit", e -> {
            if (activePane != null) activePane.editSelected();
        });
        Button copy = button("F5  Copy", e -> copySelected());
        Button move = button("F6  Move", e -> moveSelected());
        Button mkdir = button("F7  New folder", e -> createFolder());
        Button delete = button("F8  Delete", e -> deleteSelected());
        Button pack = button("Pack ZIP", e -> packSelected(stage));
        Button extract = button("Extract ZIP", e -> extractSelected(stage));
        Button multiRename = button("Multi-rename", e -> multiRenameSelected());
        Button findFiles = button("Find files", e -> showFindFilesDialog());
        Button refresh = button("Refresh", e -> refreshBoth());
        Button swap = button("Swap panes", e -> {
            SplitPane split = (SplitPane) ((BorderPane) stage.getScene().getRoot()).getCenter();
            split.getItems().setAll(rightPane, leftPane);
            FilePane temp = leftPane;
            leftPane = rightPane;
            rightPane = temp;
            activePane = leftPane;
            activePane.activate();
        });
        HBox bar = new HBox(8, previewToggleButton, edit, copy, move, mkdir, delete, pack, extract,
                multiRename, findFiles, refresh, swap);
        bar.setPadding(new Insets(10));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("toolbar");
        return bar;
    }

    private void toggleAutomaticPreview() {
        automaticPreviewEnabled = !automaticPreviewEnabled;
        updatePreviewToggleAppearance();
        if (automaticPreviewEnabled) {
            if (activePane != null) activePane.refreshSelectedMediaPreview();
        } else {
            leftPane.closeMediaPreview();
            rightPane.closeMediaPreview();
        }
    }

    private void updatePreviewToggleAppearance() {
        if (previewToggleButton == null) return;
        previewToggleButton.getStyleClass().remove("preview-toggle-active");
        if (automaticPreviewEnabled) previewToggleButton.getStyleClass().add("preview-toggle-active");
        previewToggleButton.setTooltip(new Tooltip(automaticPreviewEnabled
                ? "Automatic content preview is on (F3)"
                : "Automatic content preview is off (F3)"));
    }

    private HBox buildFunctionSelector() {
        Label label = new Label("Functions:");
        ComboBox<String> selector = new ComboBox<>(FXCollections.observableArrayList(
                "None", "FTP / SFTP", "Directory Sync", "File Sync"));
        functionSelector = selector;
        selector.setValue("None");
        selector.setOnAction(e -> {
            selectedFunction = selector.getValue() == null ? "None" : selector.getValue();
            updateFunctionPanels();
        });

        functionOptionsPanel.setAlignment(Pos.CENTER_LEFT);
        functionOptionsPanel.setPadding(new Insets(0, 0, 0, 10));
        archiveActionPanel.setAlignment(Pos.CENTER_RIGHT);
        Button archiveCopy = button("Copy to other pane", e -> copyArchiveSelectionToOtherPane());
        Button archiveExtract = button("Extract…", e -> extractArchiveSelection());
        archiveActionPanel.getChildren().addAll(archiveCopy, archiveExtract);
        archiveActionPanel.setVisible(false);
        archiveActionPanel.setManaged(false);

        HBox bar = new HBox(10, label, selector, functionOptionsPanel, archiveActionPanel);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(5, 10, 5, 10));
        HBox.setHgrow(functionOptionsPanel, Priority.ALWAYS);
        HBox.setHgrow(archiveActionPanel, Priority.NEVER);
        bar.getStyleClass().add("toolbar");
        return bar;
    }

    private void updateFunctionPanels() {
        if (activePane == null) return;
        activePane.showFunctionPanel(selectedFunction);
        boolean archiveVisible = activePane.isBrowsingArchive();
        archiveActionPanel.setVisible(archiveVisible);
        archiveActionPanel.setManaged(archiveVisible);
    }

    /** Detaches an FTP connection from a pane and returns it to its local directory. */
    private void resetFtpPane(FilePane pane) {
        if (pane == null) return;
        if (pane.remoteConnection != null) {
            pane.remoteConnection.close();
            pane.remoteConnection = null;
        }
        pane.remoteMode = false;
        pane.remoteDirectory = "/";
        pane.refresh();
    }
    private HBox buildStatusBar() {
        status = new Label("Ready");
        HBox bar = new HBox(status);
        bar.setPadding(new Insets(8, 12, 8, 12));
        bar.getStyleClass().add("statusbar");
        return bar;
    }

    private Button button(String text, javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        Button button = new Button(text);
        button.setOnAction(action);
        return button;
    }

    private void handleShortcut(KeyEvent event) {
        // Let text fields handle Backspace/Delete themselves. Otherwise these
        // global shortcuts navigate to the parent or delete a file while the
        // user is editing the filter text.
        if (event.getTarget() instanceof TextInputControl
                && (event.getCode() == KeyCode.BACK_SPACE || event.getCode() == KeyCode.DELETE)) {
            return;
        }

        if (event.isControlDown() && event.getCode() == KeyCode.F) {
            reconnectLastFtpConnection();
            event.consume();
        }
        else if (event.isAltDown() && event.getCode() == KeyCode.F7) { showFindFilesDialog(); event.consume(); }
        else if (event.getCode() == KeyCode.F3 && activePane != null) { activePane.viewSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F4 && activePane != null) { activePane.editSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F5) { copySelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F6) { moveSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F7) { createFolder(); event.consume(); }
        else if (event.getCode() == KeyCode.F8 || event.getCode() == KeyCode.DELETE) { deleteSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.ENTER && activePane != null) { activePane.openSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.BACK_SPACE && activePane != null) { activePane.goParent(); event.consume(); }
        else if (event.getCode() == KeyCode.TAB) {
            activePane = activePane == leftPane ? rightPane : leftPane;
            activePane.activate();
            activePane.focusList();
            event.consume();
        }
        else if (event.isAltDown() && event.getCode() == KeyCode.W) {
            if (activePane != null) {
                MediaPreview preview = activePane.getMediaPreview();
                if (preview != null) {
                    preview.togglePlay();
                } else {
                    // If media preview is not currently open, try toggling automatic preview or opening media of selected item
                    toggleAutomaticPreview();
                }
            }
            event.consume();
        }
    }

    private void reconnectLastFtpConnection() {
        Preferences last = Preferences.userNodeForPackage(CsCommanderApp.class).node("last-ftp-connection");
        String host = last.get("host", "");
        if (host.isBlank()) {
            setStatus("No previous FTP connection saved.");
            return;
        }

        ConnectionSettings settings;
        try {
            settings = new ConnectionSettings(
                    Protocol.valueOf(last.get("protocol", "FTP")),
                    host,
                    Integer.parseInt(last.get("port", "21")),
                    last.get("username", ""),
                    last.get("password", ""),
                    last.get("directory", "/"));
        } catch (RuntimeException ex) {
            setStatus("The saved FTP connection is invalid.");
            return;
        }

        FilePane pane = activePane != null ? activePane
                : (lastFtpPane != null ? lastFtpPane
                : ("right".equals(last.get("pane", "left")) ? rightPane : leftPane));
        if (ftpPane != null && ftpPane != pane) {
            resetFtpPane(ftpPane);
        }
        if (pane.remoteConnection != null) {
            pane.remoteConnection.close();
            pane.remoteConnection = null;
        }
        pane.remoteMode = false;
        ftpPane = pane;
        lastFtpPane = pane;
        activePane = pane;
        selectedFunction = "FTP / SFTP";
        if (functionSelector != null) functionSelector.setValue(selectedFunction);
        pane.activate();
        setStatus("Reconnecting to " + settings.host() + "…");

        Task<RemoteConnectionService> task = new Task<>() {
            @Override protected RemoteConnectionService call() throws Exception {
                return new RemoteConnectionService(settings);
            }
        };
        task.setOnSucceeded(e -> {
            pane.remoteConnection = task.getValue();
            pane.remoteMode = true;
            ftpPane = pane;
            lastFtpPane = pane;
            pane.remoteDirectory = pane.remoteConnection.currentDirectory();
            pane.activate();
            pane.refresh();
            setStatus("Reconnected: " + settings.host());
            SoundPlayer.notifySuccess();
        });
        task.setOnFailed(e -> {
            pane.remoteConnection = null;
            pane.remoteMode = false;
            setStatus("FTP connection failed: "
                    + (task.getException() == null ? "Unknown error" : task.getException().getMessage()));
        });
        Thread worker = new Thread(task, "ftp-reconnect");
        worker.setDaemon(true);
        worker.start();
    }

    private void copySelected() {
        if (activePane.isBrowsingArchive()) copyArchiveSelectionToOtherPane();
        else transfer(false);
    }
    private void moveSelected() {
        if (activePane.isBrowsingArchive()) {
            info("Archive contents are read-only. Use Copy or Extract.");
            return;
        }
        transfer(true);
    }

    private void copyArchiveSelectionToOtherPane() {
        FilePane target = activePane == leftPane ? rightPane : leftPane;
        if (target.remoteMode || target.isBrowsingArchive()) {
            info("Choose a local folder in the other pane as the copy destination.");
            return;
        }
        extractArchiveSelection(target, target.currentDirectory);
    }

    private void extractArchiveSelection() {
        if (!activePane.isBrowsingArchive()) return;
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose extraction destination");
        chooser.setInitialDirectory(activePane.currentDirectory.toFile());
        java.io.File selected = chooser.showDialog(activePane.getScene().getWindow());
        if (selected != null) extractArchiveSelection(activePane, selected.toPath());
    }

    private void extractArchiveSelection(FilePane targetPane, Path targetDirectory) {
        FilePane sourcePane = activePane;
        List<FileEntry> selected = sourcePane.selectedEntries().stream()
                .filter(item -> item.archive() && !item.isParent()).toList();
        if (selected.isEmpty()) { info("Select one or more items inside the archive first."); return; }
        Path archive = sourcePane.archiveFile();
        List<String> entryPaths = selected.stream().map(FileEntry::archiveEntryPath).toList();
        Set<String> names = new HashSet<>();
        List<Path> conflicts = new ArrayList<>();
        for (String entryPath : entryPaths) {
            String name = entryPath.substring(entryPath.lastIndexOf('/') + 1);
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                info("The selection contains different items with the same name: " + name);
                return;
            }
            Path destination = targetDirectory.resolve(name).normalize();
            if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) conflicts.add(destination);
        }
        boolean replaceExisting = false;
        if (!conflicts.isEmpty()) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    conflicts.size() + " destination item(s) already exist. Replace them?",
                    ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Destination already contains matching names");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            replaceExisting = true;
        }
        boolean replace = replaceExisting;
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ArchiveService.extractSelection(archive, entryPaths, targetDirectory, replace);
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            targetPane.refresh();
            setStatus("Copied " + selected.size() + " archive item(s) to " + targetDirectory);
        });
        task.setOnFailed(event -> error("Archive extraction failed", new IOException(
                String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
        Thread worker = new Thread(task, "archive-extract-selection");
        worker.setDaemon(true);
        worker.start();
        setStatus("Extracting " + selected.size() + " archive item(s)…");
    }

    private void packSelected(Stage stage) {
        if (activePane.remoteMode) { info("ZIP archives can currently only be created from local files."); return; }
        List<Path> selected = activePane.selectedPaths();        if (selected.isEmpty()) { info("Select files or folders to pack."); return; }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Create ZIP archive");
        chooser.setInitialFileName("archive.zip");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP archive", "*.zip"));
        Path current = activePane.currentDirectory;
        chooser.setInitialDirectory(current.toFile());
        var destination = chooser.showSaveDialog(stage);
        if (destination == null) return;
        try {
            com.cscommander.archive.ArchiveService.createZip(selected, destination.toPath());
            activePane.refresh();
            setStatus("Created ZIP: " + destination.getName());
        } catch (IOException ex) { error("ZIP creation failed", ex); }
    }

    private void extractSelected(Stage stage) {
        if (activePane.isBrowsingArchive()) {
            extractArchiveSelection();
            return;
        }
        if (activePane.remoteMode) { info("ZIP extraction is currently available only for local files."); return; }
        List<Path> selected = activePane.selectedPaths();
        if (selected.size() != 1 || !selected.get(0).getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            info("Select exactly one .zip file to extract.");
            return;
        }
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose extraction destination");
        chooser.setInitialDirectory(activePane.currentDirectory.toFile());
        var destination = chooser.showDialog(stage);
        if (destination == null) return;
        try {
            com.cscommander.archive.ArchiveService.extractZip(selected.get(0), destination.toPath());
            activePane.refresh();
            setStatus("Extracted " + selected.get(0).getFileName() + " to " + destination);
        } catch (IOException ex) { error("ZIP extraction failed", ex); }
    }

    private void transfer(boolean move) {
        FilePane source = activePane;
        FilePane target = source == leftPane ? rightPane : leftPane;
        List<FileEntry> selected = source.selectedEntries();
        if (selected.isEmpty()) { info("Select files or folders first."); return; }

        if (source.remoteMode == target.remoteMode) {
            if (source.remoteMode) {
                info("Remote-to-remote transfer is not supported. Use one local pane as the destination.");
                return;
            }
            try {
                for (FileEntry item : selected) {
                    Path from = item.path();
                    Path to = target.currentDirectory.resolve(from.getFileName());
                    if (Files.exists(to)) {
                        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                                "Overwrite " + to.getFileName() + "?", ButtonType.YES, ButtonType.NO);
                        confirm.setHeaderText("Destination already exists");
                        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) continue;
                    }
                    if (move) movePath(from, to); else copyPath(from, to);
                }
                source.refresh(); target.refresh();
                setStatus((move ? "Moved " : "Copied ") + selected.size() + " item(s)");
                SoundPlayer.notifySuccess();
            } catch (IOException ex) { error("File operation failed", ex); }
            return;
        }

        FilePane localPane = source.remoteMode ? target : source;
        FilePane remotePane = source.remoteMode ? source : target;
        RemoteConnectionService connection = remotePane.remoteConnection;
        if (connection == null) { info("Connect the FTP pane first."); return; }
        Alert overwrite = new Alert(Alert.AlertType.CONFIRMATION,
                "Overwrite files or folders that already exist in the destination?",
                ButtonType.YES, ButtonType.NO);
        overwrite.setHeaderText("FTP file transfer");
        if (overwrite.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        long totalBytes = selected.stream().mapToLong(FileEntry::size).sum();
        boolean downloading = source.remoteMode;
        Dialog<Void> transferDialog = new Dialog<>();
        transferDialog.initModality(javafx.stage.Modality.NONE);
        transferDialog.setTitle("Data transfer");
        transferDialog.setHeaderText(downloading ? "Downloading files…" : "Uploading files…");

        Label currentFileLabel = new Label("File: preparing…");
        Label currentSizeLabel = new Label("File size: —");
        ProgressBar currentFileProgress = new ProgressBar(-1);
        currentFileProgress.setPrefWidth(390);
        Label overallLabel = new Label("Overall: 0 of " + selected.size() + " items");
        Label totalSizeLabel = new Label("Total size: calculating…");
        Label speedLabel = new Label("Speed: —");
        ProgressBar overallProgress = new ProgressBar(0);
        overallProgress.setPrefWidth(390);
        VBox transferContent = new VBox(8, currentFileLabel, currentSizeLabel,
                currentFileProgress, new Separator(), overallLabel, totalSizeLabel, speedLabel, overallProgress);
        transferContent.setPadding(new Insets(12));
        transferDialog.getDialogPane().setContent(transferContent);
        transferDialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                int completed = 0;
                long completedBytes = 0;
                long transferTotalBytes = totalBytes;
                for (FileEntry item : selected) {
                    if (item.directory()) {
                        transferTotalBytes += downloading
                                ? connection.remoteDirectorySize(item.remotePath())
                                : directorySize(item);
                    }
                }
                final long totalForProgress = transferTotalBytes;
                javafx.application.Platform.runLater(() ->
                        totalSizeLabel.setText("Total size: " + humanSize(totalForProgress)));
                long transferStarted = System.nanoTime();
                updateProgress(0, Math.max(1, transferTotalBytes));
                for (FileEntry item : selected) {
                    if (isCancelled()) break;
                    long itemSize = item.directory()
                            ? (downloading ? connection.remoteDirectorySize(item.remotePath())
                                            : directorySize(item))
                            : item.size();
                    updateMessage(item.name());
                    long baseBytes = completedBytes;
                    javafx.application.Platform.runLater(() -> {
                        currentFileLabel.setText((downloading ? "Downloading: " : "Uploading: ") + item.name());
                        currentSizeLabel.setText("File size: " + humanSize(itemSize));
                        currentFileProgress.setProgress(itemSize > 0 ? 0 : -1);
                    });
                    String name = item.name();
                    if (source.remoteMode) {
                        Path destination = localPane.currentDirectory.resolve(name);
                        if (item.directory()) {
                            connection.downloadDirectory(item.remotePath(), destination,
                                    bytes -> reportDownloadProgress(bytes, itemSize, baseBytes,
                                            totalForProgress, transferStarted, currentFileProgress,
                                            overallProgress, speedLabel));
                            if (move) connection.deleteRecursively(
                                    new RemoteEntry(item.name(), item.remotePath(), true, 0, 0));
                        } else {
                            connection.download(item.remotePath(), destination,
                                    bytes -> reportDownloadProgress(bytes, itemSize, baseBytes,
                                            totalForProgress, transferStarted, currentFileProgress,
                                            overallProgress, speedLabel));
                            if (move) connection.delete(
                                    new RemoteEntry(item.name(), item.remotePath(), false, item.size(), 0));
                        }
                    } else {
                        String destination = remotePane.remoteDirectory +
                                (remotePane.remoteDirectory.endsWith("/") ? "" : "/") + name;
                        if (item.directory()) connection.uploadDirectory(item.path(), destination);
                        else connection.upload(item.path(), destination);
                        if (move) deleteTree(item.path());
                    }
                    completed++;
                    completedBytes += itemSize;
                    int done = completed;
                    long bytesDone = completedBytes;
                    javafx.application.Platform.runLater(() -> {
                        currentFileProgress.setProgress(1);
                        overallProgress.setProgress(Math.min(1.0, (double) bytesDone / Math.max(1L, totalForProgress)));
                        overallLabel.setText("Overall: " + done + " of " + selected.size() + " items");
                        totalSizeLabel.setText("Transferred: " + humanSize(bytesDone) + " of " + humanSize(totalForProgress));
                    });
                    updateProgress(completedBytes, Math.max(1, transferTotalBytes));
                    long elapsedNanos = Math.max(1L, System.nanoTime() - transferStarted);
                    double bytesPerSecond = completedBytes * 1_000_000_000.0 / elapsedNanos;
                    String speed = humanSize((long) bytesPerSecond) + "/s";
                    javafx.application.Platform.runLater(() -> speedLabel.setText("Speed: " + speed));
                }
                return null;
            }
        };
        task.messageProperty().addListener((obs, oldValue, newValue) ->
                currentFileLabel.setText((downloading ? "Downloading: " : "Uploading: ") + newValue));
        // Progress is updated from actual transferred bytes, not just completed items.

        // Both the title-bar X and the visible CLOSE button cancel the live transfer.
        Runnable cancelTransfer = () -> {
            if (task.isDone()) return;
            task.cancel(true);
            currentFileLabel.setText("Cancelling transfer…");
            Thread abort = new Thread(connection::close, "ftp-transfer-abort");
            abort.setDaemon(true);
            abort.start();
            if (remotePane.remoteConnection == connection) {
                remotePane.remoteConnection = null;
                remotePane.remoteMode = false;
                if (ftpPane == remotePane) ftpPane = null;
                // Keep the selected FTP function when the transfer dialog is closed.
                updateFunctionPanels();
            }
        };
        javafx.scene.Node closeButton = transferDialog.getDialogPane().lookupButton(ButtonType.CLOSE);
        closeButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> cancelTransfer.run());
        transferDialog.setOnCloseRequest(event -> cancelTransfer.run());
        task.setOnSucceeded(e -> {
            transferDialog.close();
            source.refresh(); target.refresh();
            setStatus((move ? "Moved " : "Transferred ") + selected.size() + " item(s) between local and FTP");
            SoundPlayer.notifySuccess();
        });
        task.setOnCancelled(e -> {
            transferDialog.close();
            setStatus("FTP transfer cancelled; connection was closed.");
        });
        task.setOnFailed(e -> {
            transferDialog.close();
            error("FTP transfer failed", new IOException(
                    String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage())));
        });
        transferDialog.show();
        Thread worker = new Thread(task, "ftp-transfer");
        worker.setDaemon(true);
        worker.start();
    }

    private void reportDownloadProgress(long currentBytes, long currentFileSize, long completedBytes,
                                        long totalBytes, long startedNanos, ProgressBar currentBar,
                                        ProgressBar overallBar, Label speedLabel) {
        javafx.application.Platform.runLater(() -> {
            if (currentFileSize > 0) currentBar.setProgress(Math.min(1.0, (double) currentBytes / currentFileSize));
            long totalDone = completedBytes + currentBytes;
            overallBar.setProgress(Math.min(1.0, (double) totalDone / Math.max(1L, totalBytes)));
            long elapsed = Math.max(1L, System.nanoTime() - startedNanos);
            double bytesPerSecond = totalDone * 1_000_000_000.0 / elapsed;
            speedLabel.setText("Speed: " + humanSize((long) bytesPerSecond) + "/s");
        });
    }

    private static long directorySize(FileEntry entry) {
        if (entry.remote()) return 0L;
        try (var walk = Files.walk(entry.path())) {
            return walk.filter(Files::isRegularFile).mapToLong(path -> {
                try { return Files.size(path); } catch (IOException ignored) { return 0L; }
            }).sum();
        } catch (IOException ignored) { return 0L; }
    }

    private void compareAndSync() {
        if (!leftPane.remoteMode && !rightPane.remoteMode) {
            compareAndSyncLocalFolders();
            return;
        }
        FilePane source = activePane;
        FilePane target = source == leftPane ? rightPane : leftPane;
        FilePane local = source.remoteMode ? target : source;
        FilePane remote = source.remoteMode ? source : target;
        if (local.remoteMode || !remote.remoteMode || remote.remoteConnection == null) {
            info("One pane must be local and the other connected to FTP / SFTP for comparison.");
            return;
        }
        Task<List<SyncRow>> task = new Task<>() {
            @Override protected List<SyncRow> call() throws Exception {
                Map<String, SyncFile> localFiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                try (var walk = Files.walk(local.currentDirectory)) {
                    for (Path path : walk.filter(Files::isRegularFile).toList()) {
                        String relative = local.currentDirectory.relativize(path).toString().replace('\\', '/');
                        localFiles.put(relative, new SyncFile(path, null, Files.size(path),
                                Files.getLastModifiedTime(path).toMillis()));
                    }
                }
                Map<String, SyncFile> remoteFiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                collectRemoteFiles(remote.remoteConnection, remote.remoteDirectory,
                        remote.remoteDirectory, remoteFiles);
                Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                all.addAll(localFiles.keySet());
                all.addAll(remoteFiles.keySet());
                List<SyncRow> rows = new ArrayList<>();
                for (String relative : all) {
                    SyncFile l = localFiles.get(relative), r = remoteFiles.get(relative);
                    String state;
                    if (l == null) state = "FTP only";
                    else if (r == null) state = "Local only";
                    else if (l.size != r.size) state = "Different (size)";
                    else if (l.modified > 0 && r.modified > 0
                            && Math.abs(l.modified - r.modified) > 120_000L) state = "Check (date)";
                    else state = "Identical";
                    rows.add(new SyncRow(relative, state, l == null ? "" : humanSize(l.size),
                            r == null ? "" : humanSize(r.size), l, r));
                }
                return rows;
            }
        };
        task.setOnSucceeded(e -> showSyncDialog(local, remote, task.getValue()));
        task.setOnFailed(e -> error("Directory comparison failed",
                new IOException(String.valueOf(task.getException() == null ? "Unknown error" :
                        task.getException().getMessage()))));
        Thread worker = new Thread(task, "folder-compare");
        worker.setDaemon(true);
        worker.start();
        setStatus("Comparing local files with FTP…");
    }

    private void collectRemoteFiles(RemoteConnectionService connection, String root, String directory,
                                    Map<String, SyncFile> result) throws IOException {
        for (RemoteEntry entry : connection.list(directory)) {
            if (entry.directory()) collectRemoteFiles(connection, root, entry.path(), result);
            else {
                String relative = entry.path().substring(root.length());
                while (relative.startsWith("/")) relative = relative.substring(1);
                result.put(relative, new SyncFile(null, entry.path(), entry.size(), entry.modifiedMillis()));
            }
        }
    }

    private void showSyncDialog(FilePane local, FilePane remote, List<SyncRow> rows) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Directory Sync");
        dialog.setHeaderText("Local: " + local.currentDirectory + "    |    FTP: " + remote.remoteDirectory);
        ComboBox<String> direction = new ComboBox<>(FXCollections.observableArrayList("Local → FTP", "FTP → Local"));
        direction.setValue("Local → FTP");
        Label summary = new Label();
        TableView<SyncRow> table = new TableView<>();
        TableColumn<SyncRow, Boolean> include = new TableColumn<>("Transfer");
        include.setCellValueFactory(c -> c.getValue().selectedProperty());
        include.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(include));
        include.setPrefWidth(85);
        TableColumn<SyncRow, String> path = new TableColumn<>("File / relative path");
        path.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().path));
        TableColumn<SyncRow, String> state = new TableColumn<>("Result");
        state.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().state));
        TableColumn<SyncRow, String> localSize = new TableColumn<>("Local");
        localSize.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().localSize));
        TableColumn<SyncRow, String> remoteSize = new TableColumn<>("FTP");
        remoteSize.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().remoteSize));
        table.getColumns().addAll(include, path, state, localSize, remoteSize);
        table.setEditable(true);
        table.setItems(FXCollections.observableArrayList(rows));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPrefSize(760, 440);
        Runnable updateSelection = () -> {
            boolean upload = "Local → FTP".equals(direction.getValue());
            int differences = 0, selectedCount = 0;
            for (SyncRow row : rows) {
                boolean eligible = upload
                        ? row.local != null && (row.remote == null || !row.state.equals("Identical"))
                        : row.remote != null && (row.local == null || !row.state.equals("Identical"));
                if (!row.state.equals("Identical")) differences++;
                row.setAvailable(eligible);
                row.setSelected(eligible);                if (eligible) selectedCount++;
            }
            summary.setText(rows.size() + " files | " + differences + " differences | " +
                    selectedCount + " selected for transfer");
            table.refresh();
        };
        direction.setOnAction(e -> updateSelection.run());
        updateSelection.run();
        Button selectAll = new Button("Select all");
        Button selectNone = new Button("Select none");
        selectAll.setOnAction(e -> rows.stream().filter(SyncRow::isAvailable).forEach(row -> row.setSelected(true)));
        selectNone.setOnAction(e -> rows.forEach(row -> row.setSelected(false)));
        ButtonType syncType = new ButtonType("Synchronize selection", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(syncType, ButtonType.CLOSE);
        Button syncButton = (Button) dialog.getDialogPane().lookupButton(syncType);
        syncButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            boolean upload = "Local → FTP".equals(direction.getValue());
            List<SyncRow> changes = rows.stream().filter(row -> row.isAvailable() && row.isSelected()).toList();
            if (changes.isEmpty()) {
                info("Please select at least one transferable file.");
                event.consume();
                return;
            }
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    changes.size() + " selected file(s) will be " +
                    (upload ? "uploaded to the FTP server" : "downloaded from the FTP server") +
                    ". Existing destination files will be overwritten. Unselected files and " +
                    "files that exist only in the destination will remain unchanged.",
                    ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Confirm synchronization");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                event.consume();
                return;
            }
            syncButton.setDisable(true);
            Dialog<Void> progressDialog = new Dialog<>();
            progressDialog.setTitle("Synchronization");
            progressDialog.setHeaderText("Synchronizing files…");
            Label progressMessage = new Label("Preparing…");
            ProgressBar progressBar = new ProgressBar(0);
            progressBar.setPrefWidth(300);
            VBox progressContent = new VBox(10, progressMessage, progressBar);
            progressContent.setPadding(new Insets(12));
            progressDialog.getDialogPane().setContent(progressContent);
            progressDialog.getDialogPane().getButtonTypes().clear();
            Task<Void> syncTask = new Task<>() {
                @Override protected Void call() throws Exception {
                    int completed = 0;
                    updateProgress(0, changes.size());
                    for (SyncRow row : changes) {
                        updateMessage("Synchronizing: " + row.path);
                        if (upload) {
                            String remotePath = remote.remoteDirectory +
                                    (remote.remoteDirectory.endsWith("/") ? "" : "/") + row.path;
                            ensureRemoteParent(remote.remoteConnection, remote.remoteDirectory, row.path);
                            remote.remoteConnection.upload(row.local.path, remotePath);
                        } else {
                            Path destination = local.currentDirectory.resolve(row.path).normalize();
                            if (!destination.startsWith(local.currentDirectory))
                                throw new IOException("Invalid relative file path: " + row.path);
                            Files.createDirectories(destination.getParent());
                            remote.remoteConnection.download(row.remote.remotePath, destination);
                        }
                        completed++;
                        updateProgress(completed, changes.size());
                    }
                    return null;
                }
            };
            progressMessage.textProperty().bind(syncTask.messageProperty());
            progressBar.progressProperty().bind(syncTask.progressProperty());
            syncTask.setOnSucceeded(done -> {
                progressDialog.close();
                syncButton.setDisable(false);
                local.refresh();
                remote.refresh();
                setStatus(changes.size() + " file(s) synchronized");
                info(changes.size() + " file(s) synchronized successfully.");
                dialog.close();
            });
            syncTask.setOnFailed(done -> {
                progressDialog.close();
                syncButton.setDisable(false);
                error("Synchronization failed", new IOException(String.valueOf(
                        syncTask.getException() == null ? "Unknown error" : syncTask.getException().getMessage())));
            });
            progressDialog.show();
            Thread worker = new Thread(syncTask, "folder-sync");
            worker.setDaemon(true);
            worker.start();
            event.consume();
        });
        VBox content = new VBox(10, new HBox(8, new Label("Direction:"), direction, summary),
                new HBox(8, selectAll, selectNone), table);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(820);
        dialog.showAndWait();
    }

    private void ensureRemoteParent(RemoteConnectionService connection, String root, String relativeFile)
            throws IOException {
        String parent = relativeFile.contains("/") ? relativeFile.substring(0, relativeFile.lastIndexOf('/')) : "";
        String current = root;
        if (parent.isBlank()) return;
        for (String part : parent.split("/")) {
            String parentPath = current;
            current = current.endsWith("/") ? current + part : current + "/" + part;
            try { connection.createDirectory(parentPath, part); }
            catch (IOException existsOrDenied) {
                try { connection.list(current); }
                catch (IOException notFound) { throw existsOrDenied; }
            }
        }
    }

    private record SyncFile(Path path, String remotePath, long size, long modified, boolean directory) {
        SyncFile(Path path, String remotePath, long size, long modified) {
            this(path, remotePath, size, modified, false);
        }
    }
    private static final class SyncRow {
        final String path, localSize, remoteSize;
        String state;
        final SyncFile local, remote;
        private final javafx.beans.property.BooleanProperty selected =
                new javafx.beans.property.SimpleBooleanProperty(false);
        private final javafx.beans.property.BooleanProperty available =
                new javafx.beans.property.SimpleBooleanProperty(false);
        private final javafx.beans.property.StringProperty direction =
                new javafx.beans.property.SimpleStringProperty("Left → Right");
        SyncRow(String path, String state, String localSize, String remoteSize, SyncFile local, SyncFile remote) {
            this.path = path; this.state = state; this.localSize = localSize; this.remoteSize = remoteSize;
            this.local = local; this.remote = remote;
        }
        javafx.beans.property.BooleanProperty selectedProperty() { return selected; }
        boolean isSelected() { return selected.get(); }
        void setSelected(boolean value) { selected.set(value); }
        boolean isAvailable() { return available.get(); }
        void setAvailable(boolean value) { available.set(value); }
        boolean isDirectory() {
            return (local != null && local.directory) || (remote != null && remote.directory);
        }
        javafx.beans.property.StringProperty directionProperty() { return direction; }
        String getDirection() { return direction.get(); }
        void setDirection(String value) { direction.set(value); }
    }

    /**
     * Total-Commander-style local directory comparison. The left and right
     * panes are treated as independent roots; only relative paths are compared.
     */
    private void compareAndSyncLocalFolders() {
        Path leftRoot = leftPane.currentDirectory;
        Path rightRoot = rightPane.currentDirectory;
        Task<List<SyncRow>> task = new Task<>() {
            @Override protected List<SyncRow> call() throws Exception {
                Map<String, SyncFile> leftFiles = collectLocalFiles(leftRoot);
                Map<String, SyncFile> rightFiles = collectLocalFiles(rightRoot);
                Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                all.addAll(leftFiles.keySet());
                all.addAll(rightFiles.keySet());
                List<SyncRow> result = new ArrayList<>();
                for (String relative : all) {
                    SyncFile l = leftFiles.get(relative);
                    SyncFile r = rightFiles.get(relative);
                    String state;
                    if (l == null) state = "Right only";
                    else if (r == null) state = "Left only";
                    else if (l.size != r.size) state = "Different (size)";
                    else if (Math.abs(l.modified - r.modified) > 2000L) state = "Different (date)";
                    else state = "Identical";
                    result.add(new SyncRow(relative, state,
                            l == null ? "" : humanSize(l.size),
                            r == null ? "" : humanSize(r.size), l, r));
                }
                return result;
            }
        };
        task.setOnSucceeded(e -> showLocalSyncDialog(leftRoot, rightRoot, task.getValue()));
        task.setOnFailed(e -> error("Directory comparison failed", new IOException(
                String.valueOf(task.getException() == null ? "Unknown error" :
                        task.getException().getMessage()))));
        Thread worker = new Thread(task, "local-folder-compare");
        worker.setDaemon(true);
        worker.start();
        setStatus("Comparing left and right directories including subfolders…");
    }

    private void compareFilesByContent() {
        if (leftPane.remoteMode || rightPane.remoteMode) {
            error("Content comparison", new IOException("This pilot only supports local folders for now."));
            return;
        }

        Path leftRoot = leftPane.currentDirectory;
        Path rightRoot = rightPane.currentDirectory;

        Task<List<String[]>> task = new Task<>() {
            @Override
            protected List<String[]> call() throws Exception {
                Map<String, SyncFile> leftFiles = collectLocalFiles(leftRoot);
                Map<String, SyncFile> rightFiles = collectLocalFiles(rightRoot);
                Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                all.addAll(leftFiles.keySet());
                all.addAll(rightFiles.keySet());

                List<String[]> result = new ArrayList<>();
                for (String relative : all) {
                    SyncFile l = leftFiles.get(relative);
                    SyncFile r = rightFiles.get(relative);

                    if (l == null) {
                        result.add(new String[]{relative, "Right only"});
                    } else if (r == null) {
                        result.add(new String[]{relative, "Left only"});
                    } else if (l.directory || r.directory) {
                        continue;
                    } else if (Files.mismatch(l.path, r.path) == -1L) {
                        result.add(new String[]{relative, "Identical"});
                    } else {
                        result.add(new String[]{relative, "Different content"});
                    }
                }
                return result;
            }
        };

        task.setOnSucceeded(e -> {
            List<String[]> rows = task.getValue();
            TableView<String[]> table = new TableView<>();
            TableColumn<String[], String> pathColumn = new TableColumn<>("Relative path");
            pathColumn.setCellValueFactory(data ->
                    new javafx.beans.property.SimpleStringProperty(data.getValue()[0]));
            pathColumn.setPrefWidth(420);

            TableColumn<String[], String> resultColumn = new TableColumn<>("Result");
            resultColumn.setCellValueFactory(data ->
                    new javafx.beans.property.SimpleStringProperty(data.getValue()[1]));
            resultColumn.setPrefWidth(190);

            table.getColumns().addAll(pathColumn, resultColumn);
            table.getItems().setAll(rows);
            table.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2) {
                    String[] selected = table.getSelectionModel().getSelectedItem();
                    if (selected != null && "Different content".equals(selected[1])) {
                        showContentDifference(leftRoot.resolve(selected[0]),
                                rightRoot.resolve(selected[0]));
                    }
                }
            });
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

            long identical = rows.stream().filter(r -> "Identical".equals(r[1])).count();
            long different = rows.stream().filter(r -> "Different content".equals(r[1])).count();
            long leftOnly = rows.stream().filter(r -> "Left only".equals(r[1])).count();
            long rightOnly = rows.stream().filter(r -> "Right only".equals(r[1])).count();

            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("File Sync");
            dialog.setHeaderText("Left: " + leftRoot + "\nRight: " + rightRoot);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            Label summary = new Label("Identical: " + identical
                    + " | Different: " + different
                    + " | Left only: " + leftOnly
                    + " | Right only: " + rightOnly);
            VBox content = new VBox(10, summary, table);
            content.setPrefSize(680, 420);
            dialog.getDialogPane().setContent(content);
            dialog.showAndWait();
            setStatus("Content comparison complete: " + rows.size() + " items");
        });

        task.setOnFailed(e -> error("Content comparison failed",
                new IOException(String.valueOf(task.getException() == null
                        ? "Unknown error" : task.getException().getMessage()))));

        Thread worker = new Thread(task, "file-content-compare");
        worker.setDaemon(true);
        worker.start();
        setStatus("Comparing file contents byte by byte…");
    }
    private void showContentDifference(Path leftFile, Path rightFile) {
        try {
            if (Files.size(leftFile) > 5_000_000L || Files.size(rightFile) > 5_000_000L) {
                error("File comparison", new IOException("Files over 5 MB are not supported in the detail view yet."));
                return;
            }

            String leftContent = Files.readString(leftFile, java.nio.charset.StandardCharsets.UTF_8);
            String rightContent = Files.readString(rightFile, java.nio.charset.StandardCharsets.UTF_8);

            if (leftContent.indexOf('\0') >= 0 || rightContent.indexOf('\0') >= 0) {
                error("File comparison", new IOException("At least one file appears to be binary. A text view is not possible."));
                return;
            }

            List<String> leftLines = Arrays.asList(leftContent.split("\\R", -1));
            List<String> rightLines = Arrays.asList(rightContent.split("\\R", -1));
            Set<Integer> differentLines = new HashSet<>();

            int maxLines = Math.max(leftLines.size(), rightLines.size());
            for (int i = 0; i < maxLines; i++) {
                String leftLine = i < leftLines.size() ? leftLines.get(i) : null;
                String rightLine = i < rightLines.size() ? rightLines.get(i) : null;
                if (!Objects.equals(leftLine, rightLine)) {
                    differentLines.add(i);
                }
            }

            ListView<String> leftView = new ListView<>(FXCollections.observableArrayList(leftLines));
            ListView<String> rightView = new ListView<>(FXCollections.observableArrayList(rightLines));

            leftView.setCellFactory(view -> new ListCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setText(null);
                        setStyle("");
                    } else {
                        setText(String.format("%5d  %s", getIndex() + 1, item));
                        setStyle(differentLines.contains(getIndex())
                                ? "-fx-control-inner-background: #ffd6d6; -fx-text-fill: #900000;"
                                : "");
                    }
                }
            });

            rightView.setCellFactory(view -> new ListCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setText(null);
                        setStyle("");
                    } else {
                        setText(String.format("%5d  %s", getIndex() + 1, item));
                        setStyle(differentLines.contains(getIndex())
                                ? "-fx-control-inner-background: #ffd6d6; -fx-text-fill: #900000;"
                                : "");
                    }
                }
            });

            leftView.setPrefWidth(530);
            rightView.setPrefWidth(530);

            VBox leftBox = new VBox(5, new Label("Left: " + leftFile), leftView);
            VBox rightBox = new VBox(5, new Label("Right: " + rightFile), rightView);
            HBox comparison = new HBox(10, leftBox, rightBox);
            HBox.setHgrow(leftBox, Priority.ALWAYS);
            HBox.setHgrow(rightBox, Priority.ALWAYS);
            VBox.setVgrow(leftView, Priority.ALWAYS);
            VBox.setVgrow(rightView, Priority.ALWAYS);

            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("File differences");
            dialog.setHeaderText(differentLines.size() + " different lines - marked in red");
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.getDialogPane().setContent(comparison);
            dialog.getDialogPane().setPrefSize(1100, 650);
            dialog.showAndWait();

        } catch (IOException ex) {
            error("Cannot display files", ex);
        }
    }
    private Map<String, SyncFile> collectLocalFiles(Path root) throws IOException {
        Map<String, SyncFile> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (var walk = Files.walk(root)) {
            List<Path> paths = walk.toList();
            for (Path file : paths) {
                if (!Files.isRegularFile(file)) continue;
                String relative = root.relativize(file).toString().replace('\\', '/');
                result.put(relative, new SyncFile(file, null, Files.size(file),
                        Files.getLastModifiedTime(file).toMillis()));
            }
            for (Path directory : paths) {
                if (directory.equals(root) || !Files.isDirectory(directory)) continue;
                try (var children = Files.list(directory)) {
                    if (children.findAny().isEmpty()) {
                        String relative = root.relativize(directory).toString().replace('\\', '/');
                        result.put(relative, new SyncFile(directory, null, 0,
                                Files.getLastModifiedTime(directory).toMillis(), true));
                    }
                }
            }
        }
        return result;
    }

    private void showLocalSyncDialog(Path leftRoot, Path rightRoot, List<SyncRow> rows) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Compare / synchronize directories");
        dialog.setHeaderText("Left: " + leftRoot + "\nRight: " + rightRoot);
        ComboBox<String> direction = new ComboBox<>(FXCollections.observableArrayList(
                "Left → Right", "Right → Left"));
        direction.setValue("Left → Right");
        CheckBox compareContent = new CheckBox("Compare file contents byte by byte");
        CheckBox includeSubdirectories = new CheckBox("Include subdirectories");
        includeSubdirectories.setSelected(true);
        CheckBox includeEmptyDirectories = new CheckBox("Include empty folders");
        includeEmptyDirectories.setSelected(true);
        CheckBox ignoreDates = new CheckBox("Ignore date/time");
        Label summary = new Label();
        TableView<SyncRow> table = new TableView<>();
        TableColumn<SyncRow, Boolean> include = new TableColumn<>("Synchronize");
        include.setCellValueFactory(cell -> cell.getValue().selectedProperty());
        include.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(include));
        TableColumn<SyncRow, String> path = new TableColumn<>("Relative path");
        path.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().path));
        TableColumn<SyncRow, String> state = new TableColumn<>("Comparison");
        state.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().state));
        TableColumn<SyncRow, String> leftSize = new TableColumn<>("Left");
        leftSize.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().localSize));
        TableColumn<SyncRow, String> rightSize = new TableColumn<>("Right");
        rightSize.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().remoteSize));
        TableColumn<SyncRow, String> rowDirection = new TableColumn<>("Direction");
        rowDirection.setCellValueFactory(cell -> cell.getValue().directionProperty());
        rowDirection.setCellFactory(javafx.scene.control.cell.ComboBoxTableCell.forTableColumn(
                "None", "Left → Right", "Right → Left"));
        table.getColumns().addAll(include, path, state, leftSize, rightSize, rowDirection);
        table.setEditable(true);
        table.setItems(FXCollections.observableArrayList(rows));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPrefSize(850, 460);

        boolean[] initialSelection = {true};
        Runnable update = () -> {
            List<SyncRow> visible = rows.stream().filter(row ->
                    (includeSubdirectories.isSelected() || !row.path.contains("/"))
                    && (includeEmptyDirectories.isSelected() || !row.isDirectory())).toList();
            table.setItems(FXCollections.observableArrayList(visible));
            int different = 0, selected = 0;
            for (SyncRow row : visible) {
                if (row.local != null && row.remote != null) {
                    if (row.local.size != row.remote.size) row.state = "Different (size)";
                    else if (!ignoreDates.isSelected()
                            && Math.abs(row.local.modified - row.remote.modified) > 2000L)
                        row.state = "Different (date)";
                    else if (!"Different (content)".equals(row.state)) row.state = "Identical";
                }
                boolean differs = !"Identical".equals(row.state);
                if (differs) different++;
                boolean rowLeftToRight = "Left → Right".equals(row.getDirection());
                boolean available = "None".equals(row.getDirection()) ? false : rowLeftToRight
                        ? row.local != null && (row.remote == null || differs)
                        : row.remote != null && (row.local == null || differs);
                row.setAvailable(available);
                if (initialSelection[0]) row.setSelected(available);
                else if (!available) row.setSelected(false);
                if (available) selected++;
            }
            summary.setText(visible.size() + " items | " + different + " differences | "
                    + selected + " selected");
            table.refresh();
            initialSelection[0] = false;
        };
        rowDirection.setOnEditCommit(event -> {
            SyncRow row = event.getRowValue();
            row.setDirection(event.getNewValue());
            boolean differs = !"Identical".equals(row.state);
            boolean eligible = "Left → Right".equals(row.getDirection())
                    ? row.local != null && (row.remote == null || differs)
                    : "Right → Left".equals(row.getDirection())
                    && row.remote != null && (row.local == null || differs);
            row.setAvailable(eligible);
            if (!eligible) row.setSelected(false);
            table.refresh();
        });
        direction.setOnAction(e -> {
            String selectedDirection = direction.getValue();
            rows.forEach(row -> row.setDirection(selectedDirection));
            update.run();
        });
        includeSubdirectories.setOnAction(e -> update.run());
        includeEmptyDirectories.setOnAction(e -> update.run());
        ignoreDates.setOnAction(e -> update.run());
        rows.forEach(row -> row.setDirection(direction.getValue()));
        update.run();

        compareContent.setOnAction(e -> {
            Task<Void> contentTask = new Task<>() {
                @Override protected Void call() throws Exception {
                    for (SyncRow row : rows) {
                        if (!row.isDirectory() && row.local != null && row.remote != null
                                && row.local.size == row.remote.size) {
                            boolean same = Files.mismatch(row.local.path, row.remote.path) == -1L;
                            row.state = same ? "Identical" : "Different (content)";
                        }
                    }
                    return null;
                }
            };
            contentTask.setOnSucceeded(done -> { update.run(); setStatus("Content comparison complete."); });
            contentTask.setOnFailed(done -> error("Content comparison failed",
                    new IOException(String.valueOf(contentTask.getException().getMessage()))));
            Thread worker = new Thread(contentTask, "directory-content-compare");
            worker.setDaemon(true);
            worker.start();
            setStatus("Comparing file contents byte by byte…");
        });

        Button all = new Button("Select all");
        Button none = new Button("Select none");
        all.setOnAction(e -> table.getItems().stream().filter(SyncRow::isAvailable)
                .forEach(row -> row.setSelected(true)));
        none.setOnAction(e -> rows.forEach(row -> row.setSelected(false)));
        ButtonType syncType = new ButtonType("Synchronize", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(syncType, ButtonType.CLOSE);
        Button sync = (Button) dialog.getDialogPane().lookupButton(syncType);
        sync.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            List<SyncRow> selected = table.getItems().stream()
                    .filter(row -> row.isAvailable() && row.isSelected()
                            && !"None".equals(row.getDirection())).toList();
            if (selected.isEmpty()) {
                info("No transferable files selected.");
                event.consume();
                return;
            }
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    selected.size() + " item(s) will be copied according to the direction column. " +
                    "Existing destination files will be overwritten. Files that exist only in the destination " +
                    "will not be deleted.", ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Confirm synchronization");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                event.consume();
                return;
            }
            sync.setDisable(true);
            Dialog<Void> progress = new Dialog<>();
            progress.setTitle("Folder synchronization");
            Label message = new Label("Preparing…");
            ProgressBar bar = new ProgressBar(0);
            bar.setPrefWidth(360);
            progress.getDialogPane().setContent(new VBox(10, message, bar));
            progress.getDialogPane().setPadding(new Insets(14));
            ButtonType progressCloseType = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
            progress.getDialogPane().getButtonTypes().setAll(progressCloseType);
            Button progressClose = (Button) progress.getDialogPane().lookupButton(progressCloseType);
            progressClose.setDisable(true);
            Task<Void> copyTask = new Task<>() {
                @Override protected Void call() throws Exception {
                    int done = 0;
                    for (SyncRow row : selected) {
                        updateMessage("Copying: " + row.path);
                        boolean leftToRight = "Left → Right".equals(row.getDirection());
                        Path source = (leftToRight ? row.local : row.remote).path;
                        Path targetRoot = leftToRight ? rightRoot : leftRoot;
                        Path target = targetRoot.resolve(row.path).normalize();
                        if (!target.startsWith(targetRoot))
                            throw new IOException("Invalid relative path: " + row.path);
                        if (row.isDirectory()) {
                            Files.createDirectories(target);
                        } else {
                            Files.createDirectories(target.getParent());
                            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING,
                                    StandardCopyOption.COPY_ATTRIBUTES);
                        }
                        updateProgress(++done, selected.size());
                    }
                    return null;
                }
            };
            message.textProperty().bind(copyTask.messageProperty());
            bar.progressProperty().bind(copyTask.progressProperty());
            copyTask.setOnSucceeded(done -> {
                progressClose.setDisable(false);
                progress.close();
                sync.setDisable(false);
                leftPane.refresh();
                rightPane.refresh();
                setStatus(selected.size() + " file(s) synchronized.");
                dialog.setResult(null);
                dialog.close();

            });
            copyTask.setOnFailed(done -> {
                progressClose.setDisable(false);
                progress.close();
                sync.setDisable(false);
                error("Synchronization failed", new IOException(String.valueOf(
                        copyTask.getException() == null ? "Unknown error" :
                                copyTask.getException().getMessage())));
            });
            progress.show();
            Thread worker = new Thread(copyTask, "local-directory-sync");
            worker.setDaemon(true);
            worker.start();
            event.consume();
        });
        VBox content = new VBox(10,
                new HBox(8, new Label("Direction:"), direction, summary),
                new HBox(8, includeSubdirectories, includeEmptyDirectories, ignoreDates, compareContent),
                new HBox(8, all, none), table);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(900);
        dialog.showAndWait();
    }

    private void copyPath(Path source, Path target) throws IOException {
        com.cscommander.fs.FileOperations.copy(source, target);
    }

    private void movePath(Path source, Path target) throws IOException {
        com.cscommander.fs.FileOperations.move(source, target);
    }

    private void deleteSelected() {
        if (activePane.isBrowsingArchive()) {
            info("Archive contents are read-only. Use Copy or Extract.");
            return;
        }
        if (activePane.remoteMode) {
            List<FileEntry> selected = activePane.selectedEntries();
            if (selected.isEmpty()) { info("Select a remote file or folder first."); return; }
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Permanently delete remote file/folder?", ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Delete via FTP");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            FilePane pane = activePane;
            Task<Void> task = new Task<>() {
                @Override protected Void call() throws Exception {
                    for (FileEntry item : selected) {
                        pane.remoteConnection.deleteRecursively(new RemoteEntry(
                                item.name(), item.remotePath(), item.directory(), item.size(), 0));
                    }
                    return null;
                }
            };
            task.setOnSucceeded(e -> { pane.refresh(); setStatus("Remote item(s) deleted"); });
            task.setOnFailed(e -> error("Remote delete failed", new IOException(
                    String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
            Thread worker = new Thread(task, "ftp-delete");
            worker.setDaemon(true); worker.start();
            return;
        }
        List<Path> selected = activePane.selectedPaths();
        if (selected.isEmpty()) { info("Select one or more files first."); return; }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Move " + selected.size() + " selected item(s) to the Windows Recycle Bin?", ButtonType.YES, ButtonType.NO);
        confirm.setHeaderText("Move to Recycle Bin");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        try {
            for (Path path : selected) moveToRecycleBin(path);
            activePane.refresh();
            setStatus("Moved " + selected.size() + " item(s) to Recycle Bin");
        } catch (IOException ex) { error("Delete failed", ex); }
    }

    private void multiRenameSelected() {
        if (activePane.remoteMode) {
            info("Multi-rename is available for local files.");
            return;
        }
        List<Path> sources = activePane.selectedPaths();
        if (sources.isEmpty()) { info("Select one or more files or folders first."); return; }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Multi-rename");
        dialog.setHeaderText("Rename " + sources.size() + " selected item(s)");
        ButtonType applyButton = new ButtonType("Rename", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(applyButton, ButtonType.CANCEL);

        TextField mask = new TextField("[N]");
        TextField search = new TextField();
        TextField replacement = new TextField();
        TextField counterStart = new TextField("1");
        mask.setPromptText("[N]_[C:3].[E]");
        search.setPromptText("Optional text to find");
        replacement.setPromptText("Replace with");
        counterStart.setPrefColumnCount(5);

        TableView<MultiRenameService.Rename> preview = new TableView<>();
        TableColumn<MultiRenameService.Rename, String> oldName = new TableColumn<>("Current name");
        oldName.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().sourceName()));
        TableColumn<MultiRenameService.Rename, String> newName = new TableColumn<>("New name");
        newName.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().targetName()));
        oldName.setPrefWidth(300);
        newName.setPrefWidth(300);
        preview.getColumns().addAll(oldName, newName);
        preview.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        preview.setPrefHeight(300);
        Label hint = new Label("Mask tokens: [N] name, [E] extension, [C] counter; add :width, e.g. [C:3].");
        Label validation = new Label();
        validation.setStyle("-fx-text-fill: #b00020;");
        Button apply = (Button) dialog.getDialogPane().lookupButton(applyButton);

        Runnable updatePreview = () -> {
            try {
                int start = Integer.parseInt(counterStart.getText().trim());
                List<MultiRenameService.Rename> rows = MultiRenameService.preview(
                        sources, mask.getText(), search.getText(), replacement.getText(), start);
                preview.setItems(FXCollections.observableArrayList(rows));
                validation.setText("");
                apply.setDisable(rows.isEmpty());
            } catch (RuntimeException ex) {
                preview.getItems().clear();
                validation.setText(ex.getMessage() == null ? "Invalid rename pattern." : ex.getMessage());
                apply.setDisable(true);
            }
        };
        mask.textProperty().addListener((obs, oldValue, newValue) -> updatePreview.run());
        search.textProperty().addListener((obs, oldValue, newValue) -> updatePreview.run());
        replacement.textProperty().addListener((obs, oldValue, newValue) -> updatePreview.run());
        counterStart.textProperty().addListener((obs, oldValue, newValue) -> updatePreview.run());
        updatePreview.run();

        GridPane fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(8);
        fields.addRow(0, new Label("Rename mask:"), mask);
        fields.addRow(1, new Label("Search:"), search, new Label("Replace:"), replacement);
        fields.addRow(2, new Label("Counter starts at:"), counterStart);
        GridPane.setHgrow(mask, Priority.ALWAYS);
        VBox content = new VBox(10, fields, hint, validation, preview);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(760);
        dialog.showAndWait().filter(applyButton::equals).ifPresent(button -> {
            try {
                List<MultiRenameService.Rename> names = MultiRenameService.preview(
                        sources, mask.getText(), search.getText(), replacement.getText(),
                        Integer.parseInt(counterStart.getText().trim()));
                MultiRenameService.apply(sources, names);
                activePane.refresh();
                setStatus("Renamed " + sources.size() + " item(s)");
            } catch (IOException | RuntimeException ex) {
                error("Multi-rename failed", ex instanceof IOException io ? io : new IOException(ex.getMessage(), ex));
            }
        });
    }

    private void showFindFilesDialog() {
        FilePane targetPane = activePane.remoteMode
                ? (activePane == leftPane ? rightPane : leftPane) : activePane;
        Path initialDirectory = targetPane.currentDirectory;

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Find Files");
        dialog.setHeaderText("Search files by name and optional content");
        ButtonType searchType = new ButtonType("Search", ButtonBar.ButtonData.OTHER);
        ButtonType stopType = new ButtonType("Stop", ButtonBar.ButtonData.OTHER);
        ButtonType goToType = new ButtonType("Go to", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(searchType, stopType, goToType, ButtonType.CLOSE);

        TextField directory = new TextField(initialDirectory.toString());
        TextField nameMask = new TextField("*");
        TextField contentText = new TextField();
        CheckBox recursive = new CheckBox("Search subdirectories");
        recursive.setSelected(true);
        CheckBox includeDirectories = new CheckBox("Include matching directory names");
        Button browseDirectory = new Button("Browse…");
        browseDirectory.setOnAction(event -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Search directory");
            try {
                Path path = Path.of(directory.getText()).toAbsolutePath().normalize();
                if (Files.isDirectory(path)) chooser.setInitialDirectory(path.toFile());
                else if (Files.isDirectory(initialDirectory)) chooser.setInitialDirectory(initialDirectory.toFile());
            } catch (InvalidPathException ignored) { }
            java.io.File selected = chooser.showDialog(dialog.getDialogPane().getScene().getWindow());
            if (selected != null) directory.setText(selected.toPath().toString());
        });

        TableView<FileSearchService.Result> results = new TableView<>();
        TableColumn<FileSearchService.Result, String> resultName = new TableColumn<>("Name");
        resultName.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                cell.getValue().path().getFileName().toString()));
        TableColumn<FileSearchService.Result, String> resultPath = new TableColumn<>("Path");
        resultPath.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                cell.getValue().path().getParent().toString()));
        TableColumn<FileSearchService.Result, String> resultSize = new TableColumn<>("Size");
        resultSize.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().directory()
                ? "<DIR>" : humanSize(cell.getValue().size())));
        results.getColumns().addAll(resultName, resultPath, resultSize);
        resultName.setPrefWidth(220);
        resultPath.setPrefWidth(460);
        results.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        results.setPrefSize(760, 360);
        Label statusLine = new Label("Ready");

        HBox directoryRow = new HBox(8, new Label("Search in:"), directory, browseDirectory);
        HBox.setHgrow(directory, Priority.ALWAYS);
        GridPane fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(8);
        fields.addRow(0, new Label("File name:"), nameMask);
        fields.addRow(1, new Label("Containing text:"), contentText);
        GridPane.setHgrow(nameMask, Priority.ALWAYS);
        GridPane.setHgrow(contentText, Priority.ALWAYS);
        VBox content = new VBox(9, directoryRow, fields,
                new HBox(16, recursive, includeDirectories), results, statusLine);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(820);

        Button searchButton = (Button) dialog.getDialogPane().lookupButton(searchType);
        Button stopButton = (Button) dialog.getDialogPane().lookupButton(stopType);
        Button goToButton = (Button) dialog.getDialogPane().lookupButton(goToType);
        stopButton.setDisable(true);
        goToButton.setDisable(true);
        java.util.concurrent.atomic.AtomicReference<Task<List<FileSearchService.Result>>> activeSearch =
                new java.util.concurrent.atomic.AtomicReference<>();
        searchButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            final Path root;
            try {
                root = Path.of(directory.getText()).toAbsolutePath().normalize();
                if (!Files.isDirectory(root)) throw new IOException("Search directory does not exist.");
            } catch (InvalidPathException | IOException ex) {
                statusLine.setText(ex.getMessage());
                return;
            }
            results.getItems().clear();
            goToButton.setDisable(true);
            String selectedNameMask = nameMask.getText();
            String selectedContentText = contentText.getText();
            boolean searchRecursively = recursive.isSelected();
            boolean searchDirectories = includeDirectories.isSelected();
            Task<List<FileSearchService.Result>> task = new Task<>() {
                @Override protected List<FileSearchService.Result> call() throws Exception {
                    return FileSearchService.search(root, selectedNameMask, selectedContentText,
                            searchRecursively, searchDirectories, this::isCancelled,
                            count -> updateMessage("Scanned " + count + " entries…"));
                }
            };
            activeSearch.set(task);
            searchButton.setDisable(true);
            stopButton.setDisable(false);
            statusLine.textProperty().bind(task.messageProperty());
            task.setOnSucceeded(done -> {
                results.setItems(FXCollections.observableArrayList(task.getValue().stream()
                        .sorted(Comparator.comparing(item -> item.path().toString(), String.CASE_INSENSITIVE_ORDER))
                        .toList()));
                statusLine.textProperty().unbind();
                statusLine.setText("Found " + results.getItems().size() + " item(s)");
                searchButton.setDisable(false);
                stopButton.setDisable(true);
                goToButton.setDisable(results.getItems().isEmpty());
            });
            task.setOnFailed(done -> {
                statusLine.textProperty().unbind();
                statusLine.setText("Search failed: " + task.getException().getMessage());
                searchButton.setDisable(false);
                stopButton.setDisable(true);
            });
            task.setOnCancelled(done -> {
                statusLine.textProperty().unbind();
                statusLine.setText("Search cancelled");
                searchButton.setDisable(false);
                stopButton.setDisable(true);
            });
            Thread worker = new Thread(task, "file-search");
            worker.setDaemon(true);
            worker.start();
        });
        stopButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            Task<List<FileSearchService.Result>> task = activeSearch.get();
            if (task != null) task.cancel();
        });
        goToButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            FileSearchService.Result selected = results.getSelectionModel().getSelectedItem();
            if (selected == null) {
                statusLine.setText("Select a result first.");
                return;
            }
            dialog.close();
            targetPane.reveal(selected.path());
        });
        results.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && results.getSelectionModel().getSelectedItem() != null) {
                FileSearchService.Result selected = results.getSelectionModel().getSelectedItem();
                dialog.close();
                targetPane.reveal(selected.path());
            }
        });
        dialog.setOnHidden(event -> {
            Task<List<FileSearchService.Result>> task = activeSearch.get();
            if (task != null && !task.isDone()) task.cancel();
        });
        dialog.show();
    }

    private void createFolder() {
        if (activePane.isBrowsingArchive()) {
            info("Folders cannot be created inside a read-only archive.");
            return;
        }
        TextInputDialog dialog = new TextInputDialog("New folder");
        dialog.setHeaderText(activePane.remoteMode
                ? "Create folder in " + activePane.remoteDirectory
                : "Create folder in " + activePane.currentDirectory);
        dialog.setContentText("Folder name:");
        dialog.showAndWait().ifPresent(name -> {
            if (name.isBlank()) return;
            if (activePane.remoteMode) {
                FilePane pane = activePane;
                Task<Void> task = new Task<>() {
                    @Override protected Void call() throws Exception {
                        pane.remoteConnection.createDirectory(pane.remoteDirectory, name.trim());
                        return null;
                    }
                };
                task.setOnSucceeded(e -> pane.refresh());
                task.setOnFailed(e -> error("Could not create remote folder", new IOException(
                        String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
                Thread worker = new Thread(task, "ftp-mkdir");
                worker.setDaemon(true); worker.start();
            } else {
                try {
                    Files.createDirectory(activePane.currentDirectory.resolve(name.trim()));
                    activePane.refresh();
                } catch (IOException ex) { error("Could not create folder", ex); }
            }
        });
    }


    private static void moveToRecycleBin(Path path) throws IOException {
        java.io.File file = path.toFile();
        if (!java.awt.Desktop.isDesktopSupported()
                || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) {
            throw new IOException("The Windows Recycle Bin is not supported on this system.");
        }
        if (!java.awt.Desktop.getDesktop().moveToTrash(file)) {
            throw new IOException("The file could not be moved to the Recycle Bin: " + path);
        }
    }
    private static void deleteTree(Path path) throws IOException {
        com.cscommander.fs.FileOperations.delete(path);
    }

    private void refreshBoth() { leftPane.refresh(); rightPane.refresh(); }
    private void setStatus(String text) { status.setText(text); }
    private void info(String text) { new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK).showAndWait(); }

    private void error(String title, Exception ex) {
        Alert alert = new Alert(Alert.AlertType.ERROR, String.valueOf(ex.getMessage()), ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    /**
     * Opens a file in an editor. Text files are opened in a plain text editor
     * (Notepad on Windows) so that HTML, JSON, BAT and similar script/config
     * files are really editable instead of being executed or shown in a
     * browser. Other file types use the operating system's "edit"/"open"
     * association.
     *
     * @return true when an editor could be started.
     */
    private static boolean openInEditor(Path file) {
        boolean text = MediaPreview.isTextFile(file);
        if (text && isWindows()) {
            String winDir = System.getenv("WINDIR");
            String notepad = (winDir == null || winDir.isBlank())
                    ? "notepad.exe"
                    : Path.of(winDir, "System32", "notepad.exe").toString();
            try {
                new ProcessBuilder(notepad, file.toAbsolutePath().toString()).start();
                return true;
            } catch (Exception ignored) {
                // Fall through to the desktop association below.
            }
        }
        try {
            java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
            if (desktop.isSupported(java.awt.Desktop.Action.EDIT)) {
                desktop.edit(file.toFile());
                return true;
            }
        } catch (Exception ignored) {
            // Fall through.
        }
        if (!text) {
            try {
                java.awt.Desktop.getDesktop().open(file.toFile());
                return true;
            } catch (Exception ignored) {
                // Nothing else we can try.
            }
        }
        return false;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    private static Preferences remoteProfileStore() {
        return Preferences.userNodeForPackage(RemoteBrowserWindow.class).node("remote-profiles");
    }

    private static String remoteProfileKey(String name) {
        return java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void loadRemoteProfileNames(ComboBox<String> profiles) {
        profiles.getItems().clear();
        try {
            Preferences store = remoteProfileStore();
            for (String key : store.keys()) {
                if (key.endsWith(".name")) profiles.getItems().add(store.get(key, ""));
            }
        } catch (java.util.prefs.BackingStoreException ignored) { }
    }

    private static void storeRemoteProfile(String name, ConnectionSettings settings) {
        Preferences store = remoteProfileStore();
        String key = remoteProfileKey(name);
        store.put(key + ".name", name);
        store.put(key + ".protocol", settings.protocol().name());        store.put(key + ".host", settings.host());
        store.put(key + ".port", Integer.toString(settings.port()));
        store.put(key + ".username", settings.username());
        store.put(key + ".password", settings.password());
        store.put(key + ".directory", settings.initialDirectory());
        try { store.flush(); } catch (java.util.prefs.BackingStoreException ex) {
            throw new IllegalStateException("Could not save FTP profile", ex);
        }
    }

    private static Path homeDirectory() {
        return Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private static Path restoreDirectory(Preferences preferences, String pane) {
        String saved = preferences.get(pane, "");
        if (!saved.isBlank()) {
            try {
                Path path = Path.of(saved).toAbsolutePath().normalize();
                if (Files.isDirectory(path)) return path;
            } catch (InvalidPathException ignored) { }
        }
        return homeDirectory();
    }

    private final class FilePane extends BorderPane {
        private Path currentDirectory;
        private final Preferences directoryPreferences;
        private final String panePreferenceKey;
        private RemoteConnectionService remoteConnection;
        private boolean remoteMode;
        private String remoteDirectory = "/";
        private Path archivePath;
        private String archiveDirectory = "";
        private ArchiveService.ArchiveIndex archiveIndex;
        private Task<ArchiveService.ArchiveIndex> archiveLoadTask;
        private boolean archiveTemporary;
        private final Deque<ArchiveState> archiveHistory = new ArrayDeque<>();
        private final TextField pathField = new TextField();
        private final ComboBox<DriveEntry> driveSelector = new ComboBox<>();
        private final TableView<FileEntry> table = new TableView<>();
        private final Button browseButton = new Button("…");

        private final ObservableList<FileEntry> entries = FXCollections.observableArrayList();
        private final FilteredList<FileEntry> filteredEntries = new FilteredList<>(entries, item -> true);
        private final SortedList<FileEntry> sortedEntries = new SortedList<>(filteredEntries);
        private final TextField filterField = new TextField();
        private MediaPreview mediaPreview;
        private Path mediaPreviewPath;
        private final java.util.Map<String, Path> remotePreviewCache = new java.util.HashMap<>();

        /** Returns the currently open media preview, or null if none is showing. */
        public MediaPreview getMediaPreview() {
            return mediaPreview;
        }
        private boolean showHidden = true;
        private boolean focusParentAfterRefresh;
        private Path focusPathAfterRefresh;
        private String focusRemotePathAfterRefresh;
        private String focusArchivePathAfterRefresh;
        private boolean restoringSortOrder;
        private TableColumn<FileEntry, String> nameColumn;
        private TableColumn<FileEntry, String> extensionColumn;
        private TableColumn<FileEntry, Long> sizeColumn;
        private TableColumn<FileEntry, Long> modifiedColumn;
        private final Set<Path> markedPaths = new LinkedHashSet<>();
        private final Set<String> markedRemotePaths = new LinkedHashSet<>();
        private final Set<String> markedArchivePaths = new LinkedHashSet<>();

        FilePane(Path start, Preferences directoryPreferences, String panePreferenceKey) {
            currentDirectory = start;
            this.directoryPreferences = directoryPreferences;
            this.panePreferenceKey = panePreferenceKey;
            getStyleClass().add("file-pane");

            driveSelector.setPromptText("Drive");
            driveSelector.setPrefWidth(190);
            driveSelector.setMinWidth(130);
            refreshDriveList();
            driveSelector.setOnAction(e -> {
                DriveEntry selectedDrive = driveSelector.getValue();
                if (remoteMode || selectedDrive == null) return;

                // If the other pane is already showing the same drive, follow
                // its current directory instead of restoring this pane's own
                // last directory for that drive.
                FilePane other = this == leftPane ? rightPane : leftPane;
                if (other != null && !other.remoteMode && !other.isBrowsingArchive()
                        && other.currentDirectory != null
                        && other.currentDirectory.startsWith(selectedDrive.root())) {
                    if (!other.currentDirectory.equals(currentDirectory)) {
                        navigate(other.currentDirectory);
                    }
                    return;
                }

                if (!currentDirectory.startsWith(selectedDrive.root())) {
                    navigate(restoreDriveDirectory(selectedDrive.root()));
                }
            });
            Button up = new Button("↑");
            up.setTooltip(new Tooltip("Parent directory (Backspace)"));
            up.setOnAction(e -> goParent());
            browseButton.setTooltip(new Tooltip("Choose directory"));
            browseButton.setOnAction(e -> chooseDirectory());
            Button reload = new Button("↻");
            reload.setTooltip(new Tooltip("Refresh directory"));
            reload.setOnAction(e -> refresh());
            filterField.setPromptText("Filter this folder…");
            filterField.setPrefWidth(150);
            filterField.textProperty().addListener((obs, oldValue, newValue) -> {
                String query = newValue == null ? "" : newValue.trim().toLowerCase(Locale.ROOT);
                filteredEntries.setPredicate(item ->
                        item.isParent() || query.isEmpty() || item.displayName().toLowerCase(Locale.ROOT).contains(query));
            });

            HBox pathBar = new HBox(6, driveSelector, pathField, up, browseButton, reload, filterField);
            pathBar.setAlignment(Pos.CENTER_LEFT);
            pathBar.setPadding(new Insets(8));
            pathBar.getStyleClass().add("path-toolbar");
            HBox.setHgrow(pathField, Priority.ALWAYS);
            setTop(pathBar);

            TableColumn<FileEntry, String> name = new TableColumn<>("Name");
            name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().baseName()));
            name.setCellFactory(column -> new TableCell<>() {
                private final ImageView entryIcon = new ImageView();
                private final Label itemName = new Label();
                private final HBox content = new HBox(7, entryIcon, itemName);
                {
                    content.setAlignment(Pos.CENTER_LEFT);
                    entryIcon.setFitWidth(16);
                    entryIcon.setFitHeight(16);
                    entryIcon.setPreserveRatio(true);
                    entryIcon.setSmooth(true);
                }
                @Override protected void updateItem(String value, boolean empty) {
                    super.updateItem(value, empty);
                    if (empty || value == null) {
                        setGraphic(null);
                        setText(null);
                        return;
                    }
                    FileEntry entry = getTableView().getItems().get(getIndex());
                    boolean marked = isMarked(entry);
                    entryIcon.setImage(FileIcons.forEntry(entry.path(), entry.directory(), entry.name()));
                    itemName.setText(entry.isParent() ? ".." : value);
                    if (entry.directory()) {
                        itemName.setStyle("-fx-text-fill: " + (marked ? "#c00000" : "#1976d2")
                                + "; -fx-font-weight: bold;");
                    } else {
                        itemName.setStyle(marked ? "-fx-text-fill: #c00000;"
                                : "-fx-text-fill: -fx-text-base-color;");
                    }
                    setGraphic(content);
                    setText(null);
                }
            });
            name.setPrefWidth(300);

            TableColumn<FileEntry, String> extension = new TableColumn<>("Ext");
            extension.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().extension()));
            extension.setCellFactory(column -> new TableCell<>() {
                @Override protected void updateItem(String value, boolean empty) {
                    super.updateItem(value, empty);
                    if (empty || value == null) {
                        setText(null);
                        setStyle("");
                        return;
                    }
                    setText(value);
                    FileEntry entry = getTableRow() == null ? null : getTableRow().getItem();
                    boolean marked = entry != null && isMarked(entry);
                    if (entry != null && entry.directory()) {
                        setStyle("-fx-text-fill: " + (marked ? "#c00000" : "#1976d2")
                                + "; -fx-font-weight: bold;");
                    } else {
                        setStyle(marked ? "-fx-text-fill: #c00000;"
                                : "-fx-text-fill: -fx-text-base-color;");
                    }
                }
            });
            extension.setPrefWidth(95);
            TableColumn<FileEntry, Long> size = new TableColumn<>("Size");
            size.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyObjectWrapper<>(
                    c.getValue().directory() ? -1L : c.getValue().size()));
            size.setCellFactory(column -> new TableCell<>() {
                @Override
                protected void updateItem(Long value, boolean empty) {
                    super.updateItem(value, empty);
                    setText(empty || value == null ? null : value < 0 ? "<DIR>" : humanSize(value));
                }
            });
            size.setPrefWidth(100);

            TableColumn<FileEntry, Long> modified = new TableColumn<>("Modified");
            modified.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyObjectWrapper<>(
                    c.getValue().modifiedMillis()));
            modified.setCellFactory(column -> new TableCell<>() {
                @Override
                protected void updateItem(Long value, boolean empty) {
                    super.updateItem(value, empty);
                    FileEntry entry = empty ? null : getTableRow().getItem();
                    setText(entry == null ? null : entry.modified());
                }
            });
            modified.setPrefWidth(145);

            nameColumn = name;
            extensionColumn = extension;
            sizeColumn = size;
            modifiedColumn = modified;

            table.getColumns().addAll(name, extension, size, modified);
            name.setComparator(String.CASE_INSENSITIVE_ORDER);
            extension.setComparator(String.CASE_INSENSITIVE_ORDER);
            table.setSortPolicy(tv -> {
                Comparator<FileEntry> parentAndFoldersFirst = Comparator
                        .comparing((FileEntry item) -> !item.isParent())
                        .thenComparing(item -> !item.directory());

                Comparator<FileEntry> selectedSort = tv.getComparator();
                Comparator<FileEntry> finalSort = parentAndFoldersFirst;

                if (selectedSort != null) {
                    finalSort = finalSort.thenComparing(selectedSort);
                } else {
                    finalSort = finalSort.thenComparing(
                            FileEntry::name, String.CASE_INSENSITIVE_ORDER);
                }

                FXCollections.sort(entries, finalSort);
                return true;
            });
            table.setItems(sortedEntries);
            restoreSortOrder();
            table.getSortOrder().addListener(
                    (javafx.collections.ListChangeListener<TableColumn<FileEntry, ?>>) change -> saveSortOrder());
            List<TableColumn<FileEntry, ?>> sortableColumns =
                    List.of(nameColumn, extensionColumn, sizeColumn, modifiedColumn);
            for (TableColumn<FileEntry, ?> sortable : sortableColumns) {
                sortable.sortTypeProperty().addListener((obs, oldValue, newValue) -> saveSortOrder());
            }
            table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
            table.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) ->
                    showSelectedMediaInOtherPane(newItem));
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            table.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
                if (e.getCode() == KeyCode.SPACE) {
                    toggleMarkedFocused();
                    e.consume();
                } else if (e.getCode() == KeyCode.CONTEXT_MENU) {
                    FileEntry selected = table.getSelectionModel().getSelectedItem();
                    if (selected != null) {
                        TableRow<FileEntry> row = null;
                        for (Node n : table.lookupAll(".table-row-cell")) {
                            if (n instanceof TableRow && ((TableRow<?>) n).getItem() == selected) {
                                row = (TableRow<FileEntry>) n;
                                break;
                            }
                        }
                        ContextMenu menu = row != null ? row.getContextMenu() : table.getContextMenu();
                        if (menu != null) {
                            menu.show(table, table.localToScreen(table.getWidth() / 2, table.getHeight() / 2).getX(),
                                             table.localToScreen(table.getWidth() / 2, table.getHeight() / 2).getY());
                        }
                    }
                    e.consume();
                }
            });
            table.setRowFactory(tv -> {
                TableRow<FileEntry> row = new TableRow<>() {
                    @Override protected void updateItem(FileEntry item, boolean empty) {
                        super.updateItem(item, empty);
                        if (empty || item == null) {
                            setStyle("");
                        } else if (isMarked(item)) {
                            setStyle("-fx-text-background-color: #c00000;");
                        } else {
                            // The focused/current item remains readable in black,
                            // matching Total Commander's active cursor row.
                            setStyle("-fx-text-background-color: #111111;");
                        }
                    }
                };
                row.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                    if (!row.isEmpty() && row.getItem() != null) {
                        boolean marked = !row.getItem().remote() && markedPaths.contains(row.getItem().path());
                        row.setStyle(marked && !isSelected
                                ? "-fx-text-background-color: #c00000;"
                                : "-fx-text-background-color: #111111;");
                    }
                });
                row.setOnMouseClicked(e -> {
                    activate();
                    if (!row.isEmpty() && row.getItem() != null) {
                        // Clicking the icon (leftmost 28 pixels) marks/unmarks the file
                        if (e.getButton() == MouseButton.PRIMARY && e.getX() <= 28) {
                            toggleMarked(row.getItem());
                            e.consume();
                        } else if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 1) {
                            showSelectedMediaInOtherPane(row.getItem());
                        } else if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                            openSelected();
                        }
                    }
                });
                ContextMenu menu = new ContextMenu();
                MenuItem open = new MenuItem("Open");
                open.setOnAction(e -> openSelected());
                MenuItem openWith = new MenuItem("Open with...");
                openWith.setOnAction(e -> openWithSelected());
                MenuItem share = new MenuItem("Share / Show in Explorer");
                share.setOnAction(e -> shareSelected());
                MenuItem view = new MenuItem("View in opposite pane");
                view.setOnAction(e -> viewEntry(row.getItem()));
                MenuItem edit = new MenuItem("Edit (F4)");
                edit.setOnAction(e -> editEntry(row.getItem()));
                MenuItem rename = new MenuItem("Rename");
                rename.setOnAction(e -> renameSelected());
                MenuItem properties = new MenuItem("Properties");
                properties.setOnAction(e -> showProperties());
                MenuItem hidden = new MenuItem("Toggle hidden files");
                hidden.setOnAction(e -> { showHidden = !showHidden; refresh(); });
                menu.getItems().addAll(open, openWith, share, view, edit, rename, properties,
                        new SeparatorMenuItem(), hidden);
                row.setContextMenu(menu);
                return row;
            });
            setCenter(table);
            pathField.setAlignment(Pos.CENTER_RIGHT);
            pathField.focusedProperty().addListener((obs, oldValue, focused) -> updatePathFieldDisplay());
            pathField.widthProperty().addListener((obs, oldValue, newValue) -> updatePathFieldDisplay());
            pathField.setOnAction(e -> {
                if (isBrowsingArchive()) updatePathFieldDisplay();
                else if (remoteMode) { remoteDirectory = pathField.getText().trim(); refresh(); }
                else navigate(Path.of(pathField.getText()));
            });
            setOnMousePressed(e -> activate());
            refresh();
        }

        private void connectRemote(ComboBox<String> profiles, Label connectionLabel) {
            Dialog<ConnectionSettings> dialog = new Dialog<>();
            dialog.setTitle("FTP / FTPS / SFTP connection");
            dialog.setHeaderText("Enter connection details");
            ComboBox<Protocol> protocol = new ComboBox<>(FXCollections.observableArrayList(Protocol.values()));
            protocol.setValue(Protocol.FTP);
            TextField host = new TextField();
            TextField port = new TextField("21");
            TextField user = new TextField();
            PasswordField password = new PasswordField();
            TextField directory = new TextField("/");
            CheckBox save = new CheckBox("Save as profile");
            TextField profileName = new TextField(profiles.getValue() == null ? "" : profiles.getValue());
            String selectedProfile = profiles.getValue();
            if (selectedProfile != null) {
                Preferences p = remoteProfileStore();
                String key = remoteProfileKey(selectedProfile);
                try {
                    protocol.setValue(Protocol.valueOf(p.get(key + ".protocol", "FTP")));
                    host.setText(p.get(key + ".host", ""));
                    port.setText(p.get(key + ".port", "21"));
                    user.setText(p.get(key + ".username", ""));
                    password.setText(p.get(key + ".password", ""));
                    directory.setText(p.get(key + ".directory", "/"));
                } catch (RuntimeException ignored) { }
            }
            protocol.valueProperty().addListener((o, old, value) ->
                    port.setText(value == Protocol.SFTP ? "22" : "21"));
            GridPane grid = new GridPane();
            grid.setHgap(8); grid.setVgap(7); grid.setPadding(new Insets(10));
            grid.addRow(0, new Label("Protocol"), protocol);
            grid.addRow(1, new Label("Server"), host);
            grid.addRow(2, new Label("Port"), port);
            grid.addRow(3, new Label("Username"), user);
            grid.addRow(4, new Label("Password"), password);
            grid.addRow(5, new Label("Start directory"), directory);
            grid.add(save, 0, 6, 2, 1);
            grid.addRow(7, new Label("Profile name"), profileName);
            dialog.getDialogPane().setContent(grid);
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
            dialog.setResultConverter(button -> {
                if (button != ButtonType.OK) return null;
                try {
                    return new ConnectionSettings(protocol.getValue(), host.getText().trim(),
                            Integer.parseInt(port.getText().trim()), user.getText().trim(),
                            password.getText(), directory.getText().trim());
                } catch (RuntimeException ex) {
                    error("Invalid connection details", new IOException(ex.getMessage()));
                    return null;
                }
            });
            dialog.showAndWait().ifPresent(settings -> {
                if (save.isSelected()) {
                    String name = profileName.getText().trim();
                    if (name.isBlank()) { info("Please enter a profile name."); return; }
                    storeRemoteProfile(name, settings);
                    loadRemoteProfileNames(profiles);
                    profiles.setValue(name);
                }
                Task<RemoteConnectionService> task = new Task<>() {
                    @Override protected RemoteConnectionService call() throws Exception {
                        return new RemoteConnectionService(settings);
                    }
                };
                connectionLabel.setText("Connecting…");
                Thread worker = new Thread(task, "ftp-connect");
                task.setOnSucceeded(e -> {
                    // Only one FTP pane is supported. Move the connection to the
                    // pane that currently has focus.
                    FilePane previousFtpPane = ftpPane;
                    if (previousFtpPane != null && previousFtpPane != this) {
                        resetFtpPane(previousFtpPane);
                    }
                    if (remoteConnection != null) remoteConnection.close();
                    remoteConnection = task.getValue();
                    remoteMode = true;
                    ftpPane = this;
                    lastFtpPane = this;
                    activate();
                    remoteDirectory = remoteConnection.currentDirectory();
                    Preferences last = Preferences.userNodeForPackage(CsCommanderApp.class).node("last-ftp-connection");
                    last.put("protocol", settings.protocol().name());
                    last.put("host", settings.host());
                    last.put("port", Integer.toString(settings.port()));
                    last.put("username", settings.username());
                    last.put("password", settings.password());
                    last.put("directory", settings.initialDirectory());
                    last.put("pane", this == rightPane ? "right" : "left");
                    try { last.flush(); } catch (java.util.prefs.BackingStoreException ignored) { }
                    connectionLabel.setText("Connected: " + settings.host());
                    refresh();
                    SoundPlayer.notifySuccess();
                });
                task.setOnFailed(e -> {
                    connectionLabel.setText("Connection failed");
                    error("FTP connection failed", new IOException(
                            String.valueOf(task.getException().getMessage())));
                });
                worker.setDaemon(true); worker.start();
            });
        }

        void showFunctionPanel(String function) {
            functionOptionsPanel.getChildren().clear();

            if (function == null || function.isBlank() || "None".equals(function)) {
                return;
            }

            if ("Directory Sync".equals(function)) {
                Button sync = new Button("Open Directory Sync...");
                Label hint = new Label("Compare and synchronize both panes, including subdirectories");
                sync.setOnAction(e -> compareAndSync());
                functionOptionsPanel.getChildren().addAll(sync, hint);
            }

            if ("File Sync".equals(function)) {
                Button compare = new Button("Compare file contents...");
                Label hint = new Label("Compare files byte-by-byte between both panes");
                compare.setOnAction(e -> compareFilesByContent());
                functionOptionsPanel.getChildren().addAll(compare, hint);
            }

            if ("FTP / SFTP".equals(function)) {
                ComboBox<String> profiles = new ComboBox<>();
                profiles.setPromptText("Saved profile");
                profiles.setPrefWidth(155);
                loadRemoteProfileNames(profiles);

                Button connect = new Button("Connect...");
                Button disconnect = new Button("Disconnect");
                Button deleteProfile = new Button("Delete profile");
                Button refreshRemote = new Button("Refresh");
                FilePane ftpOwner = ftpPane != null && ftpPane.remoteConnection != null ? ftpPane : null;
                Label connectionLabel = new Label(
                        ftpOwner == null ? "Not connected" : "Connected");

                connect.setOnAction(e -> connectRemote(profiles, connectionLabel));
                disconnect.setOnAction(e -> {
                    FilePane owner = ftpPane;
                    if (owner != null) {
                        resetFtpPane(owner);
                    } else if (remoteConnection != null) {
                        remoteConnection.close();
                        remoteConnection = null;
                        remoteMode = false;
                        refresh();
                    }
                    ftpPane = null;
                    connectionLabel.setText("Not connected");
                    selectedFunction = "None";
                    if (functionSelector != null) functionSelector.setValue("None");
                    updateFunctionPanels();
                });
                deleteProfile.setOnAction(e -> {
                    String name = profiles.getValue();
                    if (name == null) {
                        info("Please select a profile first.");
                        return;
                    }
                    Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                            "Delete profile '" + name + "'?", ButtonType.YES, ButtonType.NO);
                    if (confirm.showAndWait().orElse(ButtonType.NO) == ButtonType.YES) {
                        Preferences store = remoteProfileStore();
                        String key = remoteProfileKey(name);
                        for (String suffix : List.of(".name", ".protocol", ".host", ".port",
                                ".username", ".password", ".directory")) {
                            store.remove(key + suffix);
                        }
                        try {
                            store.flush();
                        } catch (java.util.prefs.BackingStoreException ex) {
                            error("Could not delete profile", new IOException(ex.getMessage()));
                        }
                        loadRemoteProfileNames(profiles);
                    }
                });
                refreshRemote.setOnAction(e -> refresh());

                functionOptionsPanel.getChildren().addAll(
                        new Label("FTP / FTPS / SFTP:"), profiles,
                        connect, disconnect, deleteProfile, refreshRemote, connectionLabel);
            }
        }
        void activate() {
            if (leftPane != null) leftPane.getStyleClass().remove("active-pane");
            if (rightPane != null) rightPane.getStyleClass().remove("active-pane");
            if (!getStyleClass().contains("active-pane")) getStyleClass().add("active-pane");
            activePane = this;
            updateFunctionPanels();
            setStatus("Active: " + (isBrowsingArchive() ? archiveDisplayPath()
                    : remoteMode ? remoteDirectory : currentDirectory));
        }
        void focusList() { table.requestFocus(); }

        boolean isBrowsingArchive() { return archivePath != null; }
        Path archiveFile() { return archivePath; }

        private String archiveDisplayPath() {
            return archivePath + (archiveDirectory.isEmpty() ? "" : "/" + archiveDirectory);
        }

        private void enterArchive(Path path, boolean temporary) {
            if (archiveLoadTask != null && !archiveLoadTask.isDone()) archiveLoadTask.cancel();
            if (isBrowsingArchive()) {
                archiveHistory.push(new ArchiveState(archivePath, archiveIndex,
                        archiveDirectory, archiveTemporary));
            }
            archivePath = path.toAbsolutePath().normalize();
            archiveDirectory = "";
            archiveIndex = null;
            archiveTemporary = temporary;
            archiveLoadTask = null;
            markedArchivePaths.clear();
            markedPaths.clear();
            markedRemotePaths.clear();
            filterField.clear();
            refresh();
            activate();
        }

        private void leaveArchive() {
            if (!archiveDirectory.isEmpty()) {
                focusArchivePathAfterRefresh = archiveDirectory;
                int slash = archiveDirectory.lastIndexOf('/');
                archiveDirectory = slash < 0 ? "" : archiveDirectory.substring(0, slash);
                markedArchivePaths.clear();
                refresh();
                return;
            }
            if (archiveLoadTask != null && !archiveLoadTask.isDone()) archiveLoadTask.cancel();
            Path leavingArchive = archivePath;
            deleteTemporaryArchive(archivePath, archiveTemporary);
            if (!archiveHistory.isEmpty()) {
                ArchiveState previous = archiveHistory.pop();
                archivePath = previous.path();
                archiveIndex = previous.index();
                archiveDirectory = previous.directory();
                archiveTemporary = previous.temporary();
            } else {
                archivePath = null;
                archiveIndex = null;
                archiveDirectory = "";
                archiveTemporary = false;
                // Returning to the local listing: put the cursor back on the
                // archive file that was just closed.
                focusPathAfterRefresh = leavingArchive;
            }
            archiveLoadTask = null;
            markedArchivePaths.clear();
            markedRemotePaths.clear();
            refresh();
            activate();
        }

        private void deleteTemporaryArchive(Path path, boolean temporary) {
            if (!temporary || path == null) return;
            try { Files.deleteIfExists(path); }
            catch (IOException ignored) { path.toFile().deleteOnExit(); }
        }

        void refresh() {
            // Automatically refresh the opposite pane as well so both stay in sync (if not already refreshing to prevent recursion)
            FilePane opposite = this == leftPane ? rightPane : leftPane;
            if (opposite != null && opposite != this) {
                // Avoid infinite recursion if opposite calls back
            }
            if (remoteMode && remoteConnection != null) {
                Task<List<RemoteEntry>> task = new Task<>() {
                    @Override protected List<RemoteEntry> call() throws Exception {
                        return remoteConnection.list(remoteDirectory);
                    }
                };
                task.setOnSucceeded(e -> {
                    entries.clear();
                    entries.add(new FileEntry(null, null, null, "..", true, 0, "", 0L));
                    List<RemoteEntry> remoteItems = new ArrayList<>(task.getValue());
                    remoteItems.sort(Comparator.comparing(RemoteEntry::directory).reversed()
                            .thenComparing(RemoteEntry::name, String.CASE_INSENSITIVE_ORDER));
                    for (RemoteEntry item : remoteItems) {
                        entries.add(new FileEntry(null, item.path(), null, item.name(), item.directory(),
                                item.size(), item.modifiedMillis() <= 0 ? "—" :
                                dateFormat.format(java.time.Instant.ofEpochMilli(item.modifiedMillis())),
                                item.modifiedMillis()));
                    }
                    remoteDirectory = remoteConnection.currentDirectory();
                    updatePathFieldDisplay();
                    driveSelector.setDisable(true);
                    table.sort();
                    restoreParentFocusIfNeeded();
                    setStatus("FTP: " + remoteDirectory + " — " + entries.size() + " item(s)");
                });
                task.setOnFailed(e -> error("FTP directory listing failed", new IOException(
                        String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
                Thread worker = new Thread(task, "ftp-listing");
                worker.setDaemon(true);
                worker.start();
                return;
            }
            if (isBrowsingArchive()) {
                entries.clear();
                entries.add(new FileEntry(null, null, null, "..", true, 0, "", 0L));
                driveSelector.setDisable(true);
                browseButton.setDisable(true);
                pathField.setEditable(false);
                updatePathFieldDisplay();
                if (archiveIndex != null) {
                    for (ArchiveService.BrowsableEntry item : archiveIndex.listChildren(archiveDirectory)) {
                        entries.add(new FileEntry(null, null, item.path(), item.name(), item.directory(),
                                item.size(), "—", 0L));
                    }
                    setStatus("Archive: " + archivePath.getFileName()
                            + (archiveDirectory.isEmpty() ? "" : " / " + archiveDirectory));
                    table.sort();
                    restoreParentFocusIfNeeded();
                    return;
                }
                if (archiveLoadTask == null || archiveLoadTask.isDone()) {
                    Path loadingArchive = archivePath;
                    Task<ArchiveService.ArchiveIndex> task = new Task<>() {
                        @Override protected ArchiveService.ArchiveIndex call() throws Exception {
                            return ArchiveService.openForBrowsing(loadingArchive);
                        }
                    };
                    archiveLoadTask = task;
                    task.setOnSucceeded(event -> {
                        if (archiveLoadTask != task || !Objects.equals(archivePath, loadingArchive)) return;
                        archiveIndex = task.getValue();
                        archiveLoadTask = null;
                        refresh();
                    });
                    task.setOnFailed(event -> {
                        if (archiveLoadTask != task || !Objects.equals(archivePath, loadingArchive)) return;
                        Throwable failure = task.getException();
                        archiveLoadTask = null;
                        error("Could not read archive", new IOException(
                                String.valueOf(failure == null ? "Unknown error" : failure.getMessage())));
                    });
                    Thread worker = new Thread(task, "archive-index");
                    worker.setDaemon(true);
                    worker.start();
                    setStatus("Reading archive " + archivePath.getFileName() + "…");
                }
                return;
            }
            entries.clear();
            entries.add(new FileEntry(null, null, null, "..", true, 0, "", 0L));
            try (var stream = Files.list(currentDirectory)) {
                List<Path> paths = stream
                        .filter(p -> showHidden || !isHiddenPath(p))
                        .sorted(Comparator.comparing((Path p) -> !Files.isDirectory(p))
                                .thenComparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                        .toList();
                for (Path path : paths) {
                    try {
                        boolean directory = Files.isDirectory(path);
                        long modifiedMillis = Files.getLastModifiedTime(path).toMillis();
                        entries.add(new FileEntry(path, null, null, path.getFileName().toString(), directory,
                                directory ? 0 : Files.size(path),
                                dateFormat.format(java.time.Instant.ofEpochMilli(modifiedMillis)),
                                modifiedMillis));
                    } catch (IOException ignored) { }
                }
                updatePathFieldDisplay();
                driveSelector.setDisable(false);
                browseButton.setDisable(false);
                pathField.setEditable(true);
                updateDriveSelection();
                table.sort();
                restoreParentFocusIfNeeded();
            } catch (IOException ex) { error("Cannot read directory", ex); }
        }

        private boolean isHiddenPath(Path path) {
            if (path.getFileName().toString().startsWith(".")) return true;
            try { return Files.isHidden(path); }
            catch (IOException | SecurityException ignored) { return false; }
        }

        private void refreshDriveList() {
            List<DriveEntry> drives = new ArrayList<>();
            FileSystemView fileSystemView = FileSystemView.getFileSystemView();

            // Normal drive letters, including mapped network drives.
            for (java.io.File root : java.io.File.listRoots()) {
                Path rootPath = root.toPath().toAbsolutePath().normalize();
                String displayName = fileSystemView.getSystemDisplayName(root);
                String label = rootPath + (displayName == null || displayName.isBlank()
                        ? "" : " — " + displayName);
                drives.add(new DriveEntry(rootPath, label));
            }

            drives.sort(Comparator.comparing(DriveEntry::label, String.CASE_INSENSITIVE_ORDER));
            driveSelector.setItems(FXCollections.observableArrayList(drives));
            updateDriveSelection();
        }

        private void updatePathFieldDisplay() {
            if (pathField == null) return;

            String fullPath = isBrowsingArchive() ? archiveDisplayPath()
                    : remoteMode ? remoteDirectory : currentDirectory.toString();

            if (pathField.isFocused()) {
                pathField.setText(fullPath);
                return;
            }

            if (remoteMode) fullPath = "FTP: " + fullPath;
            pathField.setText(shortenPathForDisplay(fullPath));
        }

        private String shortenPathForDisplay(String fullPath) {
            if (fullPath == null || fullPath.isEmpty()) return "";

            double availableWidth = pathField.getWidth() - 20;
            if (availableWidth <= 0) return fullPath;

            javafx.scene.text.Text measurement = new javafx.scene.text.Text();
            measurement.setFont(pathField.getFont());

            if (textFits(fullPath, availableWidth, measurement)) return fullPath;

            String shortened = fullPath;

            while (!shortened.isEmpty()
                    && !textFits(".." + shortened, availableWidth, measurement)) {
                shortened = shortened.substring(1);
            }

            return ".." + shortened;
        }
        private boolean textFits(String value, double availableWidth,
                                 javafx.scene.text.Text measurement) {
            measurement.setText(value);
            return measurement.getLayoutBounds().getWidth() <= availableWidth;
        }
        private void updateDriveSelection() {
            if (remoteMode || currentDirectory == null) {
                driveSelector.getSelectionModel().clearSelection();
                return;
            }
            DriveEntry matchingDrive = driveSelector.getItems().stream()
                    .filter(drive -> currentDirectory.startsWith(drive.root()))
                    .max(Comparator.comparingInt(drive -> drive.root().getNameCount()))
                    .orElse(null);
            driveSelector.setValue(matchingDrive);
        }

        private Path restoreDriveDirectory(Path driveRoot) {
            String saved = directoryPreferences.get(drivePreferenceKey(driveRoot), "");
            if (!saved.isBlank()) {
                try {
                    Path path = Path.of(saved).toAbsolutePath().normalize();
                    if (path.startsWith(driveRoot) && Files.isDirectory(path)) return path;
                } catch (InvalidPathException ignored) { }
            }
            return driveRoot;
        }

        private String drivePreferenceKey(Path driveRoot) {
            String root = driveRoot.toString().toLowerCase(Locale.ROOT);
            return panePreferenceKey + ".drive." + Integer.toUnsignedString(root.hashCode(), 16);
        }

        private void restoreParentFocusIfNeeded() {
            boolean focusParent = focusParentAfterRefresh;
            Path targetPath = focusPathAfterRefresh;
            String targetRemote = focusRemotePathAfterRefresh;
            String targetArchive = focusArchivePathAfterRefresh;
            if (!focusParent && targetPath == null && targetRemote == null && targetArchive == null) return;

            focusParentAfterRefresh = false;
            focusPathAfterRefresh = null;
            focusRemotePathAfterRefresh = null;
            focusArchivePathAfterRefresh = null;

            ObservableList<FileEntry> items = table.getItems();
            int index = -1;
            for (int i = 0; i < items.size(); i++) {
                FileEntry item = items.get(i);
                if (item.isParent()) continue;
                if (targetPath != null && targetPath.equals(item.path())) { index = i; break; }
                if (targetRemote != null && targetRemote.equals(item.remotePath())) { index = i; break; }
                if (targetArchive != null && targetArchive.equals(item.archiveEntryPath())) { index = i; break; }
            }
            // Fall back to the ".." row when the previous child is no longer listed.
            if (index < 0 && (focusParent || targetPath != null || targetRemote != null || targetArchive != null)) {
                for (int i = 0; i < items.size(); i++) {
                    if (items.get(i).isParent()) { index = i; break; }
                }
            }
            if (index < 0) return;
            table.getSelectionModel().clearAndSelect(index);
            table.getFocusModel().focus(index);
            table.scrollTo(index);
            table.requestFocus();
        }

        private void restoreSortOrder() {
            applySortOrderSetting(
                    directoryPreferences.get("sort.column", ""),
                    directoryPreferences.get("sort.direction", "ASCENDING"));
        }

        private void applySortOrderSetting(String columnKey, String direction) {
            TableColumn<FileEntry, ?> column = sortColumn(columnKey);
            restoringSortOrder = true;
            try {
                if (column == null) {
                    table.getSortOrder().clear();
                } else {
                    column.setSortType("DESCENDING".equals(direction)
                            ? TableColumn.SortType.DESCENDING : TableColumn.SortType.ASCENDING);
                    table.getSortOrder().setAll(column);
                }
            } finally {
                restoringSortOrder = false;
            }
        }

        private TableColumn<FileEntry, ?> sortColumn(String key) {
            return switch (key) {
                case "name" -> nameColumn;
                case "extension" -> extensionColumn;
                case "size" -> sizeColumn;
                case "modified" -> modifiedColumn;
                default -> null;
            };
        }

        private void saveSortOrder() {
            if (restoringSortOrder) return;
            List<TableColumn<FileEntry, ?>> order = table.getSortOrder();
            String key;
            String direction;
            if (order.isEmpty()) {
                key = "";
                direction = "";
            } else {
                TableColumn<FileEntry, ?> column = order.get(0);
                key = switch (column.getText()) {
                    case "Name" -> "name";
                    case "Ext" -> "extension";
                    case "Size" -> "size";
                    case "Modified" -> "modified";
                    default -> "";
                };
                direction = column.getSortType().name();
            }
            // The sort choice is global: one setting shared by both panes and
            // every directory.
            directoryPreferences.put("sort.column", key);
            directoryPreferences.put("sort.direction", direction);
            applySortOrderToOtherPane(key, direction);
        }

        private void applySortOrderToOtherPane(String columnKey, String direction) {
            FilePane other = this == leftPane ? rightPane : leftPane;
            if (other != null && other != this) other.applySortOrderSetting(columnKey, direction);
        }

        void navigate(Path path) {
            if (isBrowsingArchive()) return;
            closeMediaPreview();
            Path normalized = path.toAbsolutePath().normalize();
            if (!Files.isDirectory(normalized)) { info("Directory does not exist: " + normalized); return; }
            currentDirectory = normalized;
            Path driveRoot = driveSelector.getItems().stream()
                    .map(DriveEntry::root)
                    .filter(normalized::startsWith)
                    .max(Comparator.comparingInt(Path::getNameCount))
                    .orElse(null);
            if (driveRoot != null) {
                directoryPreferences.put(drivePreferenceKey(driveRoot), normalized.toString());
            }
            markedPaths.clear();
            markedRemotePaths.clear();
            refresh();
            activate();
        }

        void reveal(Path path) {
            Path normalized = path.toAbsolutePath().normalize();
            Path parent = normalized.getParent();
            if (parent == null) {
                navigate(normalized);
                return;
            }
            filterField.clear();
            navigate(parent);
            for (int i = 0; i < table.getItems().size(); i++) {
                FileEntry entry = table.getItems().get(i);
                if (!entry.isParent() && normalized.equals(entry.path())) {
                    table.getSelectionModel().clearAndSelect(i);
                    table.getFocusModel().focus(i);
                    table.scrollTo(i);
                    break;
                }
            }
            activePane = this;
            activate();
            focusList();
        }

        private void showSelectedMediaInOtherPane(FileEntry item) {
            if (this != leftPane && this != rightPane) return;
            FilePane other = this == leftPane ? rightPane : leftPane;
            if (!automaticPreviewEnabled || item == null || item.directory() || item.remote() || item.archive()
                    || item.path() == null || !MediaPreview.supports(item.path())) {
                other.closeMediaPreview();
                return;
            }
            other.showMediaPreview(item.path());
        }

        void refreshSelectedMediaPreview() {
            showSelectedMediaInOtherPane(table.getSelectionModel().getSelectedItem());
        }

        private void showMediaPreview(Path file) {
            Path normalized = file.toAbsolutePath().normalize();
            if (Objects.equals(mediaPreviewPath, normalized) && mediaPreview != null) return;
            closeMediaPreview();
            mediaPreviewPath = normalized;
            mediaPreview = new MediaPreview(normalized, this::closeMediaPreview);
            setCenter(mediaPreview);
        }

        /** Returns true if this pane is currently showing a preview of the given file. */
        boolean isShowingPreview(Path file) {
            if (mediaPreview == null || mediaPreviewPath == null || file == null) return false;
            return mediaPreviewPath.equals(file.toAbsolutePath().normalize());
        }

        private void closeMediaPreview() {
            if (mediaPreview == null) return;
            mediaPreview.close();
            mediaPreview = null;
            mediaPreviewPath = null;
            setCenter(table);
        }

        void open(Path path) {
            if (Files.isDirectory(path)) navigate(path);
            else if (ArchiveService.isBrowsableArchive(path)) {
                enterArchive(path, false);
            }
            else {
                try {
                    String pathStr = path.toAbsolutePath().toString();
                    String name = path.getFileName().toString();
                    int dot = name.lastIndexOf('.');
                    String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
                    if (ext.equals("exe") || ext.equals("bat") || ext.equals("cmd") || ext.equals("com") || ext.equals("lnk")) {
                        new ProcessBuilder("cmd.exe", "/c", "start", "", pathStr).start();
                    } else {
                        java.awt.Desktop.getDesktop().open(path.toFile());
                    }
                } catch (Exception ex) {
                    try {
                        java.awt.Desktop.getDesktop().open(path.toFile());
                    } catch (Exception ex2) {
                        error("Cannot open file", ex2);
                    }
                }
            }
        }

        private void openArchiveEntry(FileEntry item) {
            Path containingArchive = archivePath;
            String name = item.name();
            int dot = name.indexOf('.');
            String suffix = dot < 0 ? ".tmp" : name.substring(dot);
            if (suffix.length() > 32) suffix = ".tmp";
            String temporarySuffix = suffix;
            Task<Path> task = new Task<>() {
                @Override protected Path call() throws Exception {
                    Path extracted = Files.createTempFile("cscommander-archive-item-", temporarySuffix);
                    extracted.toFile().deleteOnExit();
                    try {
                        ArchiveService.extractEntry(containingArchive, item.archiveEntryPath(), extracted);
                        return extracted;
                    } catch (Exception failure) {
                        Files.deleteIfExists(extracted);
                        throw failure;
                    }
                }
            };
            task.setOnSucceeded(event -> {
                Path extracted = task.getValue();
                if (!Objects.equals(archivePath, containingArchive)) {
                    extracted.toFile().deleteOnExit();
                    return;
                }
                if (ArchiveService.isBrowsableArchive(extracted)) {
                    enterArchive(extracted, true);
                } else {
                    try { java.awt.Desktop.getDesktop().open(extracted.toFile()); }
                    catch (Exception ex) { error("Cannot open archive item", ex); }
                }
            });
            task.setOnFailed(event -> error("Cannot extract archive item", new IOException(
                    String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
            Thread worker = new Thread(task, "archive-item-open");
            worker.setDaemon(true);
            worker.start();
            setStatus("Extracting " + name + " temporarily…");
        }

        void openWithSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null || selected.path() == null) return;
            try {
                ProcessBuilder pb = new ProcessBuilder("rundll32.exe", "shell32.dll,OpenAs_RunDLL", selected.path().toAbsolutePath().toString());
                pb.start();
            } catch (Exception ex) {
                error("Cannot open 'Open With' dialog", ex);
            }
        }

        void shareSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null || selected.path() == null) return;
            try {
                ProcessBuilder pb = new ProcessBuilder("explorer.exe", "/select,", selected.path().toAbsolutePath().toString());
                pb.start();
            } catch (Exception ex) {
                error("Cannot share file", ex);
            }
        }

        void openSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) return;
            if (selected.isParent()) { goParent(); return; }
            if (isBrowsingArchive()) {
                if (selected.directory()) {
                    archiveDirectory = selected.archiveEntryPath();
                    markedArchivePaths.clear();
                    refresh();
                } else openArchiveEntry(selected);
                return;
            }
            if (remoteMode) {
                if (selected.directory()) {
                    focusParentAfterRefresh = true;
                    remoteDirectory = selected.remotePath();
                    refresh();
                } else info("Remote file selected: use F5 to copy it to the other pane.");
            } else if (selected.directory()) {
                focusParentAfterRefresh = true;
                navigate(selected.path());
            } else open(selected.path());
        }

        void viewSelected() {
            viewEntry(table.getSelectionModel().getSelectedItem());
        }

        private void viewEntry(FileEntry selected) {
            if (selected == null || selected.isParent()) return;
            if (selected.directory()) {
                info("Select a file to view.");
                return;
            }
            FilePane other = this == leftPane ? rightPane : leftPane;

            if (selected.remote() && remoteMode && remoteConnection != null) {
                previewRemoteFile(selected, other);
                return;
            }

            if (isBrowsingArchive() || selected.archive()) {
                info("Copy the file to a local panel before viewing it.");
                return;
            }

            Path file = selected.path();
            if (file == null || !Files.isRegularFile(file)) return;
            if (other.isShowingPreview(file)) {
                other.closeMediaPreview();
                automaticPreviewEnabled = false;
                updatePreviewToggleAppearance();
                setStatus("Preview closed.");
                return;
            }
            automaticPreviewEnabled = true;
            updatePreviewToggleAppearance();
            other.showMediaPreview(file);
        }

        /** Downloads a remote file into the local temp directory and previews it. */
        private void previewRemoteFile(FileEntry selected, FilePane other) {
            String remotePath = selected.remotePath();
            String name = selected.name();
            Path cached = remotePreviewCache.get(remotePath);
            if (cached != null && Files.isRegularFile(cached)) {
                if (other.isShowingPreview(cached)) {
                    other.closeMediaPreview();
                    automaticPreviewEnabled = false;
                    updatePreviewToggleAppearance();
                    setStatus("Preview closed.");
                    return;
                }
                automaticPreviewEnabled = true;
                updatePreviewToggleAppearance();
                other.showMediaPreview(cached);
                setStatus("Preview: " + name);
                return;
            }

            automaticPreviewEnabled = true;
            updatePreviewToggleAppearance();
            RemoteConnectionService connection = remoteConnection;
            Task<Path> task = new Task<>() {
                @Override protected Path call() throws Exception {
                    String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
                    Path temp = Files.createTempFile("cscommander-ftp-preview-", "-" + safeName);
                    temp.toFile().deleteOnExit();
                    connection.download(remotePath, temp);
                    return temp;
                }
            };
            task.setOnSucceeded(e -> {
                Path temp = task.getValue();
                remotePreviewCache.put(remotePath, temp);
                other.closeMediaPreview();
                other.showMediaPreview(temp);
                setStatus("Preview: " + name);
            });
            task.setOnFailed(e -> error("FTP preview failed", new IOException(
                    String.valueOf(task.getException() == null ? "Unknown error"
                            : task.getException().getMessage()))));
            setStatus("Downloading " + name + " to the temp folder…");
            Thread worker = new Thread(task, "ftp-preview-download");
            worker.setDaemon(true);
            worker.start();
        }

        void editSelected() {
            editEntry(table.getSelectionModel().getSelectedItem());
        }

        private void editEntry(FileEntry selected) {
            if (selected == null || selected.isParent()) return;
            if (selected.directory()) {
                info("Select a file to edit.");
                return;
            }

            if (remoteMode && remoteConnection != null) {
                String remotePath = selected.remotePath();
                String name = selected.name();
                Task<Void> task = new Task<>() {
                    @Override protected Void call() throws Exception {
                        Path tempFile = Files.createTempFile("cscommander-ftp-edit-", "-" + name);
                        tempFile.toFile().deleteOnExit();
                        remoteConnection.download(remotePath, tempFile);
                        
                        long lastModifiedBefore = Files.getLastModifiedTime(tempFile).toMillis();

                        if (!openInEditor(tempFile)) {
                            throw new IOException("No editor could be started for " + name + ".");
                        }
                        
                        long lastModified = lastModifiedBefore;
                        int checks = 0;
                        while (checks < 86400 && Files.exists(tempFile)) {
                            Thread.sleep(2000);
                            long currentModified = Files.getLastModifiedTime(tempFile).toMillis();
                            if (currentModified != lastModified) {
                                lastModified = currentModified;
                                remoteConnection.upload(tempFile, remotePath);
                                SoundPlayer.notifySuccess();
                                javafx.application.Platform.runLater(() -> setStatus("FTP: " + name + " updated and uploaded successfully."));
                            }
                            checks++;
                        }
                        return null;
                    }
                };
                task.setOnFailed(e -> error("FTP file edit failed", new IOException(String.valueOf(task.getException()))));
                Thread worker = new Thread(task, "ftp-edit-worker");
                worker.setDaemon(true);
                worker.start();
                setStatus("Downloading " + name + " for editing...");
                return;
            }

            if (isBrowsingArchive() || selected.archive()) {
                info("Copy the file to a local panel before editing it.");
                return;
            }

            Path file = selected.path();
            if (file == null || !Files.isRegularFile(file)) return;
            if (!openInEditor(file)) {
                info("No editor is configured for this file type.");
            }
        }

        void goParent() {
            if (isBrowsingArchive()) {
                leaveArchive();
                return;
            }
            if (remoteMode) {
                if (!remoteDirectory.equals("/")) {
                    String leavingDirectory = remoteDirectory;
                    int end = remoteDirectory.endsWith("/") ? remoteDirectory.length() - 1 : remoteDirectory.length();
                    int slash = remoteDirectory.lastIndexOf('/', end - 1);
                    remoteDirectory = slash <= 0 ? "/" : remoteDirectory.substring(0, slash);
                    focusRemotePathAfterRefresh = leavingDirectory;
                    refresh();
                }
                return;
            }
            Path parent = currentDirectory.getParent();
            if (parent != null) {
                focusPathAfterRefresh = currentDirectory;
                navigate(parent);
            }
        }

        void chooseDirectory() {
            if (isBrowsingArchive()) return;
            if (remoteMode) { info("With an FTP connection, enter the path directly in the field above."); return; }
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose directory");
            chooser.setInitialDirectory(currentDirectory.toFile());
            var selected = chooser.showDialog(getScene().getWindow());
            if (selected != null) navigate(selected.toPath());
        }

        private boolean isMarked(FileEntry item) {
            if (item == null || item.isParent()) return false;
            return item.archive() ? markedArchivePaths.contains(item.archiveEntryPath())
                    : item.remote() ? markedRemotePaths.contains(item.remotePath())
                    : markedPaths.contains(item.path());
        }

        private void toggleMarked(FileEntry item) {
            if (item == null || item.isParent()) return;
            if (item.archive()) {
                if (!markedArchivePaths.add(item.archiveEntryPath()))
                    markedArchivePaths.remove(item.archiveEntryPath());
            } else if (item.remote()) {
                if (!markedRemotePaths.add(item.remotePath())) markedRemotePaths.remove(item.remotePath());
            } else {
                if (!markedPaths.add(item.path())) markedPaths.remove(item.path());
            }
            table.refresh();
            setStatus((markedPaths.size() + markedRemotePaths.size() + markedArchivePaths.size())
                    + " marked item(s) — " + item.name());
        }

        private void toggleMarkedFocused() {
            FileEntry focused = table.getFocusModel().getFocusedItem();
            if (focused == null) focused = table.getSelectionModel().getSelectedItem();
            if (focused == null || focused.isParent()) return;
            if (focused.archive()) {
                if (!markedArchivePaths.add(focused.archiveEntryPath()))
                    markedArchivePaths.remove(focused.archiveEntryPath());
            } else if (focused.remote()) {
                if (!markedRemotePaths.add(focused.remotePath())) markedRemotePaths.remove(focused.remotePath());
            } else {
                if (!markedPaths.add(focused.path())) markedPaths.remove(focused.path());
            }
            table.refresh();
            setStatus((markedPaths.size() + markedRemotePaths.size() + markedArchivePaths.size())
                    + " marked item(s) — " + focused.name());
        }

        List<FileEntry> selectedEntries() {
            if (isBrowsingArchive() && !markedArchivePaths.isEmpty()) {
                return entries.stream().filter(item -> !item.isParent() && item.archive()
                        && markedArchivePaths.contains(item.archiveEntryPath())).toList();
            }
            if (remoteMode && !markedRemotePaths.isEmpty()) {
                return entries.stream().filter(item -> !item.isParent() && item.remote()
                        && markedRemotePaths.contains(item.remotePath())).toList();
            }
            if (!remoteMode && !markedPaths.isEmpty()) {
                return entries.stream().filter(item -> !item.isParent() && !item.remote() && !item.archive()
                        && markedPaths.contains(item.path())).toList();
            }
            List<FileEntry> selected = new ArrayList<>(table.getSelectionModel().getSelectedItems());
            selected.removeIf(FileEntry::isParent);
            if (!selected.isEmpty()) return List.copyOf(selected);
            FileEntry focused = table.getFocusModel().getFocusedItem();
            return focused == null ? List.of() : List.of(focused);
        }

        List<Path> selectedPaths() {
            return selectedEntries().stream().filter(item -> !item.remote() && !item.archive())
                    .map(FileEntry::path).collect(Collectors.toList());
        }

        void renameSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) return;
            if (selected.archive()) {
                info("Archive items are read-only. Use Copy or Extract.");
                return;
            }
            TextInputDialog dialog = new TextInputDialog(selected.name());
            dialog.setHeaderText("Rename item");
            dialog.setContentText("New name:");
            dialog.showAndWait().ifPresent(name -> {
                if (name.isBlank()) return;
                if (remoteMode) {
                    Task<Void> task = new Task<>() {
                        @Override protected Void call() throws Exception {
                            remoteConnection.rename(new RemoteEntry(selected.name(), selected.remotePath(),
                                    selected.directory(), selected.size(), 0), name.trim());
                            return null;
                        }
                    };
                    task.setOnSucceeded(e -> refresh());
                    task.setOnFailed(e -> error("Remote rename failed", new IOException(
                            String.valueOf(task.getException() == null ? "Unknown error" : task.getException().getMessage()))));
                    Thread worker = new Thread(task, "ftp-rename");
                    worker.setDaemon(true); worker.start();
                } else {
                    try {
                        Files.move(selected.path(), currentDirectory.resolve(name.trim()));
                        refresh();
                    } catch (IOException ex) { error("Rename failed", ex); }
                }
            });
        }

        void showProperties() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null || remoteMode || selected.archive()) return;
            try {
                String details = "Name: " + selected.path().getFileName()
                        + "\nPath: " + selected.path()
                        + "\nType: " + (selected.directory() ? "Directory" : "File")
                        + "\nSize: " + (selected.directory() ? "—" : humanSize(Files.size(selected.path())))
                        + "\nModified: " + Files.getLastModifiedTime(selected.path());
                Alert alert = new Alert(Alert.AlertType.INFORMATION, details, ButtonType.OK);
                alert.setHeaderText("Properties");
                alert.showAndWait();
            } catch (IOException ex) { error("Properties unavailable", ex); }
        }
    }

    private record DriveEntry(Path root, String label) {
        @Override public String toString() { return label; }
    }

    private record FileEntry(Path path, String remotePath, String archiveEntryPath, String name,
                             boolean directory, long size, String modified,
                             long modifiedMillis) {
        boolean remote() { return remotePath != null; }
        boolean archive() { return archiveEntryPath != null; }
        boolean isParent() {
            return path == null && remotePath == null && archiveEntryPath == null && "..".equals(name);
        }
        String displayName() { return (directory ? "▸  " : "    ") + name; }
        String baseName() {
            if (directory || isParent()) return name;
            int dot = name.lastIndexOf('.');
            return dot > 0 ? name.substring(0, dot) : name;
        }
        String extension() {
            if (directory || isParent()) return "";
            int dot = name.lastIndexOf('.');
            return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
        }
    }

    private record ArchiveState(Path path, ArchiveService.ArchiveIndex index,
                                String directory, boolean temporary) {}

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB", "PB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    private static long parseHumanSize(String value) {
        if (value == null || value.isBlank() || "<DIR>".equals(value)) return -1L;
        String normalized = value.trim().replace(',', '.').toUpperCase(Locale.ROOT);
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("^([0-9]+(?:\\.[0-9]+)?)\\s*(B|KB|MB|GB|TB|PB)?$")
                .matcher(normalized);
        if (!matcher.matches()) return -1L;
        double amount = Double.parseDouble(matcher.group(1));
        String unit = matcher.group(2);
        int power = switch (unit == null ? "B" : unit) {
            case "KB" -> 1;
            case "MB" -> 2;
            case "GB" -> 3;
            case "TB" -> 4;
            case "PB" -> 5;
            default -> 0;
        };
        return (long) (amount * Math.pow(1024, power));
    }

    public static void main(String[] args) { launch(args); }
}
