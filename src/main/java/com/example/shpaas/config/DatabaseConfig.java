package com.example.shpaas.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration
public class DatabaseConfig {

    @Bean
    public DataSource dataSource(AppProperties properties) throws IOException {
        Path dataDir = properties.getDataDir().toAbsolutePath().normalize();
        Files.createDirectories(dataDir);

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.sqlite.JDBC");
        dataSource.setUrl("jdbc:sqlite:" + dataDir.resolve("paas.db"));

        Properties connectionProperties = new Properties();
        connectionProperties.setProperty("busy_timeout", "5000");
        dataSource.setConnectionProperties(connectionProperties);

        return dataSource;
    }
}
