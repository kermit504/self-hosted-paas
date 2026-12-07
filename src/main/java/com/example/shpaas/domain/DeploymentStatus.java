package com.example.shpaas.domain;

public final class DeploymentStatus {

    public static final String BUILDING = "building";
    public static final String RUNNING = "running";
    public static final String STOPPED = "stopped";
    public static final String BUILD_FAILED = "build_failed";
    public static final String RUN_FAILED = "run_failed";
    public static final String MISSING = "missing";
    public static final String DELETING = "deleting";

    private DeploymentStatus() {
    }
}
