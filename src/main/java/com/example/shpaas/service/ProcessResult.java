package com.example.shpaas.service;

public record ProcessResult(int exitCode, String output) {

    public boolean success() {
        return exitCode == 0;
    }
}
