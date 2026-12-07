package com.example.shpaas.dto;

import java.util.Map;

public record CreateDeploymentRequest(String name, int containerPort, Map<String, String> env) {
}
