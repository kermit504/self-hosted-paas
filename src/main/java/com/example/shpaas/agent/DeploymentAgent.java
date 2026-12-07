package com.example.shpaas.agent;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.net.SocketProtocol;
import com.example.shpaas.service.ProcessException;
import com.example.shpaas.service.ProcessResult;
import com.example.shpaas.service.ProcessRunner;
import com.example.shpaas.service.SystemProcessRunner;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

@Component
public class DeploymentAgent {

    private static final Logger log = LoggerFactory.getLogger(DeploymentAgent.class);
    private static final int MAX_ARGUMENTS = 64;
    private static final int MAX_ARGUMENT_BYTES = 8192;
    private static final int REQUEST_READ_TIMEOUT_MILLIS = 30_000;

    private final AppProperties properties;
    private final ProcessRunner runner;
    private ServerSocket serverSocket;
    private ExecutorService clients;
    private Thread acceptThread;
    private volatile boolean running;

    @Autowired
    public DeploymentAgent(AppProperties properties) {
        this(properties, new SystemProcessRunner(properties));
    }

    DeploymentAgent(AppProperties properties, ProcessRunner runner) {
        this.properties = properties;
        this.runner = runner;
    }

    @PostConstruct
    public void start() throws IOException {
        if (running) {
            return;
        }
        ServerSocket socket = socket();
        bind(socket);
        this.serverSocket = socket;
        listen(socket);
        log.info("Deployment agent listening on {}:{}", properties.getAgentHost(), socket.getLocalPort());
    }

    private ServerSocket socket() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        return socket;
    }

    private void bind(ServerSocket socket) throws IOException {
        socket.bind(new InetSocketAddress(properties.getAgentHost(), properties.getAgentPort()));
    }

    private void listen(ServerSocket socket) {
        this.clients = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "deployment-agent-client");
            thread.setDaemon(true);
            return thread;
        });
        this.running = true;
        this.acceptThread = new Thread(this::acceptLoop, "deployment-agent-accept");
        this.acceptThread.setDaemon(true);
        this.acceptThread.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = accept();
                clients.submit(() -> handleClient(client));
            } catch (IOException e) {
                if (running) {
                    log.warn("Deployment agent accept failed: {}", e.getMessage());
                }
            }
        }
    }

    private Socket accept() throws IOException {
        return serverSocket.accept();
    }

    private void handleClient(Socket client) {
        try (client) {
            client.setSoTimeout(REQUEST_READ_TIMEOUT_MILLIS);
            InputStream input = client.getInputStream();
            OutputStream output = client.getOutputStream();
            List<String> command = recvRequest(input);
            ProcessResult result = execute(command);
            sendResponse(output, result);
        } catch (Exception e) {
            log.warn("Deployment agent request failed: {}", e.getMessage());
        }
    }

    private List<String> recvRequest(InputStream input) throws IOException {
        int count = SocketProtocol.recvInt(input);
        if (count < 1 || count > MAX_ARGUMENTS) {
            throw new IOException("Invalid command argument count: " + count);
        }
        List<String> command = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            command.add(SocketProtocol.recvString(input, MAX_ARGUMENT_BYTES));
        }
        return command;
    }

    private ProcessResult execute(List<String> command) {
        if (command.size() < 2 || !"docker".equals(command.get(0)) || !"compose".equals(command.get(1))) {
            return new ProcessResult(-1, "Command not allowed: only docker compose commands are supported");
        }
        logCommand(command);
        try {
            return runner.run(command);
        } catch (ProcessException e) {
            return new ProcessResult(-1, e.getMessage() + "\n" + e.getOutput());
        } catch (RuntimeException e) {
            return new ProcessResult(-1, "Deployment command failed: " + e.getMessage());
        }
    }

    private void logCommand(List<String> command) {
        String message = String.join(" ", command);
        int projectNameIndex = command.indexOf("--project-name");
        String action = projectNameIndex >= 0 && projectNameIndex + 2 < command.size()
                ? command.get(projectNameIndex + 2)
                : "";
        if ("ps".equals(action) || "logs".equals(action)) {
            log.debug("Deployment agent executing: {}", message);
        } else {
            log.info("Deployment agent executing: {}", message);
        }
    }

    private void sendResponse(OutputStream output, ProcessResult result) throws IOException {
        String text = result.output() == null ? "" : result.output();
        SocketProtocol.sendInt(output, result.exitCode());
        SocketProtocol.sendString(output, text);
    }

    public int getPort() {
        ServerSocket socket = serverSocket;
        return socket == null ? -1 : socket.getLocalPort();
    }

    @PreDestroy
    public void stop() {
        running = false;
        close(serverSocket);
        if (clients != null) {
            clients.shutdownNow();
            try {
                clients.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void close(ServerSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException e) {
            log.debug("Deployment agent close failed: {}", e.getMessage());
        }
    }
}
