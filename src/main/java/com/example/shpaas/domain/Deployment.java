package com.example.shpaas.domain;

import java.time.Instant;

public class Deployment {

    private final String id;
    private final String name;
    private final int containerPort;
    private final int tcpPort;
    private final Instant createdAt;
    private String status;
    private Instant updatedAt;
    private String buildLog;
    private String lastError;

    public Deployment(String id, String name, String status, int containerPort,
            int tcpPort, Instant createdAt, Instant updatedAt, String buildLog, String lastError) {
        this.id = id;
        this.name = name;
        this.status = status;
        this.containerPort = containerPort;
        this.tcpPort = tcpPort;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.buildLog = buildLog == null ? "" : buildLog;
        this.lastError = lastError == null ? "" : lastError;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getContainerPort() {
        return containerPort;
    }

    public int getTcpPort() {
        return tcpPort;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getBuildLog() {
        return buildLog;
    }

    public void setBuildLog(String buildLog) {
        this.buildLog = buildLog == null ? "" : buildLog;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError == null ? "" : lastError;
    }

    public String getImageName() {
        return "shpaas/" + id + ":latest";
    }

    public String getContainerName() {
        return "shpaas-" + id;
    }
}
