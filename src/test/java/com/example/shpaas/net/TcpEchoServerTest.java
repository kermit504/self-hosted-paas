package com.example.shpaas.net;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class TcpEchoServerTest {

    @Test
    void echoesWhatClientWrites() throws Exception {
        TcpEchoServer server = new TcpEchoServer(0);
        server.start();
        try (Socket socket = new Socket("127.0.0.1", server.getPort())) {
            socket.setSoTimeout(5_000);
            String message = "socket read/write works";
            byte[] payload = message.getBytes(StandardCharsets.UTF_8);

            OutputStream output = socket.getOutputStream();
            output.write(payload);
            output.flush();

            InputStream input = socket.getInputStream();
            byte[] response = input.readNBytes(payload.length);

            assertEquals(message, new String(response, StandardCharsets.UTF_8));
        } finally {
            server.stop();
        }
    }
}
