package com.example.shpaas.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "shpaas")
public class AppProperties {

    private Path dataDir = Path.of("data");
    private Path hostDataDir = Path.of("data");
    private String appDomain = "kermitweb.me";
    private int tcpPortMin = 4100;
    private int tcpPortMax = 4199;
    private long archiveMaxBytes = 300L * 1024 * 1024;
    private int archiveMaxEntries = 10000;
    private long archiveMaxEntryBytes = 50L * 1024 * 1024;
    private Duration processTimeout = Duration.ofSeconds(120);
    private int logTailLines = 500;
    private String agentHost = "127.0.0.1";
    private int agentPort = 4200;

    public Path getDataDir() {
        return dataDir;
    }

    public void setDataDir(Path dataDir) {
        this.dataDir = dataDir;
    }

    public Path getHostDataDir() {
        return hostDataDir;
    }

    public void setHostDataDir(Path hostDataDir) {
        this.hostDataDir = hostDataDir;
    }

    public String getAppDomain() {
        return appDomain;
    }

    public void setAppDomain(String appDomain) {
        this.appDomain = appDomain;
    }

    public int getTcpPortMin() {
        return tcpPortMin;
    }

    public void setTcpPortMin(int tcpPortMin) {
        this.tcpPortMin = tcpPortMin;
    }

    public int getTcpPortMax() {
        return tcpPortMax;
    }

    public void setTcpPortMax(int tcpPortMax) {
        this.tcpPortMax = tcpPortMax;
    }

    public long getArchiveMaxBytes() {
        return archiveMaxBytes;
    }

    public void setArchiveMaxBytes(long archiveMaxBytes) {
        this.archiveMaxBytes = archiveMaxBytes;
    }

    public int getArchiveMaxEntries() {
        return archiveMaxEntries;
    }

    public void setArchiveMaxEntries(int archiveMaxEntries) {
        this.archiveMaxEntries = archiveMaxEntries;
    }

    public long getArchiveMaxEntryBytes() {
        return archiveMaxEntryBytes;
    }

    public void setArchiveMaxEntryBytes(long archiveMaxEntryBytes) {
        this.archiveMaxEntryBytes = archiveMaxEntryBytes;
    }

    public Duration getProcessTimeout() {
        return processTimeout;
    }

    public void setProcessTimeout(Duration processTimeout) {
        this.processTimeout = processTimeout;
    }

    public int getLogTailLines() {
        return logTailLines;
    }

    public void setLogTailLines(int logTailLines) {
        this.logTailLines = logTailLines;
    }

    public String getAgentHost() {
        return agentHost;
    }

    public void setAgentHost(String agentHost) {
        this.agentHost = agentHost;
    }

    public int getAgentPort() {
        return agentPort;
    }

    public void setAgentPort(int agentPort) {
        this.agentPort = agentPort;
    }
}
