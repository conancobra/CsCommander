package com.cscommander.archive;

import be.stef.arcana.Arcana;
import be.stef.arcana.ArcanaEntry;
import com.cscommander.fs.FileOperations;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** ZIP creation and safe extraction. Extraction rejects path traversal entries. */
public final class ArchiveService {
    private static final int BUFFER_SIZE = 64 * 1024;
    private ArchiveService() {}

    public record BrowsableEntry(String name, String path, boolean directory, long size) {}

    public static final class ArchiveIndex {
        private final Map<String, List<BrowsableEntry>> folders;

        private ArchiveIndex(Map<String, List<BrowsableEntry>> folders) {
            this.folders = Map.copyOf(folders);
        }

        public List<BrowsableEntry> listChildren(String directory) {
            return folders.getOrDefault(normalizeEntryName(directory), List.of());
        }
    }

    /** Formats CsCommander opens as virtual folders in a file pane. */
    public static boolean isBrowsableArchive(Path file) {
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.matches(".*\\.(zip|rar|cbr|iso|img|tar|tgz|tbz|tbz2|txz|tzst|7z|jar|war|ear|apk|cpio|ar|deb|rpm|cab|chm|wim|dmg|lha|lzh|xar|gz|gzip|bz|bz2|xz|lzma|z|zst|zstd|lz|lz4|br)$")
                || name.endsWith(".tar.gz") || name.endsWith(".tar.bz2")
                || name.endsWith(".tar.xz") || name.endsWith(".tar.zst")
                || name.endsWith(".tar.zstd") || name.endsWith(".tar.lz4")
                || name.endsWith(".tar.lzma") || name.endsWith(".tar.br");
    }

    /** Lists the direct children at a virtual path inside an archive. */
    public static List<BrowsableEntry> listChildren(Path archive, String directory) throws IOException {
        return openForBrowsing(archive).listChildren(directory);
    }

    /** Reads the archive directory once so navigation stays quick and does not rescan it. */
    public static ArchiveIndex openForBrowsing(Path archive) throws IOException {
        Map<String, LinkedHashMap<String, BrowsableEntry>> folders = new HashMap<>();
        folders.put("", new LinkedHashMap<>());
        for (ArcanaEntry entry : Arcana.listEntries(archive.toFile())) {
            String entryPath = normalizeEntryName(entry.getName());
            if (entryPath.isEmpty() || unsafeEntryName(entryPath)) continue;
            String[] parts = entryPath.split("/");
            String parent = "";
            for (int i = 0; i < parts.length; i++) {
                String part = parts[i];
                String childPath = parent.isEmpty() ? part : parent + "/" + part;
                boolean directory = i < parts.length - 1 || entry.isDirectory();
                folders.computeIfAbsent(parent, ignored -> new LinkedHashMap<>())
                        .put(childPath, new BrowsableEntry(part, childPath, directory,
                                directory ? 0 : Math.max(0, entry.getUncompressedSize())));
                if (directory) folders.computeIfAbsent(childPath, ignored -> new LinkedHashMap<>());
                parent = childPath;
            }
        }
        Map<String, List<BrowsableEntry>> sortedFolders = new HashMap<>();
        folders.forEach((path, children) -> {
            List<BrowsableEntry> sorted = new ArrayList<>(children.values());
            sorted.sort(Comparator.comparing(BrowsableEntry::directory).reversed()
                    .thenComparing(BrowsableEntry::name, String.CASE_INSENSITIVE_ORDER));
            sortedFolders.put(path, List.copyOf(sorted));
        });
        return new ArchiveIndex(sortedFolders);
    }

    /** Extracts one safe archive file to an explicitly chosen temporary path. */
    public static void extractEntry(Path archive, String entryName, Path destination) throws IOException {
        String wanted = normalizeEntryName(entryName);
        if (unsafeEntryName(wanted)) throw new IOException("Unsafe archive entry path: " + entryName);
        Path temporaryRoot = Files.createTempDirectory("cscommander-archive-read-");
        try {
            Arcana.extractTo(archive.toFile(), temporaryRoot.toFile());
            Path source = temporaryRoot.resolve(wanted).normalize();
            if (!source.startsWith(temporaryRoot) || !Files.isRegularFile(source)) {
                throw new NoSuchFileException("Archive entry not found: " + entryName);
            }
            Path parent = destination.toAbsolutePath().normalize().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            deleteTree(temporaryRoot);
        }
    }

    /** Copies selected archive files or folders into a destination directory. */
    public static void extractSelection(Path archive, List<String> entryNames,
                                        Path destination, boolean replaceExisting) throws IOException {
        if (entryNames.isEmpty()) throw new IOException("No archive items selected.");
        List<String> selected = entryNames.stream().map(ArchiveService::normalizeEntryName)
                .peek(name -> {
                    if (name.isEmpty() || unsafeEntryName(name))
                        throw new IllegalArgumentException("Unsafe archive entry path: " + name);
                })
                .distinct()
                .sorted(Comparator.comparingInt(String::length))
                .filter(name -> entryNames.stream().map(ArchiveService::normalizeEntryName)
                        .noneMatch(parent -> !parent.equals(name) && name.startsWith(parent + "/")))
                .toList();
        Path targetRoot = destination.toAbsolutePath().normalize();
        Path temporaryRoot = Files.createTempDirectory("cscommander-archive-copy-");
        try {
            Arcana.extractTo(archive.toFile(), temporaryRoot.toFile());
            List<Path> sources = new ArrayList<>();
            List<Path> targets = new ArrayList<>();
            for (String name : selected) {
                Path source = temporaryRoot.resolve(name).normalize();
                if (!source.startsWith(temporaryRoot) || !Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
                    throw new NoSuchFileException("Archive entry not found: " + name);
                }
                String baseName = name.substring(name.lastIndexOf('/') + 1);
                Path target = targetRoot.resolve(baseName).normalize();
                if (!target.startsWith(targetRoot)) throw new IOException("Unsafe destination path: " + baseName);
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !replaceExisting) {
                    throw new FileAlreadyExistsException(target.toString());
                }
                sources.add(source);
                targets.add(target);
            }
            Files.createDirectories(targetRoot);
            for (int i = 0; i < sources.size(); i++) {
                if (replaceExisting) FileOperations.delete(targets.get(i));
                FileOperations.copy(sources.get(i), targets.get(i));
            }
        } finally {
            deleteTree(temporaryRoot);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private static String normalizeEntryName(String name) {
        String normalized = name == null ? "" : name.replace('\\', '/');
        while (normalized.startsWith("./")) normalized = normalized.substring(2);
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        while (normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }

    private static boolean unsafeEntryName(String name) {
        if (name.matches("^[A-Za-z]:.*")) return true;
        for (String part : name.split("/")) if (part.equals("..")) return true;
        return false;
    }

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
