package com.example.shpaas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockMultipartFile;

import com.example.shpaas.domain.Deployment;
import com.example.shpaas.domain.DeploymentStatus;
import com.example.shpaas.dto.CreateDeploymentRequest;
import com.example.shpaas.repo.DeploymentRepository;
import com.example.shpaas.service.DeploymentService;
import com.example.shpaas.service.FileCleaner;
import com.example.shpaas.service.ProcessResult;
import com.example.shpaas.service.ProcessRunner;

@SpringBootTest(properties = {"shpaas.data-dir=target/it-data", "shpaas.host-data-dir=target/it-data",
        "shpaas.app-domain=shpaas.test", "shpaas.tcp-echo.port=0", "shpaas.agent-port=0",
        "shpaas.reconcile-initial-delay-ms=3600000"})
class DeploymentFlowTest {

    @Autowired
    private DeploymentService deploymentService;

    @Autowired
    private DeploymentRepository repository;

    @MockBean
    private ProcessRunner processRunner;

    private boolean failBuild;

    @BeforeEach
    void resetState() throws Exception {
        for (Deployment deployment : repository.findAll()) {
            repository.deleteById(deployment.getId());
        }
        FileCleaner.deleteRecursively(Path.of("target/it-data/deployments"));
        failBuild = false;
        when(processRunner.run(anyList())).thenAnswer(invocation -> {
            List<String> command = invocation.getArgument(0);
            if (command.contains("build")) {
                return failBuild ? new ProcessResult(1, "docker build failed")
                        : new ProcessResult(0, "build ok");
            }
            if (command.contains("ps")) {
                return new ProcessResult(0, "[{\"State\":\"running\"}]");
            }
            return new ProcessResult(0, "ok");
        });
    }

    @Test
    void createsRunsAndDeletesDeployment() throws Exception {
        Deployment deployment = deploymentService.create(
                new CreateDeploymentRequest("demo-app", 80, Map.of("GREETING", "hello")), archive());

        assertEquals(DeploymentStatus.RUNNING, deployment.getStatus());
        assertTrue(Files.isRegularFile(Path.of("target/it-data/deployments", deployment.getId(), "source/Dockerfile")));
        String composeYaml = Files.readString(
                Path.of("target/it-data/deployments", deployment.getId(), "compose.yml"));
        assertTrue(composeYaml.contains("container_name: 'shpaas-" + deployment.getId() + "'"));
        assertTrue(composeYaml.contains(
                "traefik.http.routers.shpaas-" + deployment.getId() + ".rule=Host(`demo-app.shpaas.test`)"));
        assertTrue(composeYaml.contains("traefik.http.services.shpaas-" + deployment.getId()
                + ".loadbalancer.server.port=80"));
        assertFalse(composeYaml.contains("ports:"));
        assertEquals(Map.of("GREETING", "hello"), deploymentService.env(deployment.getId()));

        deploymentService.delete(deployment.getId());

        assertTrue(repository.findById(deployment.getId()).isEmpty());
        assertFalse(Files.exists(Path.of("target/it-data/deployments", deployment.getId())));
    }

    @Test
    void buildFailureKeepsMetadataAndNextDeployStillWorks() throws Exception {
        failBuild = true;
        Deployment failed = deploymentService.create(
                new CreateDeploymentRequest("failed-app", 80, Map.of()), archive());

        assertEquals(DeploymentStatus.BUILD_FAILED, failed.getStatus());
        assertTrue(failed.getBuildLog().contains("docker build failed"));

        failBuild = false;
        Deployment next = deploymentService.create(
                new CreateDeploymentRequest("next-app", 80, Map.of()), archive());

        assertEquals(DeploymentStatus.RUNNING, next.getStatus());
    }

    private MockMultipartFile archive() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("Dockerfile"));
            zip.write("FROM scratch\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return new MockMultipartFile("archive", "app.zip", "application/zip", bytes.toByteArray());
    }
}
