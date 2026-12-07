package com.example.shpaas.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;
import com.example.shpaas.domain.DeploymentStatus;
import com.fasterxml.jackson.databind.ObjectMapper;

class DockerServiceTest {

    private static final String ID = "11111111-1111-1111-1111-111111111111";
    private static final String COMPOSE_FILE = "/tmp/shpaas/deployments/" + ID + "/compose.yml";
    private static final List<String> PREFIX = List.of("docker", "compose", "--file", COMPOSE_FILE,
            "--project-name", "shpaas-" + ID);

    private final RecordingRunner runner = new RecordingRunner();
    private final DockerService service = createService();

    @Test
    void buildsExactComposeArgumentLists() {
        service.build(deployment());
        service.up(deployment());
        service.recreate(deployment());
        service.start(deployment());
        service.stop(deployment());
        service.restart(deployment());
        service.logs(deployment());
        service.down(deployment());

        List<List<String>> commands = runner.commands;
        assertEquals(8, commands.size());
        assertEquals(expected("build", "app"), commands.get(0));
        assertEquals(expected("up", "-d", "app"), commands.get(1));
        assertEquals(expected("up", "-d", "--force-recreate", "app"), commands.get(2));
        assertEquals(expected("up", "-d", "app"), commands.get(3));
        assertEquals(expected("stop", "app"), commands.get(4));
        assertEquals(expected("up", "-d", "--force-recreate", "app"), commands.get(5));
        assertEquals(expected("logs", "--tail", "500", "--timestamps", "app"), commands.get(6));
        assertEquals(expected("down", "--rmi", "all", "--remove-orphans"), commands.get(7));
    }

    @Test
    void parsesComposeStatusFromJsonArray() {
        runner.result = new ProcessResult(0, "[{\"Name\":\"shpaas-" + ID + "\",\"State\":\"running\"}]");

        assertEquals("running", service.inspectStatus(deployment()).orElseThrow());
        assertEquals(expected("ps", "--format", "json", "app"), runner.commands.get(0));
    }

    @Test
    void parsesComposeStatusFromJsonLines() {
        runner.result = new ProcessResult(0, "{\"Name\":\"app\",\"State\":\"exited\"}\n");

        assertEquals("exited", service.inspectStatus(deployment()).orElseThrow());
    }

    @Test
    void treatsEmptyComposeStatusAsMissing() {
        runner.result = new ProcessResult(0, "[]\n");
        assertTrue(service.inspectStatus(deployment()).isEmpty());

        runner.result = new ProcessResult(1, "no such service: app");
        assertTrue(service.inspectStatus(deployment()).isEmpty());
    }

    @Test
    void surfacesDockerAccessErrors() {
        runner.result = new ProcessResult(1, "permission denied while trying to connect to the Docker API");

        assertThrows(ProcessException.class, () -> service.inspectStatus(deployment()));
    }

    private DockerService createService() {
        AppProperties properties = new AppProperties();
        properties.setDataDir(Path.of("/tmp/shpaas"));
        properties.setHostDataDir(Path.of("/tmp/shpaas"));
        return new DockerService(runner, properties, new ObjectMapper());
    }

    private Deployment deployment() {
        Instant now = Instant.now();
        return new Deployment(ID, "demo", DeploymentStatus.RUNNING, 80, 0, now, now, "", "");
    }

    private List<String> expected(String... arguments) {
        List<String> command = new ArrayList<>(PREFIX);
        command.addAll(Arrays.asList(arguments));
        return command;
    }

    private static class RecordingRunner implements ProcessRunner {

        private final List<List<String>> commands = new ArrayList<>();
        private ProcessResult result = new ProcessResult(0, "ok");

        @Override
        public ProcessResult run(List<String> command) {
            commands.add(List.copyOf(command));
            return result;
        }
    }
}
