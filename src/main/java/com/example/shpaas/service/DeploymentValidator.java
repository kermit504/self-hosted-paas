package com.example.shpaas.service;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class DeploymentValidator {

    private static final Pattern NAME = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");
    private static final Pattern ENV_KEY = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,63}$");
    private static final int MAX_ENV_VALUE_LENGTH = 4096;

    public void validateName(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new ValidationException("Name must be 1-63 lowercase letters, digits or hyphens, and must not start or end with a hyphen");
        }
    }

    public void validateContainerPort(int port) {
        if (port < 1 || port > 65535) {
            throw new ValidationException("Container port must be between 1 and 65535");
        }
    }

    public void validateEnv(Map<String, String> env) {
        if (env == null) {
            throw new ValidationException("Environment variables are required");
        }
        Set<String> keys = new HashSet<>();
        for (Map.Entry<String, String> entry : env.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || !ENV_KEY.matcher(key).matches()) {
                throw new ValidationException("Invalid environment key: " + key);
            }
            if (!keys.add(key)) {
                throw new ValidationException("Duplicate environment key: " + key);
            }
            if (value == null || value.length() > MAX_ENV_VALUE_LENGTH
                    || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0 || value.indexOf('\0') >= 0) {
                throw new ValidationException("Invalid value for environment key: " + key);
            }
        }
    }
}
