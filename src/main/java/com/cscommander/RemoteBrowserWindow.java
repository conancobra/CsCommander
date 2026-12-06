package com.cscommander;

import com.cscommander.net.RemoteConnectionService;
import com.cscommander.net.RemoteConnectionService.ConnectionSettings;
import com.cscommander.net.RemoteConnectionService.Protocol;
import com.cscommander.net.RemoteConnectionService.RemoteEntry;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Separate remote browser window for FTP, explicit FTPS and SFTP. */
public final class RemoteBrowserWindow {
    private RemoteConnectionService connection;
    private final Stage stage = new Stage();
    private final TableView<RemoteEntry> table = new TableView<>();
    private final TextField path = new TextField("/");
    private final Label status = new Label("Not connected");
    private final Button connectButton = new Button("Connect…");
    private final Button disconnectButton = new Button("Disconnect");
    private final DateTimeFormatter dateFormat =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    public RemoteBrowserWindow(Window owner) {
        stage.initOwner(owner);
        stage.initModality(Modality.NONE);
        stage.setTitle("CsCommander — FTP / FTPS / SFTP");
        stage.setMinWidth(760);
        stage.setMinHeight(480);

        TableColumn<RemoteEntry, String> name = new TableColumn<>("Name");
        name.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyStringWrapper(
                (c.getValue().directory() ? "▸  " : "    ") + c.getValue().name()));
        name.setPrefWidth(390);
        TableColumn<RemoteEntry, String> size = new TableColumn<>("Size");
        size.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyStringWrapper(
                c.getValue().directory() ? "<DIR>" : humanSize(c.getValue().size())));
        size.setPrefWidth(110);
        TableColumn<RemoteEntry, String> modified = new TableColumn<>("Modified");
        modified.setCellValueFactory(c -> new javafx.beans.property.ReadOnlyStringWrapper(
                c.getValue().modifiedMillis() <= 0 ? "—" :
                        dateFormat.format(Instant.ofEpochMilli(c.getValue().modifiedMillis()))));
        modified.setPrefWidth(155);
        table.getColumns().addAll(name, size, modified);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setRowFactory(tv -> {
            TableRow<RemoteEntry> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty() && row.getItem().directory()) {
                    path.setText(row.getItem().path());
                    loadDirectory();
                }
            });
            return row;
        });

        Button go = new Button("Go");
        go.setOnAction(e -> loadDirectory());
        path.setOnAction(e -> loadDirectory());
        HBox pathBar = new HBox(8, new Label("Remote path:"), path, go);
        HBox.setHgrow(path, Priority.ALWAYS);

        connectButton.setOnAction(e -> showConnectDialog());
        disconnectButton.setOnAction(e -> disconnect());
        Button parent = new Button("↑ Parent");
        parent.setOnAction(e -> {
            String current = path.getText();
            if (current != null && !current.equals("/")) {
                int end = current.endsWith("/") ? current.length() - 1 : current.length();
                int slash = current.lastIndexOf('/', end - 1);
                path.setText(slash <= 0 ? "/" : current.substring(0, slash));
                loadDirectory();
            }
        });
        Button upload = new Button("Upload…");
        upload.setOnAction(e -> upload());
        Button download = new Button("Download…");
        download.setOnAction(e -> download());
        Button mkdir = new Button("New folder");
        mkdir.setOnAction(e -> createFolder());
        Button rename = new Button("Rename");
        rename.setOnAction(e -> renameSelected());
        Button delete = new Button("Delete");
        delete.setOnAction(e -> deleteSelected());
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> loadDirectory());

        HBox toolbar = new HBox(8, connectButton, disconnectButton, new Separator(),
                parent, refresh, upload, download, mkdir, rename, delete);
        toolbar.setPadding(new Insets(10));
        VBox root = new VBox(8, toolbar, pathBar, table, status);
        root.setPadding(new Insets(10));
        VBox.setVgrow(table, Priority.ALWAYS);
        stage.setScene(new Scene(root, 920, 600));
        stage.setOnCloseRequest(e -> { e.consume(); disconnect(); stage.hide(); });
        updateButtons();
    }

    public void show() { stage.show(); stage.toFront(); }

    private void showConnectDialog() {
        Dialog<ConnectionSettings> dialog = new Dialog<>();
        dialog.initOwner(stage);
        dialog.setTitle("Remote connection");
        dialog.setHeaderText("Connect to FTP, FTPS or SFTP server");

        ComboBox<Protocol> protocol = new ComboBox<>(FXCollections.observableArrayList(Protocol.values()));
        protocol.setValue(Protocol.FTP);
        TextField host = new TextField();
        TextField port = new TextField("21");
        TextField username = new TextField();
        PasswordField password = new PasswordField();
        TextField initial = new TextField("/");
        protocol.valueProperty().addListener((obs, oldValue, value) ->
                port.setText(value == Protocol.SFTP ? "22" : "21"));

        GridPane grid = new GridPane();
        grid.setHgap(10); grid.setVgap(9); grid.setPadding(new Insets(12));
        int row = 0;
        grid.addRow(row++, new Label("Protocol:"), protocol);
        grid.addRow(row++, new Label("Server:"), host);
        grid.addRow(row++, new Label("Port:"), port);
        grid.addRow(row++, new Label("Username:"), username);
        grid.addRow(row++, new Label("Password:"), password);
        grid.addRow(row++, new Label("Initial directory:"), initial);
        Label hint = new Label("SFTP verifies the server key using ~/.ssh/known_hosts. Credentials are not saved.");
        hint.setWrapText(true);
        grid.add(hint, 0, row, 2, 1);
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(button -> {
            if (button != ButtonType.OK) return null;
            try {
                return new ConnectionSettings(protocol.getValue(), host.getText().trim(),
                        Integer.parseInt(port.getText().trim()), username.getText().trim(),
                        password.getText(), initial.getText().trim());
            } catch (RuntimeException ex) {
                showError("Invalid connection settings", ex);
                return null;
            }
        });
        Optional<ConnectionSettings> result = dialog.showAndWait();
        result.ifPresent(this::connect);
    }

    private void connect(ConnectionSettings settings) {
        setBusy(true, "Connecting to " + settings.host() + "…");
        Task<RemoteConnectionService> task = new Task<>() {
            @Override protected RemoteConnectionService call() throws Exception {
                return new RemoteConnectionService(settings);
            }
        };
        task.setOnSucceeded(e -> {
            closeConnection();
            connection = task.getValue();
            path.setText(connection.currentDirectory());
            setBusy(false, "Connected: " + settings.protocol() + " — " + settings.host());
            loadDirectory();
        });
        task.setOnFailed(e -> {
            setBusy(false, "Connection failed");
            showError("Connection failed", task.getException());
        });
        Thread thread = new Thread(task, "remote-connect");
        thread.setDaemon(true); thread.start();
    }

    private void loadDirectory() {
        if (connection == null) return;
        String requested = path.getText();
        setBusy(true, "Reading " + requested + "…");
        Task<List<RemoteEntry>> task = new Task<>() {
            @Override protected List<RemoteEntry> call() throws Exception {
                return connection.list(requested);
            }
        };
        task.setOnSucceeded(e -> {
            table.getItems().setAll(task.getValue());
            path.setText(connection.currentDirectory());
            setBusy(false, task.getValue().size() + " item(s)");
        });
        task.setOnFailed(e -> {
            setBusy(false, "Could not read remote directory");
            showError("Directory listing failed", task.getException());
        });
        runTask(task, "remote-list");
    }

    private void upload() {
        if (connection == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose local file to upload");
        var selected = chooser.showOpenDialog(stage);
        if (selected == null) return;
        String remote = join(path.getText(), selected.getName());
        runIoTask("Uploading " + selected.getName() + "…", () -> {
            connection.upload(selected.toPath(), remote);
            return null;
        }, "Uploaded " + selected.getName(), this::loadDirectory);
    }

    private void download() {
        RemoteEntry selected = table.getSelectionModel().getSelectedItem();
        if (connection == null || selected == null || selected.directory()) return;
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose download destination");
        var destination = chooser.showDialog(stage);
        if (destination == null) return;
        Path local = Path.of(destination.getAbsolutePath()).resolve(selected.name());
        if (Files.exists(local)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Overwrite " + local.getFileName() + "?", ButtonType.YES, ButtonType.NO);
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }
        runIoTask("Downloading " + selected.name() + "…", () -> {
            connection.download(selected.path(), local);
            return null;
        }, "Downloaded to " + local, null);
    }

    private void createFolder() {
        if (connection == null) return;
        TextInputDialog dialog = new TextInputDialog("New folder");
        dialog.setHeaderText("Create remote folder in " + path.getText());
        dialog.setContentText("Folder name:");
        dialog.showAndWait().ifPresent(name -> {
            if (name.isBlank() || name.contains("/") || name.contains("\\\\")) return;
            runIoTask("Creating folder…", () -> {
                connection.createDirectory(name.trim());
                return null;
            }, "Folder created", this::loadDirectory);
        });
    }

    private void renameSelected() {
        RemoteEntry selected = table.getSelectionModel().getSelectedItem();
        if (connection == null || selected == null) return;
        TextInputDialog dialog = new TextInputDialog(selected.name());
        dialog.setHeaderText("Rename remote item");
        dialog.setContentText("New name:");
        dialog.showAndWait().ifPresent(name -> {
            if (name.isBlank() || name.contains("/") || name.contains("\\\\")) return;
            runIoTask("Renaming " + selected.name() + "…", () -> {
                connection.rename(selected, name.trim());
                return null;
            }, "Renamed to " + name.trim(), this::loadDirectory);
        });
    }

    private void deleteSelected() {
        RemoteEntry selected = table.getSelectionModel().getSelectedItem();
        if (connection == null || selected == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete remote " + (selected.directory() ? "folder" : "file") + " '" +
                        selected.name() + "'? Folders must be empty.", ButtonType.YES, ButtonType.NO);
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        runIoTask("Deleting " + selected.name() + "…", () -> {
            connection.delete(selected);
            return null;
        }, "Deleted " + selected.name(), this::loadDirectory);
    }

    @FunctionalInterface private interface IoAction { Void run() throws Exception; }

    private void runIoTask(String message, IoAction action, String success, Runnable after) {
        setBusy(true, message);
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception { return action.run(); }
        };
        task.setOnSucceeded(e -> {
            setBusy(false, success);
            if (after != null) after.run();
        });
        task.setOnFailed(e -> {
            setBusy(false, "Operation failed");
            showError("Remote operation failed", task.getException());
        });
        runTask(task, "remote-operation");
    }

    private void runTask(Task<?> task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true); thread.start();
    }

    private void disconnect() {
        closeConnection();
        table.getItems().clear();
        path.setText("/");
        setBusy(false, "Not connected");
    }

    private void closeConnection() {
        if (connection != null) {
            connection.close();
            connection = null;
        }
        updateButtons();
    }

    private void setBusy(boolean busy, String message) {
        status.setText(message);
        connectButton.setDisable(busy);
        updateButtons();
    }

    private void updateButtons() {
        boolean connected = connection != null;
        disconnectButton.setDisable(!connected);
    }

    private void showError(String title, Throwable error) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    error == null ? "Unknown error" : String.valueOf(error.getMessage()), ButtonType.OK);
            alert.setTitle(title); alert.setHeaderText(title); alert.showAndWait();
        });
    }

    private static String join(String parent, String name) {
        if (parent == null || parent.isBlank() || parent.equals("/")) return "/" + name;
        return parent.endsWith("/") ? parent + name : parent + "/" + name;
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes; int unit = -1;
        do { value /= 1024; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }
}
