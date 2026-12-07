package com.example.shpaas.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;

@Component
public class GitHubSourceFetcher {

    private static final Logger log = LoggerFactory.getLogger(GitHubSourceFetcher.class);
    private static final Pattern OWNER_OR_REPO = Pattern.compile("^[A-Za-z0-9._-]+$");

    private final AppProperties properties;
    private final ArchiveExtractor archiveExtractor;

    public GitHubSourceFetcher(AppProperties properties, ArchiveExtractor archiveExtractor) {
        this.properties = properties;
        this.archiveExtractor = archiveExtractor;
    }

    public void fetch(String repoUrl, Path destination) throws IOException {
        RepoReference reference = parse(repoUrl);
        Path work = Files.createTempDirectory(destination.getParent(), "github-");
        try {
            Path archive = work.resolve("repository.zip");
            download(reference, archive);
            Path extracted = work.resolve("extracted");
            try (InputStream input = Files.newInputStream(archive)) {
                archiveExtractor.extract(input, extracted, "repository.zip", false);
            }
            Path root = findRoot(extracted);
            Files.createDirectories(destination);
            try (Stream<Path> children = Files.list(root)) {
                for (Path child : children.toList()) {
                    Files.move(child, destination.resolve(child.getFileName()),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (!Files.isRegularFile(destination.resolve("Dockerfile"))) {
                throw new ValidationException("Repository must contain a Dockerfile at its root");
            }
        } finally {
            try {
                FileCleaner.deleteRecursively(work);
            } catch (IOException | RuntimeException e) {
                log.warn("Could not clean up temporary GitHub download: {}", e.getMessage());
            }
        }
    }

    private void download(RepoReference reference, Path target) throws IOException {
        String url = "https://api.github.com/repos/" + reference.owner() + "/" + reference.repo() + "/zipball";
        if (reference.branch() != null) {
            url += "/" + encode(reference.branch());
        }

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "shpaas")
                .header("Accept", "application/vnd.github+json")
                .GET()
                .build();

        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    String snippet = new String(body.readNBytes(512), StandardCharsets.UTF_8).trim();
                    throw new DeploymentException("GitHub download failed with HTTP " + response.statusCode()
                            + (snippet.isEmpty() ? "" : ": " + snippet));
                }
                long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                if (contentLength > properties.getArchiveMaxBytes()) {
                    throw new ValidationException("Repository archive exceeds the allowed size limit");
                }
                copyLimited(body, target, properties.getArchiveMaxBytes());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DeploymentException("GitHub download was interrupted", e);
        }
    }

    private void copyLimited(InputStream input, Path target, long maxBytes) throws IOException {
        try (OutputStream output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new ValidationException("Repository archive exceeds the allowed size limit");
                }
                output.write(buffer, 0, read);
            }
        }
    }

    private Path findRoot(Path extracted) throws IOException {
        if (Files.isRegularFile(extracted.resolve("Dockerfile"))) {
            return extracted;
        }
        try (Stream<Path> children = Files.list(extracted)) {
            List<Path> directories = children.filter(Files::isDirectory).toList();
            if (directories.size() == 1 && Files.isRegularFile(directories.get(0).resolve("Dockerfile"))) {
                return directories.get(0);
            }
        }
        throw new ValidationException("Repository must contain a Dockerfile at its root");
    }

    private RepoReference parse(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new ValidationException("GitHub repository URL is required");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new ValidationException("Invalid GitHub repository URL");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new ValidationException("GitHub repository URL must use https://");
        }
        String host = uri.getHost();
        if (host == null || !(host.equalsIgnoreCase("github.com") || host.equalsIgnoreCase("www.github.com"))) {
            throw new ValidationException("Only github.com repository URLs are supported");
        }
        String path = uri.getPath();
        if (path == null) {
            throw new ValidationException("GitHub repository URL must look like https://github.com/owner/repo");
        }
        String cleaned = path.replaceAll("^/+", "").replaceAll("/+$", "");
        String[] parts = cleaned.split("/");
        if (parts.length < 2) {
            throw new ValidationException("GitHub repository URL must look like https://github.com/owner/repo");
        }

        String owner = parts[0];
        String repo = parts[1];
        if (repo.endsWith(".git")) {
            repo = repo.substring(0, repo.length() - 4);
        }
        if (!OWNER_OR_REPO.matcher(owner).matches() || !OWNER_OR_REPO.matcher(repo).matches()
                || owner.equals(".") || owner.equals("..") || repo.equals(".") || repo.equals("..")) {
            throw new ValidationException("Invalid GitHub owner or repository name");
        }

        String branch = null;
        if (parts.length > 2) {
            if (parts.length >= 4 && "tree".equals(parts[2])) {
                branch = String.join("/", Arrays.copyOfRange(parts, 3, parts.length));
            } else {
                throw new ValidationException("Only repository URLs or /tree/<branch> URLs are supported");
            }
        }
        return new RepoReference(owner, repo, branch);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private record RepoReference(String owner, String repo, String branch) {
    }
}
