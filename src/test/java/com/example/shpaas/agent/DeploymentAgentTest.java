package com.example.shpaas.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.service.ProcessResult;
import com.example.shpaas.service.ProcessRunner;
import com.example.shpaas.service.TcpDeploymentClient;

class DeploymentAgentTest {

    @Test
    void clientAndServerExchangeCommandAndResultOverTcp() throws Exception {
        AtomicReference<List<String>> received = new AtomicReference<>();
        ProcessRunner runner = command -> {
            received.set(List.copyOf(command));
            return new ProcessResult(0, "build ok");
        };
        DeploymentAgent agent = new DeploymentAgent(agentProperties(), runner);
        agent.start();
        try {
            TcpDeploymentClient client = new TcpDeploymentClient(clientProperties(agent.getPort()));
            ProcessResult result = client.run(List.of("docker", "compose", "build", "app"));

            assertEquals(0, result.exitCode());
            assertEquals("build ok", result.output());
            assertEquals(List.of("docker", "compose", "build", "app"), received.get());
        } finally {
            agent.stop();
        }
    }

    @Test
    void rejectsCommandsThatAreNotDockerCompose() throws Exception {
        DeploymentAgent agent = new DeploymentAgent(agentProperties(), command -> {
            throw new AssertionError("Disallowed command must not run");
        });
        agent.start();
        try {
            TcpDeploymentClient client = new TcpDeploymentClient(clientProperties(agent.getPort()));
            ProcessResult result = client.run(List.of("rm", "-rf", "/"));

            assertEquals(-1, result.exitCode());
            assertTrue(result.output().contains("Command not allowed"));
        } finally {
            agent.stop();
        }
    }

    private AppProperties agentProperties() {
        AppProperties properties = new AppProperties();
        properties.setAgentHost("127.0.0.1");
        properties.setAgentPort(0);
        return properties;
    }

    private AppProperties clientProperties(int port) {
        AppProperties properties = new AppProperties();
        properties.setAgentHost("127.0.0.1");
        properties.setAgentPort(port);
        properties.setProcessTimeout(Duration.ofSeconds(10));
        return properties;
    }
}
