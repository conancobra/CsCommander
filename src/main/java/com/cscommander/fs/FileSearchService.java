package com.cscommander.fs;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.regex.Pattern;

/** Recursive local name and text search used by the Find Files dialog. */
public final class FileSearchService {
    private FileSearchService() {}

    public record Result(Path path, boolean directory, long size, long modifiedMillis) {}

    public static List<Result> search(Path root, String nameMask, String text,
                                      boolean recursive, boolean includeDirectories,
                                      BooleanSupplier cancelled, LongConsumer visitedCount)
            throws IOException {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalizedRoot)) throw new IOException("Search directory does not exist: " + root);
        Pattern namePattern = wildcard(nameMask == null || nameMask.isBlank() ? "*" : nameMask.trim());
        String needle = text == null ? "" : text;
        List<Result> results = new ArrayList<>();
        long[] visited = {0};
        int maxDepth = recursive ? Integer.MAX_VALUE : 1;
        Files.walkFileTree(normalizedRoot, java.util.EnumSet.noneOf(java.nio.file.FileVisitOption.class), maxDepth,
                new SimpleFileVisitor<>() {
                    @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attrs) {
                        if (cancelled.getAsBoolean()) return FileVisitResult.TERMINATE;
                        count();
                        if (!directory.equals(normalizedRoot) && includeDirectories
                                && namePattern.matcher(directory.getFileName().toString()).matches()
                                && needle.isEmpty()) add(directory, true, attrs);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (cancelled.getAsBoolean()) return FileVisitResult.TERMINATE;
                        count();
                        if (attrs.isDirectory()) {
                            if (includeDirectories && needle.isEmpty()
                                    && namePattern.matcher(file.getFileName().toString()).matches()) {
                                add(file, true, attrs);
                            }
                            return FileVisitResult.CONTINUE;
                        }
                        if (!namePattern.matcher(file.getFileName().toString()).matches()) return FileVisitResult.CONTINUE;
                        if (needle.isEmpty() || containsText(file, needle, cancelled)) add(file, false, attrs);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                        count();
                        return cancelled.getAsBoolean() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                    }

                    private void count() {
                        visited[0]++;
                        if (visited[0] % 100 == 0) visitedCount.accept(visited[0]);
                    }

                    private void add(Path path, boolean directory, BasicFileAttributes attrs) {
                        results.add(new Result(path, directory, directory ? 0 : attrs.size(),
                                attrs.lastModifiedTime().toMillis()));
                    }
                });
        visitedCount.accept(visited[0]);
        return List.copyOf(results);
    }

    private static boolean containsText(Path path, String needle, BooleanSupplier cancelled) {
        String query = needle.toLowerCase(Locale.ROOT);
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while (!cancelled.getAsBoolean() && (line = reader.readLine()) != null) {
                if (line.toLowerCase(Locale.ROOT).contains(query)) return true;
            }
        } catch (IOException | SecurityException ignored) {
            // Unreadable and binary files are skipped; they do not stop the search.
        }
        return false;
    }

    private static Pattern wildcard(String glob) {
        if (glob.equals("*.*")) glob = "*";
        StringBuilder regex = new StringBuilder("(?iu)^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') regex.append(".*");
            else if (c == '?') regex.append('.');
            else {
                if ("\\.[]{}()+-^$|".indexOf(c) >= 0) regex.append('\\');
                regex.append(c);
            }
        }
        return Pattern.compile(regex.append('$').toString());
    }
}
