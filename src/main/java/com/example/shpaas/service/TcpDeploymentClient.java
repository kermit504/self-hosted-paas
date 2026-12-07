package com.example.shpaas.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

import org.springframework.stereotype.Component;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.net.SocketProtocol;

@Component
public class TcpDeploymentClient implements ProcessRunner {

    private static final int CONNECT_TIMEOUT_MILLIS = 5000;
    private static final int MAX_RESPONSE_BYTES = 1_000_000;

    private final AppProperties properties;

    public TcpDeploymentClient(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public ProcessResult run(List<String> command) {
        if (command == null || command.isEmpty()) {
            throw new ProcessException("Cannot send an empty deployment command", "", null);
        }
        try (Socket socket = socket()) {
            connect(socket);
            send(socket, command);
            return recv(socket);
        } catch (IOException e) {
            throw new ProcessException("Could not talk to deployment agent", "", e);
        }
    }

    private Socket socket() {
        return new Socket();
    }

    private void connect(Socket socket) throws IOException {
        socket.connect(new InetSocketAddress(properties.getAgentHost(), properties.getAgentPort()),
                CONNECT_TIMEOUT_MILLIS);
        socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE,
                properties.getProcessTimeout().plusSeconds(30).toMillis()));
    }

    private void send(Socket socket, List<String> command) throws IOException {
        OutputStream output = socket.getOutputStream();
        SocketProtocol.sendInt(output, command.size());
        for (String argument : command) {
            SocketProtocol.sendString(output, argument);
        }
    }

    private ProcessResult recv(Socket socket) throws IOException {
        InputStream input = socket.getInputStream();
        int exitCode = SocketProtocol.recvInt(input);
        String outputText = SocketProtocol.recvString(input, MAX_RESPONSE_BYTES);
        return new ProcessResult(exitCode, outputText);
    }
}
