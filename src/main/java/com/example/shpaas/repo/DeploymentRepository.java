package com.example.shpaas.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.example.shpaas.domain.Deployment;

@Repository
public class DeploymentRepository {

    private static final RowMapper<Deployment> MAPPER = (rs, rowNum) -> new Deployment(
            rs.getString("id"),
            rs.getString("name"),
            rs.getString("status"),
            rs.getInt("container_port"),
            rs.getInt("tcp_port"),
            Instant.parse(rs.getString("created_at")),
            Instant.parse(rs.getString("updated_at")),
            rs.getString("build_log"),
            rs.getString("last_error"));

    private final JdbcTemplate jdbcTemplate;

    public DeploymentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Deployment> findAll() {
        return jdbcTemplate.query("SELECT * FROM deployments ORDER BY created_at DESC", MAPPER);
    }

    public Optional<Deployment> findById(String id) {
        List<Deployment> results = jdbcTemplate.query("SELECT * FROM deployments WHERE id = ?", MAPPER, id);
        return results.stream().findFirst();
    }

    public boolean existsByName(String name) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM deployments WHERE name = ?", Integer.class, name);
        return count != null && count > 0;
    }

    public void insert(Deployment deployment) {
        jdbcTemplate.update("""
                INSERT INTO deployments (id, name, status, container_port,
                                         tcp_port, created_at, updated_at, build_log, last_error)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                deployment.getId(),
                deployment.getName(),
                deployment.getStatus(),
                deployment.getContainerPort(),
                deployment.getTcpPort(),
                deployment.getCreatedAt().toString(),
                deployment.getUpdatedAt().toString(),
                deployment.getBuildLog(),
                deployment.getLastError());
    }

    public void updateStatus(String id, String status) {
        jdbcTemplate.update("UPDATE deployments SET status = ?, updated_at = ? WHERE id = ?",
                status, Instant.now().toString(), id);
    }

    public void updateResult(String id, String status, String buildLog, String lastError) {
        jdbcTemplate.update("""
                UPDATE deployments
                SET status = ?, build_log = ?, last_error = ?, updated_at = ?
                WHERE id = ?
                """, status, buildLog, lastError, Instant.now().toString(), id);
    }

    public void updateLastError(String id, String lastError) {
        jdbcTemplate.update("UPDATE deployments SET last_error = ?, updated_at = ? WHERE id = ?",
                lastError, Instant.now().toString(), id);
    }

    public void deleteById(String id) {
        jdbcTemplate.update("DELETE FROM deployments WHERE id = ?", id);
    }
}
