package com.example.shpaas.config;

import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("PRAGMA busy_timeout = 5000");
        jdbcTemplate.execute("PRAGMA journal_mode = WAL");
        createTable();
        migrateLegacyHostPorts();
        ensureTcpPortColumn();
    }

    private void createTable() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS deployments (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL UNIQUE,
                    status TEXT NOT NULL,
                    container_port INTEGER NOT NULL,
                    tcp_port INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    build_log TEXT,
                    last_error TEXT
                )
                """);
    }

    private void ensureTcpPortColumn() {
        List<String> columns = jdbcTemplate.query("PRAGMA table_info(deployments)",
                (rs, rowNum) -> rs.getString("name"));
        if (!columns.contains("tcp_port")) {
            jdbcTemplate.execute("ALTER TABLE deployments ADD COLUMN tcp_port INTEGER NOT NULL DEFAULT 0");
        }
    }

    private void migrateLegacyHostPorts() {
        List<String> columns = jdbcTemplate.query("PRAGMA table_info(deployments)",
                (rs, rowNum) -> rs.getString("name"));
        if (!columns.contains("host_port")) {
            return;
        }
        jdbcTemplate.execute("ALTER TABLE deployments RENAME TO deployments_with_host_port");
        createTable();
        jdbcTemplate.execute("""
                INSERT INTO deployments (id, name, status, container_port, created_at, updated_at, build_log, last_error)
                SELECT id, name, status, container_port, created_at, updated_at, build_log, last_error
                FROM deployments_with_host_port
                """);
        jdbcTemplate.execute("DROP TABLE deployments_with_host_port");
    }
}
