package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;
import com.example.shpaas.domain.DeploymentStatus;

class ComposeFileWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void writesTraefikLabelsWithoutHostPorts() throws Exception {
        AppProperties properties = new AppProperties();
        properties.setDataDir(tempDir);
        properties.setHostDataDir(tempDir);
        properties.setAppDomain("192.168.56.10.nip.io");
        Instant now = Instant.now();
        Deployment deployment = new Deployment("22222222-2222-2222-2222-222222222222", "demo-app",
                DeploymentStatus.BUILDING, 8080, 0, now, now, "", "");

        new ComposeFileWriter(properties).write(deployment);

        String yaml = Files.readString(DeploymentPaths.composeFile(properties, deployment.getId()));
        assertTrue(yaml.contains("traefik.enable=true"));
        assertTrue(yaml.contains("traefik.docker.network=shpaas-proxy"));
        assertTrue(yaml.contains("Host(`demo-app.192.168.56.10.nip.io`)"));
        assertTrue(yaml.contains("loadbalancer.server.port=8080"));
        assertTrue(yaml.contains("external: true"));
        assertFalse(yaml.contains("ports:"));
    }
}
