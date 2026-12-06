package com.cscommander;

import javafx.application.Application;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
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

/** First working CsCommander milestone: independent dual-pane local file browsing. */
public class CsCommanderApp extends Application {
    private FilePane leftPane;
    private FilePane rightPane;
    private FilePane activePane;
    private RemoteBrowserWindow remoteBrowserWindow;
    private Label status;
    private final DateTimeFormatter dateFormat =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    @Override public void start(Stage stage) {
        leftPane = new FilePane(homeDirectory());
        rightPane = new FilePane(homeDirectory());
        activePane = leftPane;

        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        SplitPane panes = new SplitPane(leftPane, rightPane);
        panes.setDividerPositions(0.5);
        root.setCenter(panes);
        VBox bottomArea = new VBox(buildTopBar(stage), buildFunctionSelector(), buildStatusBar());
        root.setBottom(bottomArea);

        // Explicitly request the native Windows frame (title bar, system
        // buttons and resize borders). This must be set before the Stage is shown.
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
        // Start with the last usable normal bounds, then restore maximized state
        // only after the native decorated window has been created.
        stage.show();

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
            javafx.application.Platform.runLater(() -> WindowsWindowFrame.restore(stage));
            if (!isMaximized) javafx.application.Platform.runLater(saveNormalBounds);
        });
        stage.setOnCloseRequest(event -> {
            windowPrefs.putBoolean("maximized", stage.isMaximized());
            saveNormalBounds.run();
            try { windowPrefs.flush(); } catch (java.util.prefs.BackingStoreException ignored) { }
        });

        // JavaFX creates the native HWND during show(). Reapply the standard
        // Windows frame after creation and after its first native sizing pass.
        javafx.application.Platform.runLater(() -> WindowsWindowFrame.restore(stage));
        PauseTransition initialFrameRefresh = new PauseTransition(Duration.millis(500));
        initialFrameRefresh.setOnFinished(event -> WindowsWindowFrame.restore(stage));
        initialFrameRefresh.play();
        if (restoreMaximized) {
            javafx.application.Platform.runLater(() -> stage.setMaximized(true));
        }

        refreshBoth();
    }

    private HBox buildTopBar(Stage stage) {
        Button copy = button("F5  Copy", e -> copySelected());
        Button move = button("F6  Move", e -> moveSelected());
        Button mkdir = button("F7  New folder", e -> createFolder());
        Button delete = button("F8  Delete", e -> deleteSelected());
        Button pack = button("Pack ZIP", e -> packSelected(stage));
        Button extract = button("Extract ZIP", e -> extractSelected(stage));
        Button refresh = button("Refresh", e -> refreshBoth());
        Button remote = button("FTP / SFTP", e -> openRemoteBrowser(stage));
        Button swap = button("Swap panes", e -> {
            SplitPane split = (SplitPane) ((BorderPane) stage.getScene().getRoot()).getCenter();
            split.getItems().setAll(rightPane, leftPane);
            FilePane temp = leftPane;
            leftPane = rightPane;
            rightPane = temp;
            activePane = leftPane;
        });
        HBox bar = new HBox(8, copy, move, mkdir, delete, pack, extract, remote, refresh, swap);
        bar.setPadding(new Insets(10));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("toolbar");
        return bar;
    }

    private void openRemoteBrowser(Stage owner) {
        if (remoteBrowserWindow == null) {
            remoteBrowserWindow = new RemoteBrowserWindow(owner);
        }
        remoteBrowserWindow.show();
    }

    private HBox buildFunctionSelector() {
        Label label = new Label("Funktionen:");
        ComboBox<String> selector = new ComboBox<>(FXCollections.observableArrayList(
                "Keine", "FTP / SFTP"));
        selector.setValue("Keine");
        selector.setOnAction(e -> {
            String selected = selector.getValue();
            if ("FTP / SFTP".equals(selected)) {
                activePane.showFunctionPanel("FTP / SFTP");
            } else {
                activePane.showFunctionPanel(null);
            }
        });
        HBox bar = new HBox(8, label, selector);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(5, 10, 5, 10));
        bar.getStyleClass().add("toolbar");
        return bar;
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
        if (event.getCode() == KeyCode.F5) { copySelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F6) { moveSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.F7) { createFolder(); event.consume(); }
        else if (event.getCode() == KeyCode.F8 || event.getCode() == KeyCode.DELETE) { deleteSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.ENTER && activePane != null) { activePane.openSelected(); event.consume(); }
        else if (event.getCode() == KeyCode.BACK_SPACE && activePane != null) { activePane.goParent(); event.consume(); }
        else if (event.getCode() == KeyCode.TAB) {
            activePane = activePane == leftPane ? rightPane : leftPane;
            activePane.focusList();
            event.consume();
        }
    }

    private void copySelected() { transfer(false); }
    private void moveSelected() { transfer(true); }

    private void packSelected(Stage stage) {
        List<Path> selected = activePane.selectedPaths();
        if (selected.isEmpty()) { info("Select files or folders to pack."); return; }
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
        List<Path> selected = source.selectedPaths();
        if (selected.isEmpty()) { info("Select one or more files first."); return; }
        try {
            for (Path from : selected) {
                Path to = target.currentDirectory.resolve(from.getFileName());
                if (Files.exists(to)) {
                    Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                            "Overwrite " + to.getFileName() + "?", ButtonType.YES, ButtonType.NO);
                    confirm.setHeaderText("Destination already exists");
                    if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) continue;
                }
                if (move) movePath(from, to); else copyPath(from, to);
            }
            source.refresh();
            target.refresh();
            setStatus((move ? "Moved " : "Copied ") + selected.size() + " item(s) to " + target.currentDirectory);
        } catch (IOException ex) { error("File operation failed", ex); }
    }

    private void copyPath(Path source, Path target) throws IOException {
        com.cscommander.fs.FileOperations.copy(source, target);
    }

    private void movePath(Path source, Path target) throws IOException {
        com.cscommander.fs.FileOperations.move(source, target);
    }

    private void deleteSelected() {
        List<Path> selected = activePane.selectedPaths();
        if (selected.isEmpty()) { info("Select one or more files first."); return; }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Permanently delete " + selected.size() + " selected item(s)?", ButtonType.YES, ButtonType.NO);
        confirm.setHeaderText("Delete files and folders");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        try {
            for (Path path : selected) deleteTree(path);
            activePane.refresh();
            setStatus("Deleted " + selected.size() + " item(s)");
        } catch (IOException ex) { error("Delete failed", ex); }
    }

    private void createFolder() {
        TextInputDialog dialog = new TextInputDialog("New folder");
        dialog.setHeaderText("Create folder in " + activePane.currentDirectory);
        dialog.setContentText("Folder name:");
        dialog.showAndWait().ifPresent(name -> {
            if (name.isBlank()) return;
            try {
                Files.createDirectory(activePane.currentDirectory.resolve(name.trim()));
                activePane.refresh();
            } catch (IOException ex) { error("Could not create folder", ex); }
        });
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

    private static Path homeDirectory() {
        return Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private final class FilePane extends BorderPane {
        private Path currentDirectory;
        private final TextField pathField = new TextField();
        private final TableView<FileEntry> table = new TableView<>();
        private final HBox functionPanel = new HBox(8);
        private final ObservableList<FileEntry> entries = FXCollections.observableArrayList();
        private final FilteredList<FileEntry> filteredEntries = new FilteredList<>(entries, item -> true);
        private final TextField filterField = new TextField();
        private boolean showHidden;
        private final Set<Path> markedPaths = new LinkedHashSet<>();

        FilePane(Path start) {
            currentDirectory = start;
            getStyleClass().add("file-pane");

            Label paneTitle = new Label("FILE PANEL");
            paneTitle.getStyleClass().add("pane-title");
            Button up = new Button("↑");
            up.setTooltip(new Tooltip("Parent directory (Backspace)"));
            up.setOnAction(e -> goParent());
            Button browse = new Button("…");
            browse.setTooltip(new Tooltip("Choose directory"));
            browse.setOnAction(e -> chooseDirectory());
            Button reload = new Button("↻");
            reload.setTooltip(new Tooltip("Refresh directory"));
            reload.setOnAction(e -> refresh());
            filterField.setPromptText("Filter this folder…");
            filterField.setPrefWidth(150);
            filterField.textProperty().addListener((obs, oldValue, newValue) -> {
                String query = newValue == null ? "" : newValue.trim().toLowerCase(Locale.ROOT);
                filteredEntries.setPredicate(item ->
                        query.isEmpty() || item.path().getFileName().toString().toLowerCase(Locale.ROOT).contains(query));
            });

            HBox pathBar = new HBox(6, paneTitle, pathField, up, browse, reload, filterField);
            pathBar.setAlignment(Pos.CENTER_LEFT);
            pathBar.setPadding(new Insets(8));
            HBox.setHgrow(pathField, Priority.ALWAYS);
            setTop(pathBar);

            // General-purpose function area: intentionally empty until a function
            // is selected from the function selector at the bottom of the window.
            functionPanel.setAlignment(Pos.CENTER_LEFT);
            functionPanel.setPadding(new Insets(6, 8, 6, 8));
            functionPanel.setVisible(false);
            functionPanel.setManaged(false);

            TableColumn<FileEntry, String> name = new TableColumn<>("Name");
            name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().displayName()));
            name.setPrefWidth(350);
            TableColumn<FileEntry, String> size = new TableColumn<>("Size");
            size.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                    c.getValue().directory() ? "<DIR>" : humanSize(c.getValue().size())));
            size.setPrefWidth(100);
            TableColumn<FileEntry, String> modified = new TableColumn<>("Modified");
            modified.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().modified()));
            modified.setPrefWidth(145);

            table.getColumns().addAll(name, size, modified);
            table.setItems(filteredEntries);
            table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            table.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
            table.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
                if (e.getCode() == KeyCode.SPACE) {
                    toggleMarkedFocused();
                    e.consume();
                }
            });
            table.setRowFactory(tv -> {
                TableRow<FileEntry> row = new TableRow<>() {
                    @Override protected void updateItem(FileEntry item, boolean empty) {
                        super.updateItem(item, empty);
                        if (empty || item == null) {
                            setStyle("");
                        } else if (markedPaths.contains(item.path()) && !isSelected()) {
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
                        boolean marked = markedPaths.contains(row.getItem().path());
                        row.setStyle(marked && !isSelected
                                ? "-fx-text-background-color: #c00000;"
                                : "-fx-text-background-color: #111111;");
                    }
                });
                row.setOnMouseClicked(e -> {
                    activate();
                    if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !row.isEmpty())
                        open(row.getItem().path());
                });
                ContextMenu menu = new ContextMenu();
                MenuItem open = new MenuItem("Open");
                open.setOnAction(e -> openSelected());
                MenuItem rename = new MenuItem("Rename");
                rename.setOnAction(e -> renameSelected());
                MenuItem properties = new MenuItem("Properties");
                properties.setOnAction(e -> showProperties());
                MenuItem hidden = new MenuItem("Toggle hidden files");
                hidden.setOnAction(e -> { showHidden = !showHidden; refresh(); });
                menu.getItems().addAll(open, rename, properties, new SeparatorMenuItem(), hidden);
                row.setContextMenu(menu);
                return row;
            });
            VBox centerContent = new VBox(0, functionPanel, table);
            VBox.setVgrow(table, Priority.ALWAYS);
            setCenter(centerContent);
            pathField.setOnAction(e -> navigate(Path.of(pathField.getText())));
            setOnMousePressed(e -> activate());
            refresh();
        }

        void showFunctionPanel(String function) {
            functionPanel.getChildren().clear();
            if (function == null || function.isBlank() || "Keine".equals(function)) {
                functionPanel.setVisible(false);
                functionPanel.setManaged(false);
                return;
            }
            functionPanel.setVisible(true);
            functionPanel.setManaged(true);
            if ("FTP / SFTP".equals(function)) {
                Label title = new Label("FTP / FTPS / SFTP");
                Button open = new Button("Verbindung verwalten…");
                open.setOnAction(e -> openRemoteBrowser(getScene().getWindow() instanceof Stage
                        ? (Stage) getScene().getWindow() : null));
                functionPanel.getChildren().addAll(title, open);
            }
        }

        void activate() { activePane = this; setStatus("Active: " + currentDirectory); }
        void focusList() { table.requestFocus(); }

        void refresh() {
            entries.clear();
            try (var stream = Files.list(currentDirectory)) {
                List<Path> paths = stream
                        .filter(p -> showHidden || !p.getFileName().toString().startsWith("."))
                        .sorted(Comparator.comparing((Path p) -> !Files.isDirectory(p))
                                .thenComparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                        .toList();
                for (Path path : paths) {
                    try {
                        boolean directory = Files.isDirectory(path);
                        entries.add(new FileEntry(path, directory, directory ? 0 : Files.size(path),
                                dateFormat.format(Files.getLastModifiedTime(path).toInstant())));
                    } catch (IOException ignored) { }
                }
                pathField.setText(currentDirectory.toString());
            } catch (IOException ex) { error("Cannot read directory", ex); }
        }

        void navigate(Path path) {
            Path normalized = path.toAbsolutePath().normalize();
            if (!Files.isDirectory(normalized)) { info("Directory does not exist: " + normalized); return; }
            currentDirectory = normalized;
            markedPaths.clear();
            refresh();
            activate();
        }

        void open(Path path) {
            if (Files.isDirectory(path)) navigate(path);
            else {
                try { java.awt.Desktop.getDesktop().open(path.toFile()); }
                catch (Exception ex) { error("Cannot open file", ex); }
            }
        }

        void openSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) open(selected.path());
        }

        void goParent() {
            Path parent = currentDirectory.getParent();
            if (parent != null) navigate(parent);
        }

        void chooseDirectory() {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose directory");
            chooser.setInitialDirectory(currentDirectory.toFile());
            var selected = chooser.showDialog(getScene().getWindow());
            if (selected != null) navigate(selected.toPath());
        }

        private void toggleMarkedFocused() {
            FileEntry focused = table.getFocusModel().getFocusedItem();
            if (focused == null) focused = table.getSelectionModel().getSelectedItem();
            if (focused == null) return;
            Path path = focused.path();
            if (!markedPaths.add(path)) markedPaths.remove(path);
            table.refresh();
            setStatus(markedPaths.size() + " marked item(s) — " + path.getFileName());
        }

        List<Path> selectedPaths() {
            if (!markedPaths.isEmpty()) {
                return entries.stream().map(FileEntry::path)
                        .filter(markedPaths::contains).collect(Collectors.toList());
            }
            FileEntry focused = table.getFocusModel().getFocusedItem();
            if (focused == null) focused = table.getSelectionModel().getSelectedItem();
            return focused == null ? List.of() : List.of(focused.path());
        }

        void renameSelected() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) return;
            TextInputDialog dialog = new TextInputDialog(selected.path().getFileName().toString());
            dialog.setHeaderText("Rename item");
            dialog.setContentText("New name:");
            dialog.showAndWait().ifPresent(name -> {
                if (name.isBlank()) return;
                try {
                    Files.move(selected.path(), currentDirectory.resolve(name.trim()));
                    refresh();
                } catch (IOException ex) { error("Rename failed", ex); }
            });
        }

        void showProperties() {
            FileEntry selected = table.getSelectionModel().getSelectedItem();
            if (selected == null) return;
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

    private record FileEntry(Path path, boolean directory, long size, String modified) {
        String displayName() { return (directory ? "▸  " : "    ") + path.getFileName(); }
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB", "PB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    public static void main(String[] args) { launch(args); }
}
