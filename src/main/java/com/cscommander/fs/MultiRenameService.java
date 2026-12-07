package com.cscommander.fs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds previews and safely applies a batch of local file renames. */
public final class MultiRenameService {
    private static final Pattern TOKENS = Pattern.compile("\\[(N|E|C)(?::(\\d+))?]", Pattern.CASE_INSENSITIVE);

    private MultiRenameService() {}

    public record Rename(String sourceName, String targetName) {}

    public static List<Rename> preview(List<Path> sources, String mask, String search,
                                       String replacement, int counterStart) {
        if (mask == null || mask.isBlank()) throw new IllegalArgumentException("The rename mask cannot be empty.");
        List<Rename> result = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            Path source = sources.get(i);
            String name = source.getFileName().toString();
            String stem = stem(name);
            String extension = extension(name);
            Matcher matcher = TOKENS.matcher(mask);
            StringBuffer output = new StringBuffer();
            while (matcher.find()) {
                String token = matcher.group(1).toUpperCase(java.util.Locale.ROOT);
                int width = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
                String value = switch (token) {
                    case "N" -> stem;
                    case "E" -> extension;
                    case "C" -> String.format(java.util.Locale.ROOT, "%0" + Math.max(1, width) + "d", counterStart + i);
                    default -> throw new IllegalStateException(token);
                };
                matcher.appendReplacement(output, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(output);
            String target = output.toString();
            if (search != null && !search.isEmpty()) target = target.replace(search, replacement == null ? "" : replacement);
            validateName(target);
            result.add(new Rename(name, target));
        }
        validateTargets(sources, result);
        return List.copyOf(result);
    }

    public static void apply(List<Path> sources, List<Rename> renames) throws IOException {
        if (sources.size() != renames.size()) throw new IllegalArgumentException("Preview does not match the selected files.");
        validateTargets(sources, renames);
        List<Path> temporary = new ArrayList<>();
        for (Path source : sources) {
            if (!Files.exists(source)) throw new IOException("Source no longer exists: " + source);
            Path temp = Files.createTempFile(source.getParent(), ".cscommander-rename-", ".tmp");
            Files.delete(temp);
            temporary.add(temp);
        }
        int finalized = 0;
        try {
            for (int i = 0; i < sources.size(); i++) Files.move(sources.get(i), temporary.get(i));
            for (int i = 0; i < sources.size(); i++) {
                Path target = sources.get(i).resolveSibling(renames.get(i).targetName());
                Files.move(temporary.get(i), target);
                finalized++;
            }
        } catch (IOException failure) {
            // Return completed targets and staged items to their original names.
            for (int i = finalized - 1; i >= 0; i--) {
                Path target = sources.get(i).resolveSibling(renames.get(i).targetName());
                try { Files.move(target, temporary.get(i)); }
                catch (IOException restoreFailure) { failure.addSuppressed(restoreFailure); }
            }
            for (int i = 0; i < sources.size(); i++) {
                Path temp = temporary.get(i);
                if (Files.exists(temp)) {
                    try { Files.move(temp, sources.get(i)); }
                    catch (IOException restoreFailure) { failure.addSuppressed(restoreFailure); }
                }
            }
            throw failure;
        }
    }

    private static void validateTargets(List<Path> sources, List<Rename> renames) {
        if (sources.size() != renames.size()) throw new IllegalArgumentException("Preview does not match the selected files.");
        Set<Path> sourceSet = new HashSet<>();
        for (Path source : sources) sourceSet.add(source.toAbsolutePath().normalize());
        Set<String> targets = new HashSet<>();
        for (int i = 0; i < sources.size(); i++) {
            Path source = sources.get(i).toAbsolutePath().normalize();
            String targetName = renames.get(i).targetName();
            validateName(targetName);
            String key = targetName.toLowerCase(java.util.Locale.ROOT);
            if (!targets.add(key)) throw new IllegalArgumentException("More than one item would be named “" + targetName + "”.");
            Path target = source.resolveSibling(targetName).toAbsolutePath().normalize();
            if (Files.exists(target) && !sourceSet.contains(target)) {
                throw new IllegalArgumentException("The target already exists: " + targetName);
            }
        }
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank() || name.equals(".") || name.equals("..")
                || name.contains("/") || name.contains("\\") || name.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("A generated name is empty or contains an invalid path separator.");
        }
    }

    private static String stem(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot + 1);
    }
}
