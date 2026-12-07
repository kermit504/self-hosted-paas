package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarConstants;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.shpaas.config.AppProperties;

class ArchiveExtractorTest {

    @TempDir
    Path temp;

    private final ArchiveExtractor extractor = new ArchiveExtractor(new AppProperties());

    @Test
    void extractsValidArchiveWithRootDockerfile() throws IOException {
        Path destination = temp.resolve("valid");
        byte[] archive = zip(true, "src/app.txt");

        extractor.extract(new ByteArrayInputStream(archive), destination, "app.zip");

        assertEquals("FROM scratch\n", Files.readString(destination.resolve("Dockerfile")));
        assertTrue(Files.isRegularFile(destination.resolve("src/app.txt")));
    }

    @Test
    void rejectsPathTraversal() throws IOException {
        Path destination = temp.resolve("traversal");
        byte[] archive = zip(true, "../escaped.txt");

        assertThrows(ValidationException.class,
                () -> extractor.extract(new ByteArrayInputStream(archive), destination, "app.zip"));
        assertFalse(Files.exists(temp.resolve("escaped.txt")));
        assertFalse(Files.exists(destination));
    }

    @Test
    void rejectsNestedPathTraversal() throws IOException {
        Path destination = temp.resolve("nested");
        byte[] archive = zip(true, "src/../../escaped.txt");

        assertThrows(ValidationException.class,
                () -> extractor.extract(new ByteArrayInputStream(archive), destination, "app.zip"));
        assertFalse(Files.exists(temp.resolve("escaped.txt")));
    }

    @Test
    void rejectsAbsolutePath() throws IOException {
        Path destination = temp.resolve("absolute");
        byte[] archive = zip(true, "/tmp/absolutely-not-here.txt");

        assertThrows(ValidationException.class,
                () -> extractor.extract(new ByteArrayInputStream(archive), destination, "app.zip"));
    }

    @Test
    void rejectsSymbolicLinkInZip() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipArchiveOutputStream zip = new ZipArchiveOutputStream(bytes)) {
            addZipEntry(zip, "Dockerfile", "FROM scratch\n".getBytes(StandardCharsets.UTF_8), 0);
            addZipEntry(zip, "link", "Dockerfile".getBytes(StandardCharsets.UTF_8), 0120777);
        }
        Path destination = temp.resolve("zip-link");

        assertThrows(ValidationException.class, () -> extractor.extract(
                new ByteArrayInputStream(bytes.toByteArray()), destination, "app.zip"));
    }

    @Test
    void rejectsSymbolicLinkInTar() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(bytes)) {
            TarArchiveEntry dockerfile = new TarArchiveEntry("Dockerfile");
            dockerfile.setSize(13);
            tar.putArchiveEntry(dockerfile);
            tar.write("FROM scratch\n".getBytes(StandardCharsets.UTF_8));
            tar.closeArchiveEntry();

            TarArchiveEntry link = new TarArchiveEntry("link", TarConstants.LF_SYMLINK);
            link.setLinkName("Dockerfile");
            tar.putArchiveEntry(link);
            tar.closeArchiveEntry();
        }
        Path destination = temp.resolve("tar-link");

        assertThrows(ValidationException.class, () -> extractor.extract(
                new ByteArrayInputStream(bytes.toByteArray()), destination, "app.tar"));
    }

    @Test
    void rejectsArchiveWithoutRootDockerfile() throws IOException {
        Path destination = temp.resolve("missing-dockerfile");
        byte[] archive = zip(false, "src/app.txt");

        assertThrows(ValidationException.class,
                () -> extractor.extract(new ByteArrayInputStream(archive), destination, "app.zip"));
        assertFalse(Files.exists(destination));
    }

    @Test
    void rejectsUnsupportedFileExtension() {
        assertThrows(ValidationException.class, () -> extractor.extract(
                new ByteArrayInputStream(new byte[0]), temp.resolve("bad"), "app.exe"));
    }

    private byte[] zip(boolean withDockerfile, String... extraEntries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipArchiveOutputStream zip = new ZipArchiveOutputStream(bytes)) {
            if (withDockerfile) {
                addZipEntry(zip, "Dockerfile", "FROM scratch\n".getBytes(StandardCharsets.UTF_8), 0);
            }
            for (String name : extraEntries) {
                addZipEntry(zip, name, "data".getBytes(StandardCharsets.UTF_8), 0);
            }
        }
        return bytes.toByteArray();
    }

    private void addZipEntry(ZipArchiveOutputStream zip, String name, byte[] data, int unixMode)
            throws IOException {
        ZipArchiveEntry entry = new ZipArchiveEntry(name);
        if (unixMode != 0) {
            entry.setUnixMode(unixMode);
        }
        zip.putArchiveEntry(entry);
        zip.write(data);
        zip.closeArchiveEntry();
    }
}
