package com.cscommander.archive;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ArchiveServiceTest {
    @TempDir Path temp;

    @Test void createsAndExtractsZip() throws Exception {
        Path source = Files.createDirectories(temp.resolve("docs"));
        Files.writeString(source.resolve("readme.txt"), "hello CsCommander");
        Path zip = temp.resolve("backup.zip");
        ArchiveService.createZip(List.of(source), zip);
        Path output = temp.resolve("out");
        ArchiveService.extractZip(zip, output);
        assertEquals("hello CsCommander", Files.readString(output.resolve("docs/readme.txt")));
    }

    @Test void rejectsZipSlipEntry() throws Exception {
        Path zip = temp.resolve("malicious.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("../outside.txt"));
            out.write("bad".getBytes());
            out.closeEntry();
        }
        assertThrows(IOException.class, () -> ArchiveService.extractZip(zip, temp.resolve("out")));
        assertFalse(Files.exists(temp.resolve("outside.txt")));
    }
}
