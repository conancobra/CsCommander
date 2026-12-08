package com.cscommander;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

import javax.swing.Icon;
import javax.swing.filechooser.FileSystemView;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Supplies cached, file-type specific icons for the directory listings.
 *
 * <p>Local files use the icon the operating system provides (the same icon
 * Explorer shows for the file type). Remote FTP/SFTP and archive entries do
 * not exist on disk, so they fall back to the generic folder/document icon.</p>
 */
final class FileIcons {
    private static final int ICON_SIZE = 16;
    private static final String FOLDER_KEY = "\u0000folder";
    private static final String DEFAULT_KEY = "\u0000default";
    private static final FileSystemView FILE_SYSTEM_VIEW = FileSystemView.getFileSystemView();
    private static final Map<String, Image> CACHE = new ConcurrentHashMap<>();

    private FileIcons() {
    }

    /** Returns an icon for one row of the file list. */
    static Image forEntry(Path path, boolean directory, String name) {
        if (directory) return folder();
        if (path != null) {
            String extension = extension(name);
            return CACHE.computeIfAbsent("file:" + extension,
                    key -> systemIcon(path.toFile()));
        }
        return genericFile();
    }

    private static Image folder() {
        return CACHE.computeIfAbsent(FOLDER_KEY, key -> {
            File directory = Path.of(System.getProperty("user.home", ".")).toFile();
            return systemIcon(directory);
        });
    }

    private static Image genericFile() {
        return CACHE.computeIfAbsent(DEFAULT_KEY, key -> {
            Path placeholder = null;
            try {
                placeholder = Files.createTempFile("cscommander-icon", ".dat");
                return systemIcon(placeholder.toFile());
            } catch (IOException | RuntimeException ex) {
                return null;
            } finally {
                if (placeholder != null) {
                    try {
                        Files.deleteIfExists(placeholder);
                    } catch (IOException ignored) {
                    }
                }
            }
        });
    }

    private static Image systemIcon(File file) {
        try {
            return render(FILE_SYSTEM_VIEW.getSystemIcon(file, ICON_SIZE, ICON_SIZE));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Image render(Icon icon) {
        if (icon == null) return null;
        int width = Math.max(1, icon.getIconWidth());
        int height = Math.max(1, icon.getIconHeight());
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            icon.paintIcon(null, graphics, 0, 0);
        } finally {
            graphics.dispose();
        }
        return SwingFXUtils.toFXImage(image, null);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
