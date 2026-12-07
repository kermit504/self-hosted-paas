package com.example.shpaas.service;

public class ProcessException extends RuntimeException {

    private final String output;

    public ProcessException(String message, String output, Throwable cause) {
        super(message, cause);
        this.output = output == null ? "" : output;
    }

    public String getOutput() {
        return output;
    }
}
