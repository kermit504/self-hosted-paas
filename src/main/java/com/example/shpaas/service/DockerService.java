package com.example.shpaas.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class DockerService {

    private final ProcessRunner runner;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public DockerService(ProcessRunner runner, AppProperties properties, ObjectMapper objectMapper) {
        this.runner = runner;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public ProcessResult build(Deployment deployment) {
        return runner.run(composeCommand(deployment, "build", "app"));
    }

    public ProcessResult up(Deployment deployment) {
        return runner.run(composeCommand(deployment, "up", "-d", "app"));
    }

    public ProcessResult recreate(Deployment deployment) {
        return runner.run(composeCommand(deployment, "up", "-d", "--force-recreate", "app"));
    }

    public ProcessResult start(Deployment deployment) {
        return runner.run(composeCommand(deployment, "up", "-d", "app"));
    }

    public ProcessResult stop(Deployment deployment) {
        return runner.run(composeCommand(deployment, "stop", "app"));
    }

    public ProcessResult restart(Deployment deployment) {
        return runner.run(composeCommand(deployment, "up", "-d", "--force-recreate", "app"));
    }

    public ProcessResult logs(Deployment deployment) {
        return runner.run(composeCommand(deployment, "logs", "--tail",
                String.valueOf(properties.getLogTailLines()), "--timestamps", "app"));
    }

    public Optional<String> inspectStatus(Deployment deployment) {
        ProcessResult result = runner.run(composeCommand(deployment, "ps", "--format", "json", "app"));
        String output = result.output().trim();
        if (!result.success()) {
            if (output.isEmpty() || output.contains("no such") || output.contains("not found")) {
                return Optional.empty();
            }
            throw new ProcessException("Could not inspect compose status", output, null);
        }
        if (output.isEmpty() || output.equals("[]")) {
            return Optional.empty();
        }
        try {
            if (output.startsWith("[")) {
                JsonNode entries = objectMapper.readTree(output);
                if (entries.isEmpty()) {
                    return Optional.empty();
                }
                return Optional.of(entries.get(0).path("State").asText());
            }
            for (String line : output.split("\\R")) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode entry = objectMapper.readTree(line);
                if (entry.hasNonNull("State")) {
                    return Optional.of(entry.path("State").asText());
                }
            }
        } catch (JsonProcessingException e) {
            throw new ProcessException("Could not parse compose status", output, e);
        }
        throw new ProcessException("Could not parse compose status", output, null);
    }

    public ProcessResult down(Deployment deployment) {
        return runner.run(composeCommand(deployment, "down", "--rmi", "all", "--remove-orphans"));
    }

    private List<String> composeCommand(Deployment deployment, String... arguments) {
        List<String> command = new ArrayList<>();
        command.add("docker");
        command.add("compose");
        command.add("--file");
        command.add(DeploymentPaths.composeFile(properties, deployment.getId()).toString());
        command.add("--project-name");
        command.add(deployment.getContainerName());
        command.addAll(Arrays.asList(arguments));
        return command;
    }
}
