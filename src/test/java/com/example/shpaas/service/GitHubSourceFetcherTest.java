package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.example.shpaas.config.AppProperties;

class GitHubSourceFetcherTest {

    @TempDir
    Path tempDir;

    private GitHubSourceFetcher fetcher() {
        AppProperties properties = new AppProperties();
        return new GitHubSourceFetcher(properties, new ArchiveExtractor(properties));
    }

    @Test
    void rejectsNonHttpsUrls() {
        assertThrows(ValidationException.class,
                () -> fetcher().fetch("http://github.com/owner/repo", tempDir.resolve("a")));
    }

    @Test
    void rejectsNonGithubHosts() {
        assertThrows(ValidationException.class,
                () -> fetcher().fetch("https://example.com/owner/repo", tempDir.resolve("b")));
    }

    @Test
    void rejectsMissingRepositoryPath() {
        assertThrows(ValidationException.class,
                () -> fetcher().fetch("https://github.com/owner", tempDir.resolve("c")));
    }
}
