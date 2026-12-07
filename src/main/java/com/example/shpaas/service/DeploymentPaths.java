package com.example.shpaas.service;

import java.nio.file.Path;

import com.example.shpaas.config.AppProperties;

public final class DeploymentPaths {

    private DeploymentPaths() {
    }

    public static Path directory(AppProperties properties, String id) {
        return properties.getDataDir().toAbsolutePath().normalize()
                .resolve("deployments").resolve(id);
    }

    public static Path hostDirectory(AppProperties properties, String id) {
        return properties.getHostDataDir().toAbsolutePath().normalize()
                .resolve("deployments").resolve(id);
    }

    public static Path composeFile(AppProperties properties, String id) {
        return hostDirectory(properties, id).resolve("compose.yml");
    }
}
