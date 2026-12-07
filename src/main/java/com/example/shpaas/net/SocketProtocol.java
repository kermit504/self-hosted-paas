package com.example.shpaas.net;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class SocketProtocol {

    private SocketProtocol() {
    }

    public static void sendInt(OutputStream output, int value) throws IOException {
        output.write((value >>> 24) & 0xFF);
        output.write((value >>> 16) & 0xFF);
        output.write((value >>> 8) & 0xFF);
        output.write(value & 0xFF);
        output.flush();
    }

    public static int recvInt(InputStream input) throws IOException {
        byte[] bytes = recvFully(input, 4);
        return ((bytes[0] & 0xFF) << 24)
                | ((bytes[1] & 0xFF) << 16)
                | ((bytes[2] & 0xFF) << 8)
                | (bytes[3] & 0xFF);
    }

    public static void sendString(OutputStream output, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        sendInt(output, bytes.length);
        output.write(bytes);
        output.flush();
    }

    public static String recvString(InputStream input, int maxBytes) throws IOException {
        int length = recvInt(input);
        if (length < 0 || length > maxBytes) {
            throw new IOException("Invalid string length: " + length);
        }
        byte[] bytes = recvFully(input, length);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static byte[] recvFully(InputStream input, int length) throws IOException {
        byte[] buffer = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = input.read(buffer, offset, length - offset);
            if (read == -1) {
                throw new EOFException("Connection closed while reading " + length + " bytes");
            }
            offset += read;
        }
        return buffer;
    }
}
