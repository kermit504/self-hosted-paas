package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EnvFileWriterTest {

    @TempDir
    Path temp;

    private final EnvFileWriter writer = new EnvFileWriter();

    @Test
    void writesOwnerOnlyFileAndReadsValuesBack() throws IOException {
        Path file = temp.resolve("app").resolve(".env");
        Map<String, String> env = new LinkedHashMap<>();
        env.put("PORT", "8080");
        env.put("TOKEN", "a=b");

        writer.write(file, env);

        assertEquals(env, writer.read(file));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(file));
        assertTrue(Files.readString(file).contains("TOKEN=a=b"));
    }

    @Test
    void returnsEmptyMapWhenFileIsMissing() throws IOException {
        assertTrue(writer.read(temp.resolve("missing.env")).isEmpty());
        assertFalse(Files.exists(temp.resolve("missing.env")));
    }
}
