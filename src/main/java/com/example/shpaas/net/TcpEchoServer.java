package com.example.shpaas.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

@Component
public class TcpEchoServer {

    private static final Logger log = LoggerFactory.getLogger(TcpEchoServer.class);

    private final int configuredPort;
    private ServerSocket serverSocket;
    private ExecutorService clients;
    private Thread acceptThread;
    private volatile boolean running;

    public TcpEchoServer(@Value("${shpaas.tcp-echo.port:4100}") int configuredPort) {
        this.configuredPort = configuredPort;
    }

    @PostConstruct
    public void start() throws IOException {
        if (running) {
            return;
        }
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(configuredPort));
        this.serverSocket = socket;
        this.clients = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "tcp-echo-client");
            thread.setDaemon(true);
            return thread;
        });
        this.running = true;
        this.acceptThread = new Thread(this::acceptLoop, "tcp-echo-accept");
        this.acceptThread.setDaemon(true);
        this.acceptThread.start();
        log.info("TCP echo server listening on port {}", socket.getLocalPort());
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                clients.submit(() -> handleClient(client));
            } catch (IOException e) {
                if (running) {
                    log.warn("TCP echo accept failed: {}", e.getMessage());
                }
            }
        }
    }

    private void handleClient(Socket client) {
        try (client) {
            client.setSoTimeout(30_000);
            InputStream input = client.getInputStream();
            OutputStream output = client.getOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                output.flush();
            }
        } catch (IOException e) {
            log.debug("TCP echo client disconnected: {}", e.getMessage());
        }
    }

    public int getPort() {
        ServerSocket socket = serverSocket;
        return socket == null ? -1 : socket.getLocalPort();
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                log.debug("TCP echo server close failed: {}", e.getMessage());
            }
        }
        if (clients != null) {
            clients.shutdownNow();
            try {
                clients.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
