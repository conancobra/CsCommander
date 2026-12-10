package com.cscommander;

import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.embed.swing.SwingNode;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.util.Duration;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.BorderLayout;
import java.awt.Dimension;
import javax.swing.JPanel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/** Displays common local media files inside the opposite file pane. */
final class MediaPreview extends BorderPane implements AutoCloseable {
    private static final Set<String> IMAGE_TYPES = Set.of("png", "jpg", "jpeg", "gif", "bmp");
    private static final Set<String> VIDEO_TYPES = Set.of(
            "mp4", "m4v", "mov", "fxm", "flv", "mpg", "mpeg", "avi", "wmv", "asf");
    private static final Set<String> VLC_VIDEO_TYPES = Set.of("mpg", "mpeg", "avi", "wmv", "asf", "mov");
    private static final Set<String> AUDIO_TYPES = Set.of("mp3", "m4a", "aac", "wav", "aif", "aiff");
    private static final Set<String> TEXT_TYPES = Set.of("txt", "bat");
    private static final int MAX_TEXT_BYTES = 2 * 1024 * 1024;

    private final Path file;
    private final Runnable closeAction;
    private final StackPane display = new StackPane();
    private final Label pageLabel = new Label();
    private PDDocument pdfDocument;
    private Task<RenderedPdf> pdfTask;
    private MediaPlayer mediaPlayer;
    private LibVlcPlayer vlcMediaPlayer;
    private boolean closed;
    private int currentPage;

    static boolean supports(Path file) {
        String extension = extension(file);
        return extension.equals("pdf") || IMAGE_TYPES.contains(extension)
                || VIDEO_TYPES.contains(extension) || AUDIO_TYPES.contains(extension)
                || isTextFile(file);
    }

    /** Returns true when the file can be shown (and edited) as plain text. */
    static boolean isTextFile(Path file) {
        return TEXT_TYPES.contains(extension(file)) || isLikelyTextFile(file);
    }

    private static boolean isLikelyTextFile(Path file) {
        try (InputStream input = Files.newInputStream(file)) {
            byte[] sample = input.readNBytes(8192);
            if (sample.length == 0) return true;

            // UTF-16 files commonly contain zero bytes, but their byte-order
            // marks identify them safely as text.
            boolean utf16Bom = sample.length >= 2
                    && (((sample[0] & 0xff) == 0xff && (sample[1] & 0xff) == 0xfe)
                    || ((sample[0] & 0xff) == 0xfe && (sample[1] & 0xff) == 0xff));
            if (utf16Bom) return true;

            int controlBytes = 0;
            for (byte value : sample) {
                int current = value & 0xff;
                if (current == 0) return false;
                if (current < 0x20 && current != '\t' && current != '\n'
                        && current != '\r' && current != '\f') controlBytes++;
            }
            return controlBytes * 100 <= sample.length;
        } catch (IOException | SecurityException ignored) {
            return false;
        }
    }

    MediaPreview(Path file, Runnable closeAction) {
        this.file = file;
        this.closeAction = closeAction;
        getStyleClass().add("media-preview");
        setTop(buildHeader());
        setCenter(display);
        display.getStyleClass().add("media-preview-display");
        display.setPadding(new Insets(12));

        switch (extension(file)) {
            case "pdf" -> showPdf();
            case "png", "jpg", "jpeg", "gif", "bmp" -> showImage();
            case "txt", "bat" -> showText();
            case "mp3", "m4a", "aac", "wav", "aif", "aiff" -> showAudio();
            case "mp4", "m4v", "mov", "fxm", "flv", "mpg", "mpeg", "avi", "wmv", "asf" -> showVideo();
            default -> {
                if (isLikelyTextFile(file)) showText();
                else showUnsupported();
            }
        }
    }

    private void showUnsupported() {
        Label message = new Label("No internal preview is available for this file type.\n"
                + file.getFileName());
        message.setWrapText(true);
        message.getStyleClass().add("media-preview-message");
        display.getChildren().setAll(message);
    }

    private HBox buildHeader() {
        Label title = new Label(file.getFileName().toString());
        title.getStyleClass().add("media-preview-title");
        Label kind = new Label(extension(file).toUpperCase(Locale.ROOT));
        kind.getStyleClass().add("media-preview-kind");
        Button fileList = new Button("Show file list");
        fileList.setOnAction(event -> closeAction.run());
        HBox header = new HBox(10, kind, title, fileList);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(8, 10, 8, 10));
        HBox.setHgrow(title, javafx.scene.layout.Priority.ALWAYS);
        header.getStyleClass().add("media-preview-toolbar");
        return header;
    }

    private void showImage() {
        Image image = new Image(file.toUri().toString(), true);
        ImageView imageView = new ImageView(image);
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        display.getChildren().setAll(imageView);
        Runnable resizeImage = () -> fitImageInsideDisplay(image, imageView);
        display.widthProperty().addListener((observable, oldValue, newValue) -> resizeImage.run());
        display.heightProperty().addListener((observable, oldValue, newValue) -> resizeImage.run());
        image.widthProperty().addListener((observable, oldValue, newValue) -> resizeImage.run());
        image.heightProperty().addListener((observable, oldValue, newValue) -> resizeImage.run());
        image.exceptionProperty().addListener((observable, oldValue, exception) -> {
            if (exception != null && !closed) showError("The image could not be loaded.", exception);
        });
        image.progressProperty().addListener((observable, oldValue, progress) -> {
            resizeImage.run();
            if (progress.doubleValue() >= 1 && image.isError() && !closed) {
                showError("The image format is not supported.", image.getException());
            }
        });
    }

    private void fitImageInsideDisplay(Image image, ImageView imageView) {
        double imageWidth = image.getWidth();
        double imageHeight = image.getHeight();
        double availableWidth = display.getWidth() - 24;
        double availableHeight = display.getHeight() - 24;
        if (imageWidth <= 0 || imageHeight <= 0 || availableWidth <= 0 || availableHeight <= 0) return;

        // Shrink large images to fit, but never enlarge small images. Keeping
        // the scale capped at 1 avoids the unexpectedly magnified preview.
        double scale = Math.min(1, Math.min(availableWidth / imageWidth, availableHeight / imageHeight));
        imageView.setFitWidth(imageWidth * scale);
        imageView.setFitHeight(imageHeight * scale);
    }

    private void showText() {
        TextArea text = new TextArea();
        text.setEditable(false);
        text.setWrapText(false);
        text.getStyleClass().add("media-preview-text");
        if (extension(file).equals("bat")) text.setStyle("-fx-font-family: monospace;");
        display.getChildren().setAll(text);
        text.setPromptText("Loading file…");

        Task<String> task = new Task<>() {
            @Override protected String call() throws Exception {
                byte[] bytes;
                try (InputStream input = Files.newInputStream(file)) {
                    bytes = input.readNBytes(MAX_TEXT_BYTES + 1);
                }
                boolean truncated = bytes.length > MAX_TEXT_BYTES;
                int length = Math.min(bytes.length, MAX_TEXT_BYTES);
                String contents = decodeText(bytes, length, extension(file).equals("bat"));
                return truncated ? contents + System.lineSeparator()
                        + "\n[Content truncated: preview limited to 2 MB.]" : contents;
            }
        };
        task.setOnSucceeded(event -> {
            if (!closed) text.setText(task.getValue());
        });
        task.setOnFailed(event -> {
            if (!closed) showError("The text file could not be read.", task.getException());
        });
        Thread worker = new Thread(task, "text-preview-load");
        worker.setDaemon(true);
        worker.start();
    }

    private static String decodeText(byte[] bytes, int length, boolean batchFile)
            throws CharacterCodingException {
        Charset charset;
        int offset = 0;
        if (length >= 3 && (bytes[0] & 0xff) == 0xef && (bytes[1] & 0xff) == 0xbb
                && (bytes[2] & 0xff) == 0xbf) {
            charset = StandardCharsets.UTF_8;
            offset = 3;
        } else if (length >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
            charset = StandardCharsets.UTF_16LE;
            offset = 2;
        } else if (length >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
            charset = StandardCharsets.UTF_16BE;
            offset = 2;
        } else if (batchFile) {
            charset = Charset.forName("windows-1252");
        } else {
            try {
                return StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(java.nio.ByteBuffer.wrap(bytes, 0, length)).toString();
            } catch (CharacterCodingException ignored) {
                charset = Charset.forName("windows-1252");
            }
        }
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
                .decode(java.nio.ByteBuffer.wrap(bytes, offset, Math.max(0, length - offset))).toString();
    }

    private void showPdf() {
        ImageView pageImage = new ImageView();
        pageImage.setPreserveRatio(true);
        ScrollPane scroll = new ScrollPane(pageImage);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.viewportBoundsProperty().addListener((observable, oldBounds, bounds) ->
                pageImage.setFitWidth(Math.max(100, bounds.getWidth() - 12)));
        display.getChildren().setAll(scroll);

        Button previous = new Button("‹ Previous");
        Button next = new Button("Next ›");
        previous.setDisable(true);
        next.setDisable(true);
        previous.setOnAction(event -> renderPdfPage(currentPage - 1, pageImage, previous, next));
        next.setOnAction(event -> renderPdfPage(currentPage + 1, pageImage, previous, next));
        HBox controls = new HBox(8, previous, pageLabel, next);
        controls.setAlignment(Pos.CENTER);
        controls.setPadding(new Insets(8));
        controls.getStyleClass().add("media-preview-controls");
        setBottom(controls);
        renderPdfPage(0, pageImage, previous, next);
    }

    private void renderPdfPage(int page, ImageView pageImage, Button previous, Button next) {
        if (closed || (pdfDocument != null && (page < 0 || page >= pdfDocument.getNumberOfPages()))) return;
        previous.setDisable(true);
        next.setDisable(true);
        pageLabel.setText(pdfDocument == null ? "Loading PDF…" : "Loading page…");

        PDDocument existingDocument = pdfDocument;
        Task<RenderedPdf> task = new Task<>() {
            @Override protected RenderedPdf call() throws Exception {
                PDDocument document = existingDocument;
                boolean openedHere = document == null;
                try {
                    if (document == null) document = Loader.loadPDF(file.toFile());
                    if (page < 0 || page >= document.getNumberOfPages()) {
                        throw new IOException("The requested PDF page does not exist.");
                    }
                    var rendered = new PDFRenderer(document).renderImageWithDPI(page, 120);
                    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                        ImageIO.write(rendered, "png", bytes);
                        Image image = new Image(new ByteArrayInputStream(bytes.toByteArray()));
                        return new RenderedPdf(document, image, document.getNumberOfPages(), page);
                    }
                } catch (Exception exception) {
                    if (openedHere && document != null) document.close();
                    throw exception;
                }
            }
        };
        pdfTask = task;
        task.setOnSucceeded(event -> {
            RenderedPdf rendered = task.getValue();
            if (closed) {
                closePdfDocument(rendered.document());
                return;
            }
            pdfDocument = rendered.document();
            currentPage = rendered.page();
            pageImage.setImage(rendered.image());
            pageLabel.setText("Page " + (currentPage + 1) + " / " + rendered.pageCount());
            previous.setDisable(currentPage == 0);
            next.setDisable(currentPage + 1 >= rendered.pageCount());
        });
        task.setOnFailed(event -> {
            if (closed) {
                closePdfDocument(existingDocument);
                return;
            }
            previous.setDisable(false);
            next.setDisable(false);
            showError("The PDF file could not be displayed.", task.getException());
        });
        task.setOnCancelled(event -> closePdfDocument(existingDocument));
        Thread worker = new Thread(task, "pdf-preview-render");
        worker.setDaemon(true);
        worker.start();
    }

    private void showVideo() {
        // Prefer VLC on Windows for types it supports (mpg, mpeg, avi, wmv, asf, mov)
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") && VLC_VIDEO_TYPES.contains(extension(file))) {
            if (LibVlcPlayer.isAvailable()) {
                showVlcVideo();
                return;
            } else {
                showError("VLC media support is missing. Install it with the online installer.",
                        new RuntimeException("VLC not available"));
                return;
            }
        }

        // Fall back to JavaFX MediaPlayer for other types or if VLC not available
        try {
            Media media = new Media(file.toUri().toString());
            mediaPlayer = new MediaPlayer(media);
            MediaView mediaView = new MediaView(mediaPlayer);
            mediaView.setPreserveRatio(true);
            mediaView.fitWidthProperty().bind(display.widthProperty().subtract(24));
            mediaView.fitHeightProperty().bind(display.heightProperty().subtract(24));
            display.getChildren().setAll(mediaView);
            showPlaybackControls("The video format or codec is not supported.");
            return;
        } catch (RuntimeException e) {
            showError("The video could not be opened.",
                    new RuntimeException("No suitable media player available.", e));
        }
    }

    private void showVlcVideo() {
        Canvas videoSurface = new Canvas();
        videoSurface.setBackground(Color.BLACK);
        // AWT Canvas defaults to a 0x0 preferred size. When wrapped in a
        // SwingNode, that can leave JavaFX with no measurable video area, so
        // libVLC has a valid HWND but nowhere visible to render the frames.
        videoSurface.setMinimumSize(new Dimension(320, 180));
        videoSurface.setPreferredSize(new Dimension(640, 360));
        SwingNode surfaceNode = new SwingNode();
        SwingUtilities.invokeLater(() -> {
            JPanel videoPanel = new JPanel(new BorderLayout());
            videoPanel.setBackground(Color.BLACK);
            videoPanel.setMinimumSize(new Dimension(320, 180));
            videoPanel.setPreferredSize(new Dimension(640, 360));
            videoPanel.add(videoSurface, BorderLayout.CENTER);
            surfaceNode.setContent(videoPanel);
        });
        display.getChildren().setAll(surfaceNode);

        Label status = new Label(LibVlcPlayer.isAvailable()
                ? "Video ready. Press Play to start playback in this pane."
                : "VLC media support is missing. Install it with the online installer.");
        status.setWrapText(true);
        status.getStyleClass().add("media-preview-message");

        Button playPause = new Button("▶ Play");
        playPause.setDisable(!LibVlcPlayer.isAvailable());
        Button stop = new Button("■ Stop");
        stop.setDisable(true);
        stop.setOnAction(event -> {
            if (vlcMediaPlayer != null) vlcMediaPlayer.stop();
            playPause.setText("▶ Play");
            stop.setDisable(true);
        });
        playPause.setOnAction(event -> {
            if (vlcMediaPlayer != null) {
                if (vlcMediaPlayer.isPlaying()) {
                    vlcMediaPlayer.pause();
                    playPause.setText("▶ Play");
                } else {
                    vlcMediaPlayer.play();
                    playPause.setText("Ⅱ Pause");
                    stop.setDisable(false);
                }
                return;
            }
            playPause.setDisable(true);
            status.setText("Starting VLC player…");
            Task<LibVlcPlayer> task = new Task<>() {
                @Override protected LibVlcPlayer call() throws Exception {
                    return LibVlcPlayer.create(file, videoSurface);
                }
            };
            task.setOnSucceeded(done -> {
                if (closed) {
                    task.getValue().close();
                    return;
                }
                vlcMediaPlayer = task.getValue();
                if (vlcMediaPlayer.play()) {
                    status.setText("Playback is running in the opposite pane.");
                    playPause.setText("Ⅱ Pause");
                    stop.setDisable(false);
                } else {
                    showError("libVLC could not start video playback.", null);
                }
                playPause.setDisable(false);
            });
            task.setOnFailed(failed -> {
                if (!closed) {
                    status.setText("Internal video playback could not be started.");
                    showError("VLC media support could not be loaded.", task.getException());
                    playPause.setDisable(false);
                }
            });
            Thread worker = new Thread(task, "vlc-video-preview");
            worker.setDaemon(true);
            worker.start();
        });

        HBox controls = new HBox(10, playPause, stop, status);
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(8));
        controls.getStyleClass().add("media-preview-controls");
        setBottom(controls);
    }

    private void showAudio() {
        Label audio = new Label("♫  Audio ready");
        audio.getStyleClass().add("media-preview-audio");
        display.getChildren().setAll(audio);
        try {
            mediaPlayer = new MediaPlayer(new Media(file.toUri().toString()));
            showPlaybackControls("The audio format or codec is not supported.");
        } catch (RuntimeException exception) {
            showError("The audio file could not be opened.", exception);
        }
    }

    private void showPlaybackControls(String unsupportedMessage) {
        Button playPause = new Button("▶ Play");
        playPause.setDisable(true);

        // ALT+W shortcut label (always visible next to button)
        Label shortcutLabel = new Label("(ALT+W)");
        shortcutLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 0.8em;");

        Label time = new Label("--:-- / --:--");

        // Play/pause action (mouse button)
        playPause.setOnAction(event -> {
            if (mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                mediaPlayer.pause();
                playPause.setText("▶ Play");
            } else {
                mediaPlayer.play();
                playPause.setText("Ⅱ Pause");
            }
        });
        mediaPlayer.setOnReady(() -> {
            time.setText(formatTime(Duration.ZERO) + " / " + formatTime(mediaPlayer.getTotalDuration()));
            playPause.setDisable(false);
            mediaPlayer.play();
            playPause.setText("Ⅱ Pause");
        });
        mediaPlayer.currentTimeProperty().addListener((observable, oldTime, newTime) ->
                time.setText(formatTime(newTime) + " / " + formatTime(mediaPlayer.getTotalDuration())));
        mediaPlayer.setOnEndOfMedia(() -> playPause.setText("▶ Play"));
        mediaPlayer.setOnError(() -> {
            if (!closed) showError(unsupportedMessage, mediaPlayer.getError());
        });

        HBox controls = new HBox(10, playPause, shortcutLabel, time);
        controls.setAlignment(Pos.CENTER);
        controls.setPadding(new Insets(8));
        controls.getStyleClass().add("media-preview-controls");
        setBottom(controls);
    }

    /** Toggles media playback (play/pause). */
    public void togglePlay() {
        if (mediaPlayer != null) {
            if (mediaPlayer.getStatus() == MediaPlayer.Status.PLAYING) {
                mediaPlayer.pause();
            } else {
                mediaPlayer.play();
            }
        }
        if (vlcMediaPlayer != null) {
            if (vlcMediaPlayer.isPlaying()) {
                vlcMediaPlayer.pause();
            } else {
                vlcMediaPlayer.play();
            }
        }
    }

    private static String formatTime(Duration duration) {
        if (duration == null || duration.isUnknown() || duration.isIndefinite()) return "--:--";
        long seconds = Math.max(0, (long) duration.toSeconds());
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private void showError(String message, Throwable cause) {
        Label error = new Label(message + (cause == null || cause.getMessage() == null
                ? "" : "\n" + cause.getMessage()));
        error.setWrapText(true);
        error.getStyleClass().add("media-preview-error");
        display.getChildren().setAll(error);
    }

    private void closePdfDocument(PDDocument document) {
        if (document == null) return;
        try { document.close(); }
        catch (IOException ignored) { }
    }

    @Override public void close() {
        closed = true;
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.dispose();
            mediaPlayer = null;
        }
        if (vlcMediaPlayer != null) {
            vlcMediaPlayer.close();
            vlcMediaPlayer = null;
        }
        if (pdfTask == null || pdfTask.isDone()) closePdfDocument(pdfDocument);
        pdfDocument = null;
    }

    private record RenderedPdf(PDDocument document, Image image, int pageCount, int page) { }
}
