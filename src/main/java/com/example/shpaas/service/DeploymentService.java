package com.example.shpaas.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;
import com.example.shpaas.domain.DeploymentStatus;
import com.example.shpaas.dto.CreateDeploymentRequest;
import com.example.shpaas.repo.DeploymentRepository;

@Service
public class DeploymentService {

    private final AppProperties properties;
    private final DeploymentValidator validator;
    private final ArchiveExtractor archiveExtractor;
    private final GitHubSourceFetcher gitHubSourceFetcher;
    private final EnvFileWriter envFileWriter;
    private final ComposeFileWriter composeFileWriter;
    private final DockerService dockerService;
    private final DeploymentRepository repository;

    public DeploymentService(AppProperties properties, DeploymentValidator validator,
            ArchiveExtractor archiveExtractor, GitHubSourceFetcher gitHubSourceFetcher,
            EnvFileWriter envFileWriter, ComposeFileWriter composeFileWriter,
            DockerService dockerService, DeploymentRepository repository) {
        this.properties = properties;
        this.validator = validator;
        this.archiveExtractor = archiveExtractor;
        this.gitHubSourceFetcher = gitHubSourceFetcher;
        this.envFileWriter = envFileWriter;
        this.composeFileWriter = composeFileWriter;
        this.dockerService = dockerService;
        this.repository = repository;
    }

    public Deployment create(CreateDeploymentRequest request, MultipartFile archive) {
        return create(request, archive, null);
    }

    public Deployment create(CreateDeploymentRequest request, MultipartFile archive, String repoUrl) {
        validator.validateName(request.name());
        validator.validateContainerPort(request.containerPort());
        validator.validateEnv(request.env());
        if (repository.existsByName(request.name())) {
            throw new ValidationException("Name is already used by another deployment");
        }

        boolean hasArchive = archive != null && !archive.isEmpty();
        boolean hasRepo = repoUrl != null && !repoUrl.isBlank();
        if (hasArchive == hasRepo) {
            throw new ValidationException("Provide exactly one source: an archive or a GitHub repository URL");
        }

        String id = UUID.randomUUID().toString();
        Path directory = deploymentDirectory(id);
        Path sourceDirectory = directory.resolve("source");
        Instant now = Instant.now();
        int tcpPort = properties.getTcpPortMin();
        Deployment deployment = new Deployment(id, request.name(), DeploymentStatus.BUILDING,
                request.containerPort(), tcpPort, now, now, "", "");

        try {
            Files.createDirectories(directory);
            if (hasArchive) {
                try (InputStream input = archive.getInputStream()) {
                    archiveExtractor.extract(input, sourceDirectory, archive.getOriginalFilename());
                }
            } else {
                gitHubSourceFetcher.fetch(repoUrl, sourceDirectory);
            }
            envFileWriter.write(directory.resolve(".env"), request.env());
            composeFileWriter.write(deployment);
        } catch (ValidationException | DeploymentException e) {
            cleanup(directory, e);
            throw e;
        } catch (IOException e) {
            cleanup(directory, e);
            throw new DeploymentException("Could not prepare deployment files", e);
        }

        repository.insert(deployment);

        ProcessResult build = execute(() -> dockerService.build(deployment));
        if (!build.success()) {
            repository.updateResult(id, DeploymentStatus.BUILD_FAILED, build.output(), errorText(build));
            return load(id);
        }

        ProcessResult run = execute(() -> dockerService.up(deployment));
        if (run.success()) {
            repository.updateResult(id, DeploymentStatus.RUNNING, build.output(), "");
        } else {
            repository.updateResult(id, DeploymentStatus.RUN_FAILED, build.output(), errorText(run));
        }
        return load(id);
    }

    public List<Deployment> list() {
        return repository.findAll();
    }

    @Scheduled(fixedDelayString = "${shpaas.reconcile-interval-ms:30000}",
            initialDelayString = "${shpaas.reconcile-initial-delay-ms:5000}")
    public void reconcileAll() {
        for (Deployment deployment : repository.findAll()) {
            reconcile(deployment);
        }
    }

    public Deployment find(String id) {
        return reconcile(load(id));
    }

    public void start(String id) {
        Deployment deployment = load(id);
        ProcessResult result = execute(() -> dockerService.start(deployment));
        if (result.success()) {
            repository.updateResult(id, DeploymentStatus.RUNNING, deployment.getBuildLog(), "");
        } else {
            repository.updateResult(id, deployment.getStatus(), deployment.getBuildLog(), errorText(result));
            throw new DeploymentException("Could not start container: " + result.output());
        }
    }

    public void stop(String id) {
        Deployment deployment = load(id);
        ProcessResult result = execute(() -> dockerService.stop(deployment));
        if (result.success()) {
            repository.updateResult(id, DeploymentStatus.STOPPED, deployment.getBuildLog(), "");
        } else {
            repository.updateResult(id, deployment.getStatus(), deployment.getBuildLog(), errorText(result));
            throw new DeploymentException("Could not stop container: " + result.output());
        }
    }

    public void restart(String id) {
        Deployment deployment = load(id);
        ProcessResult result = execute(() -> dockerService.restart(deployment));
        if (result.success()) {
            repository.updateResult(id, DeploymentStatus.RUNNING, deployment.getBuildLog(), "");
        } else {
            repository.updateResult(id, deployment.getStatus(), deployment.getBuildLog(), errorText(result));
            throw new DeploymentException("Could not restart container: " + result.output());
        }
    }

    public String logs(String id) {
        Deployment deployment = load(id);
        ProcessResult result = execute(() -> dockerService.logs(deployment));
        if (!result.success()) {
            throw new DeploymentException("Could not read logs: " + result.output());
        }
        return result.output().isEmpty() ? "No log output yet." : result.output();
    }

    public Set<String> envKeys(String id) {
        try {
            return envFileWriter.read(deploymentDirectory(id).resolve(".env")).keySet();
        } catch (IOException e) {
            throw new DeploymentException("Could not read environment variables", e);
        }
    }

    public Map<String, String> env(String id) {
        try {
            return envFileWriter.read(deploymentDirectory(id).resolve(".env"));
        } catch (IOException e) {
            throw new DeploymentException("Could not read environment variables", e);
        }
    }

    public void updateEnv(String id, Map<String, String> env) {
        validator.validateEnv(env);
        Deployment deployment = load(id);
        Path envFile = deploymentDirectory(id).resolve(".env");
        try {
            envFileWriter.write(envFile, env);
        } catch (IOException e) {
            throw new DeploymentException("Could not write environment variables", e);
        }

        ProcessResult recreated = execute(() -> dockerService.recreate(deployment));
        if (!recreated.success()) {
            repository.updateResult(id, DeploymentStatus.RUN_FAILED, deployment.getBuildLog(), errorText(recreated));
            throw new DeploymentException("Could not recreate container with new env: " + recreated.output());
        }
        repository.updateResult(id, DeploymentStatus.RUNNING, deployment.getBuildLog(), "");
    }

    public void delete(String id) {
        Deployment deployment = load(id);
        repository.updateStatus(id, DeploymentStatus.DELETING);

        ProcessResult removed = execute(() -> dockerService.down(deployment));
        if (!removed.success()) {
            throw cleanupFailed(id, deployment, "Could not remove compose resources: " + removed.output());
        }

        try {
            FileCleaner.deleteRecursively(deploymentDirectory(id));
        } catch (IOException e) {
            throw cleanupFailed(id, deployment, "Could not delete deployment files: " + e.getMessage());
        }
        repository.deleteById(id);
    }

    private DeploymentException cleanupFailed(String id, Deployment deployment, String message) {
        repository.updateResult(id, deployment.getStatus(), deployment.getBuildLog(), message);
        return new DeploymentException(message);
    }

    private void cleanup(Path directory, Exception original) {
        try {
            FileCleaner.deleteRecursively(directory);
        } catch (IOException | RuntimeException cleanupError) {
            original.addSuppressed(cleanupError);
        }
    }

    private Deployment reconcile(Deployment deployment) {
        if (deployment.getStatus().equals(DeploymentStatus.BUILD_FAILED)
                || deployment.getStatus().equals(DeploymentStatus.RUN_FAILED)
                || deployment.getStatus().equals(DeploymentStatus.DELETING)) {
            return deployment;
        }
        try {
            Optional<String> liveStatus = dockerService.inspectStatus(deployment);
            if (liveStatus.isEmpty()) {
                if (!deployment.getStatus().equals(DeploymentStatus.MISSING)
                        && !deployment.getStatus().equals(DeploymentStatus.BUILDING)) {
                    repository.updateStatus(deployment.getId(), DeploymentStatus.MISSING);
                    deployment.setStatus(DeploymentStatus.MISSING);
                }
                return deployment;
            }
            String mapped = switch (liveStatus.get()) {
                case "running" -> DeploymentStatus.RUNNING;
                case "exited", "created", "dead", "paused", "removing" -> DeploymentStatus.STOPPED;
                default -> deployment.getStatus();
            };
            if (!mapped.equals(deployment.getStatus())) {
                repository.updateStatus(deployment.getId(), mapped);
                deployment.setStatus(mapped);
            }
        } catch (ProcessException e) {
            String message = e.getMessage() + " " + e.getOutput();
            repository.updateLastError(deployment.getId(), message);
            deployment.setLastError(message);
        }
        return deployment;
    }

    private ProcessResult execute(Supplier<ProcessResult> action) {
        try {
            return action.get();
        } catch (ProcessException e) {
            return new ProcessResult(-1, e.getMessage() + "\n" + e.getOutput());
        }
    }

    private String errorText(ProcessResult result) {
        String output = result.output().trim();
        return output.isEmpty() ? "Docker command failed with exit code " + result.exitCode() : output;
    }

    private Deployment load(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new DeploymentNotFoundException(id));
    }

    private Path deploymentDirectory(String id) {
        return DeploymentPaths.directory(properties, id);
    }
}
