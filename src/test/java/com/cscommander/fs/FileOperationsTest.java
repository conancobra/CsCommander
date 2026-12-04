package com.cscommander.fs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FileOperationsTest {
    @TempDir Path temp;

    @Test
    void copiesDirectoryTreeAndPreservesSource() throws Exception {
        Path source = Files.createDirectories(temp.resolve("source/nested"));
        Files.writeString(source.resolve("hello.txt"), "CsCommander");
        Path target = temp.resolve("copy");

        FileOperations.copy(temp.resolve("source"), target);

        assertEquals("CsCommander", Files.readString(target.resolve("nested/hello.txt")));
        assertTrue(Files.exists(temp.resolve("source/nested/hello.txt")));
    }

    @Test
    void movesFileAndRemovesSource() throws Exception {
        Path source = Files.writeString(temp.resolve("before.txt"), "move me");
        Path target = temp.resolve("after.txt");

        FileOperations.move(source, target);

        assertFalse(Files.exists(source));
        assertEquals("move me", Files.readString(target));
    }

    @Test
    void deletesDirectoryTree() throws Exception {
        Path directory = Files.createDirectories(temp.resolve("tree/sub"));
        Files.writeString(directory.resolve("item.txt"), "x");
        Path root = temp.resolve("tree");

        FileOperations.delete(root);

        assertFalse(Files.exists(root));
    }

    @Test
    void rejectsCopyIntoOwnSubdirectory() throws Exception {
        Path source = Files.createDirectories(temp.resolve("source"));
        assertThrows(IOException.class,
                () -> FileOperations.copy(source, source.resolve("nested-copy")));
    }

    @Test
    void rejectsIdenticalSourceAndTarget() throws Exception {
        Path file = Files.writeString(temp.resolve("same.txt"), "same");
        assertThrows(IOException.class, () -> FileOperations.copy(file, file));
    }
}
