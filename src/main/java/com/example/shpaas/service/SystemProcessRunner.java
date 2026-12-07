package com.example.shpaas.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.example.shpaas.config.AppProperties;

public class SystemProcessRunner implements ProcessRunner {

    private static final int MAX_OUTPUT_CHARS = 16000;

    private final AppProperties properties;

    public SystemProcessRunner(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public ProcessResult run(List<String> command) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            Process process = builder.start();
            Future<String> outputFuture = executor.submit(() -> readLimited(process.getInputStream()));
            boolean finished = process.waitFor(properties.getProcessTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new ProcessException("Command timed out: " + command.get(0), awaitOutput(outputFuture), null);
            }
            return new ProcessResult(process.exitValue(), awaitOutput(outputFuture));
        } catch (IOException e) {
            throw new ProcessException("Could not start " + command.get(0), "", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProcessException("Command interrupted: " + command.get(0), "", e);
        } finally {
            executor.shutdownNow();
        }
    }

    private String awaitOutput(Future<String> outputFuture) {
        try {
            return outputFuture.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new ProcessException("Could not read command output", "", e);
        }
    }

    private String readLimited(InputStream input) throws IOException {
        StringBuilder output = new StringBuilder();
        try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                int remaining = MAX_OUTPUT_CHARS - output.length();
                if (remaining > 0) {
                    output.append(buffer, 0, Math.min(read, remaining));
                }
            }
        }
        return output.toString();
    }
}
