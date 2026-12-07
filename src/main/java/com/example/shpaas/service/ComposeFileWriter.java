package com.example.shpaas.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;

@Component
public class ComposeFileWriter {

    private final AppProperties properties;

    public ComposeFileWriter(AppProperties properties) {
        this.properties = properties;
    }

    public void write(Deployment deployment) throws IOException {
        Path hostDirectory = DeploymentPaths.hostDirectory(properties, deployment.getId());
        String source = hostDirectory.resolve("source").toString();
        String envFile = hostDirectory.resolve(".env").toString();
        String domain = properties.getAppDomain();
        if (domain.endsWith(".")) {
            domain = domain.substring(0, domain.length() - 1);
        }
        String router = deployment.getContainerName();
        String rule = "traefik.http.routers." + router + ".rule=Host(`" + deployment.getName() + "." + domain + "`)";

        String yaml = """
                services:
                  app:
                    image: %s
                    container_name: %s
                    restart: unless-stopped
                    build:
                      context: %s
                      dockerfile: Dockerfile
                    env_file:
                      - %s
                    networks:
                      - shpaas-proxy
                    labels:
                      - %s
                      - %s
                      - %s
                      - %s

                networks:
                  shpaas-proxy:
                    name: shpaas-proxy
                    external: true
                """.formatted(
                quote(deployment.getImageName()),
                quote(deployment.getContainerName()),
                quote(source),
                quote(envFile),
                quote("traefik.enable=true"),
                quote("traefik.docker.network=shpaas-proxy"),
                quote(rule),
                quote("traefik.http.services." + router + ".loadbalancer.server.port="
                        + deployment.getContainerPort()));

        Path file = DeploymentPaths.directory(properties, deployment.getId()).resolve("compose.yml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, yaml, StandardCharsets.UTF_8);
    }

    private String quote(String value) {
        return "'" + value.replace("'", "''") + "'";
    }
}
