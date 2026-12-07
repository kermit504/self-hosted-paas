package com.example.shpaas.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

public final class FileCleaner {

    private FileCleaner() {
    }

    public static void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        if (!Files.isDirectory(root)) {
            Files.deleteIfExists(root);
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new CleanupException("Could not delete " + path, e);
                }
            });
        }
    }

    public static class CleanupException extends RuntimeException {

        public CleanupException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
