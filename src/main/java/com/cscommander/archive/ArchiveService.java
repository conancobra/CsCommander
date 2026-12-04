package com.cscommander.archive;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** ZIP creation and safe extraction. Extraction rejects path traversal entries. */
public final class ArchiveService {
    private static final int BUFFER_SIZE = 64 * 1024;
    private ArchiveService() {}

    public static void createZip(List<Path> sources, Path archive) throws IOException {
        Path output = archive.toAbsolutePath().normalize();
        if (sources.isEmpty()) throw new IOException("No files selected.");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(output))) {
            byte[] buffer = new byte[BUFFER_SIZE];
            for (Path source : sources) {
                Path root = source.toAbsolutePath().normalize();
                if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
                    throw new NoSuchFileException(root.toString());
                }
                if (root.equals(output)) throw new IOException("The archive cannot include itself.");
                if (Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                    Files.walkFileTree(root, new SimpleFileVisitor<>() {
                        @Override public FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
                            addEntry(zip, root, dir, true, buffer);
                            return FileVisitResult.CONTINUE;
                        }
                        @Override public FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
                            if (!file.toAbsolutePath().normalize().equals(output)) {
                                addEntry(zip, root, file, false, buffer);
                            }
                            return FileVisitResult.CONTINUE;
                        }
                    });
                } else {
                    addFile(zip, root.getFileName().toString(), root, buffer);
                }
            }
        }
    }

    private static void addEntry(ZipOutputStream zip, Path root, Path item, boolean directory, byte[] buffer) throws IOException {
        String name = root.getFileName() + "/" + root.relativize(item).toString().replace('\\', '/');
        if (directory) {
            if (!name.endsWith("/")) name += "/";
            zip.putNextEntry(new ZipEntry(name));
            zip.closeEntry();
        } else addFile(zip, name, item, buffer);
    }

    private static void addFile(ZipOutputStream zip, String name, Path file, byte[] buffer) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) zip.write(buffer, 0, read);
        }
        zip.closeEntry();
    }

    public static void extractZip(Path archive, Path destination) throws IOException {
        Path targetRoot = destination.toAbsolutePath().normalize();
        Files.createDirectories(targetRoot);
        byte[] buffer = new byte[BUFFER_SIZE];
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String entryName = entry.getName().replace('\\', '/');
                if (entryName.startsWith("/") || entryName.matches("^[A-Za-z]:.*")) {
                    throw new IOException("Unsafe ZIP entry path: " + entry.getName());
                }
                Path output = targetRoot.resolve(entryName).normalize();
                if (!output.startsWith(targetRoot)) {
                    throw new IOException("Unsafe ZIP entry path: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(output);
                } else {
                    Path parent = output.getParent();
                    if (parent != null) Files.createDirectories(parent);
                    try (OutputStream out = Files.newOutputStream(output,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        int read;
                        while ((read = zip.read(buffer)) != -1) out.write(buffer, 0, read);
                    }
                }
                zip.closeEntry();
            }
        }
    }
}
