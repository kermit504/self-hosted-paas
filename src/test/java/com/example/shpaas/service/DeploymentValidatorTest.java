package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DeploymentValidatorTest {

    private final DeploymentValidator validator = new DeploymentValidator();

    @Test
    void acceptsValidNames() {
        assertDoesNotThrow(() -> validator.validateName("app"));
        assertDoesNotThrow(() -> validator.validateName("my-app-1"));
    }

    @Test
    void rejectsInvalidNames() {
        List<String> invalid = Arrays.asList("", null, "My-App", "-app", "app-", "a b", "a".repeat(64), "app_name");
        for (String name : invalid) {
            assertThrows(ValidationException.class, () -> validator.validateName(name), "name: " + name);
        }
    }

    @Test
    void rejectsInvalidPorts() {
        assertDoesNotThrow(() -> validator.validateContainerPort(1));
        assertDoesNotThrow(() -> validator.validateContainerPort(65535));
        assertThrows(ValidationException.class, () -> validator.validateContainerPort(0));
        assertThrows(ValidationException.class, () -> validator.validateContainerPort(65536));
    }

    @Test
    void acceptsValidEnvironment() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("PORT", "8080");
        env.put("EMPTY", "");
        env.put("WITH_EQUALS", "a=b");
        env.put("lower_case", "value");
        assertDoesNotThrow(() -> validator.validateEnv(env));
    }

    @Test
    void rejectsInvalidEnvironment() {
        assertThrows(ValidationException.class, () -> validator.validateEnv(null));

        Map<String, String> invalidKey = Map.of("1BAD", "value");
        assertThrows(ValidationException.class, () -> validator.validateEnv(invalidKey));

        Map<String, String> newlineValue = Map.of("KEY", "line\nline");
        assertThrows(ValidationException.class, () -> validator.validateEnv(newlineValue));

        Map<String, String> longValue = Map.of("KEY", "x".repeat(4097));
        assertThrows(ValidationException.class, () -> validator.validateEnv(longValue));

        Map<String, String> blankKey = Map.of("", "value");
        assertThrows(ValidationException.class, () -> validator.validateEnv(blankKey));
    }
}
