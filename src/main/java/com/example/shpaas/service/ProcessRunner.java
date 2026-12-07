package com.example.shpaas.service;

import java.util.List;

public interface ProcessRunner {

    ProcessResult run(List<String> command);
}
