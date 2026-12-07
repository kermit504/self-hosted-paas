package com.example.shpaas.service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Enumeration;
import java.util.Locale;

import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.ArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;

@Component
public class ArchiveExtractor {

    private final AppProperties properties;

    public ArchiveExtractor(AppProperties properties) {
        this.properties = properties;
    }

    public void extract(InputStream input, Path destination, String filename) throws IOException {
        extract(input, destination, filename, true);
    }

    void extract(InputStream input, Path destination, String filename, boolean requireDockerfile) throws IOException {
        String lowerName = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        boolean zip = lowerName.endsWith(".zip");
        boolean tarGz = lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz");
        boolean tar = lowerName.endsWith(".tar");
        if (!zip && !tarGz && !tar) {
            throw new ValidationException("Archive must be a .zip, .tar, .tar.gz or .tgz file");
        }

        Files.createDirectories(destination);
        try {
            if (zip) {
                extractZip(input, destination);
            } else {
                extractTar(input, destination, tarGz);
            }
        } catch (IOException | RuntimeException e) {
            try {
                FileCleaner.deleteRecursively(destination);
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
            }
            throw e;
        }

        if (requireDockerfile && !Files.isRegularFile(destination.resolve("Dockerfile"))) {
            FileCleaner.deleteRecursively(destination);
            throw new ValidationException("Archive must contain a root-level Dockerfile");
        }
    }

    private void extractZip(InputStream input, Path destination) throws IOException {
        Path archiveFile = Files.createTempFile("shpaas-archive-", ".zip");
        try {
            Files.copy(input, archiveFile, StandardCopyOption.REPLACE_EXISTING);
            if (Files.size(archiveFile) > properties.getArchiveMaxBytes()) {
                throw new ValidationException("Archive exceeds the allowed size limit");
            }
            try (ZipFile zipFile = new ZipFile(archiveFile.toFile())) {
                Enumeration<ZipArchiveEntry> entries = zipFile.getEntries();
                int entryCount = 0;
                long totalBytes = 0;
                while (entries.hasMoreElements()) {
                    ZipArchiveEntry entry = entries.nextElement();
                    entryCount = checkEntryCount(entryCount, entry.getName());
                    validateEntryName(entry.getName(), destination);
                    validateEntryType(entry);
                    if (entry.getSize() > properties.getArchiveMaxEntryBytes()) {
                        throw new ValidationException("Archive entry is too large: " + entry.getName());
                    }

                    Path target = destination.resolve(entry.getName()).normalize();
                    if (entry.isDirectory()) {
                        Files.createDirectories(target);
                        continue;
                    }
                    Files.createDirectories(target.getParent());
                    try (InputStream source = zipFile.getInputStream(entry);
                            OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                                    StandardOpenOption.WRITE)) {
                        totalBytes += copyLimited(source, out, properties.getArchiveMaxEntryBytes(),
                                properties.getArchiveMaxBytes() - totalBytes, entry.getName());
                    }
                }
            }
        } finally {
            Files.deleteIfExists(archiveFile);
        }
    }

    private void extractTar(InputStream input, Path destination, boolean compressed) throws IOException {
        try (InputStream buffered = new BufferedInputStream(input);
                InputStream source = compressed ? new GzipCompressorInputStream(buffered) : buffered;
                ArchiveInputStream<?> archive = new TarArchiveInputStream(source)) {
            int entryCount = 0;
            long totalBytes = 0;
            ArchiveEntry entry;
            while ((entry = archive.getNextEntry()) != null) {
                entryCount = checkEntryCount(entryCount, entry.getName());
                validateEntryName(entry.getName(), destination);
                validateEntryType(entry);
                if (!archive.canReadEntryData(entry)) {
                    throw new ValidationException("Unsupported archive entry: " + entry.getName());
                }

                Path target = destination.resolve(entry.getName()).normalize();
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
                    totalBytes += copyLimited(archive, out, properties.getArchiveMaxEntryBytes(),
                            properties.getArchiveMaxBytes() - totalBytes, entry.getName());
                }
            }
        }
    }

    private int checkEntryCount(int entryCount, String name) {
        int updated = entryCount + 1;
        if (updated > properties.getArchiveMaxEntries()) {
            throw new ValidationException("Archive contains too many entries: " + name);
        }
        return updated;
    }

    private long copyLimited(InputStream input, OutputStream output, long maxEntryBytes, long maxRemaining,
            String name) throws IOException {
        byte[] buffer = new byte[8192];
        long written = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            written += read;
            if (written > maxEntryBytes || written > maxRemaining) {
                throw new ValidationException("Archive exceeds the allowed size limit: " + name);
            }
            output.write(buffer, 0, read);
        }
        return written;
    }

    private void validateEntryName(String name, Path destination) {
        if (name == null || name.isEmpty() || name.startsWith("/") || name.contains("\\")
                || name.indexOf('\0') >= 0) {
            throw new ValidationException("Archive contains an unsafe entry name: " + name);
        }
        String clean = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        for (String part : clean.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new ValidationException("Archive contains an unsafe entry path: " + name);
            }
        }
        Path target = destination.resolve(name).normalize();
        if (!target.startsWith(destination.normalize())) {
            throw new ValidationException("Archive entry escapes the extraction directory: " + name);
        }
    }

    private void validateEntryType(ArchiveEntry entry) {
        if (entry instanceof TarArchiveEntry tar) {
            if (tar.isSymbolicLink() || tar.isLink() || tar.isCharacterDevice()
                    || tar.isBlockDevice() || tar.isFIFO()) {
                throw new ValidationException("Archive contains a link or special file: " + entry.getName());
            }
            validateUnixMode(tar.getMode());
        } else if (entry instanceof ZipArchiveEntry zip) {
            validateUnixMode(zip.getUnixMode());
        }
    }

    private void validateUnixMode(int mode) {
        int fileType = mode & 0170000;
        if (fileType != 0 && fileType != 0100000 && fileType != 0040000) {
            throw new ValidationException("Archive contains a link or special file");
        }
    }
}
