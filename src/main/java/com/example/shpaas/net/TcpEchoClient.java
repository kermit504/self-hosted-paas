package com.example.shpaas.net;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public final class TcpEchoClient {

    private TcpEchoClient() {
    }

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 4100;
        String message = args.length > 2 ? args[2] : "hello from tcp client";
        byte[] payload = message.getBytes(StandardCharsets.UTF_8);

        try (Socket socket = new Socket(host, port)) {
            socket.setSoTimeout(10_000);
            OutputStream output = socket.getOutputStream();
            output.write(payload);
            output.flush();

            InputStream input = socket.getInputStream();
            byte[] response = input.readNBytes(payload.length);
            System.out.println(new String(response, StandardCharsets.UTF_8));
        }
    }
}
