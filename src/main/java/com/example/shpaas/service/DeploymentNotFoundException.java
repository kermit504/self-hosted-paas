package com.example.shpaas.service;

public class DeploymentNotFoundException extends RuntimeException {

    public DeploymentNotFoundException(String id) {
        super("Deployment not found: " + id);
    }
}
