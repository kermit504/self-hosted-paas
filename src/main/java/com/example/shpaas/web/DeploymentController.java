package com.example.shpaas.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.example.shpaas.config.AppProperties;
import com.example.shpaas.domain.Deployment;
import com.example.shpaas.domain.DeploymentStatus;
import com.example.shpaas.dto.CreateDeploymentRequest;
import com.example.shpaas.service.DeploymentException;
import com.example.shpaas.service.DeploymentService;
import com.example.shpaas.service.ValidationException;

@Controller
public class DeploymentController {

    private final DeploymentService deploymentService;
    private final AppProperties properties;

    public DeploymentController(DeploymentService deploymentService, AppProperties properties) {
        this.deploymentService = deploymentService;
        this.properties = properties;
    }

    @ModelAttribute("appDomain")
    public String appDomain() {
        return properties.getAppDomain();
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        List<Deployment> deployments = deploymentService.list();
        model.addAttribute("deployments", deployments);
        model.addAttribute("totalDeployments", deployments.size());
        model.addAttribute("runningDeployments", deployments.stream()
                .filter(deployment -> deployment.getStatus().equals(DeploymentStatus.RUNNING))
                .count());
        model.addAttribute("failedDeployments", deployments.stream()
                .filter(deployment -> deployment.getStatus().equals(DeploymentStatus.BUILD_FAILED)
                        || deployment.getStatus().equals(DeploymentStatus.RUN_FAILED)
                        || deployment.getStatus().equals(DeploymentStatus.MISSING))
                .count());
        return "deployments/list";
    }

    @GetMapping("/deployments/new")
    public String newDeploymentForm() {
        return "deployments/new";
    }

    @PostMapping("/deployments")
    public String createDeployment(
            @RequestParam String name,
            @RequestParam int containerPort,
            @RequestParam(name = "archive", required = false) MultipartFile archive,
            @RequestParam(name = "repoUrl", required = false) String repoUrl,
            @RequestParam(name = "envKey", required = false) String[] envKeys,
            @RequestParam(name = "envValue", required = false) String[] envValues,
            RedirectAttributes redirectAttributes) {
        Deployment deployment = deploymentService.create(
                new CreateDeploymentRequest(name, containerPort, readEnv(envKeys, envValues)), archive, repoUrl);
        if (deployment.getStatus().equals(DeploymentStatus.BUILD_FAILED)
                || deployment.getStatus().equals(DeploymentStatus.RUN_FAILED)) {
            redirectAttributes.addFlashAttribute("error", "Deployment failed: " + deployment.getLastError());
        } else {
            redirectAttributes.addFlashAttribute("message", "Deployment created successfully");
        }
        return "redirect:/deployments/" + deployment.getId();
    }

    @GetMapping("/deployments/{id}")
    public String deploymentDetail(@PathVariable String id, Model model) {
        model.addAttribute("deployment", deploymentService.find(id));
        model.addAttribute("envKeys", deploymentService.envKeys(id));
        try {
            model.addAttribute("logs", deploymentService.logs(id));
        } catch (DeploymentException e) {
            model.addAttribute("logs", e.getMessage());
        }
        return "deployments/detail";
    }

    @PostMapping("/deployments/{id}/start")
    public String start(@PathVariable String id, RedirectAttributes redirectAttributes) {
        return lifecycle(id, "started", () -> deploymentService.start(id), redirectAttributes);
    }

    @PostMapping("/deployments/{id}/stop")
    public String stop(@PathVariable String id, RedirectAttributes redirectAttributes) {
        return lifecycle(id, "stopped", () -> deploymentService.stop(id), redirectAttributes);
    }

    @PostMapping("/deployments/{id}/restart")
    public String restart(@PathVariable String id, RedirectAttributes redirectAttributes) {
        return lifecycle(id, "restarted", () -> deploymentService.restart(id), redirectAttributes);
    }

    @GetMapping("/deployments/{id}/env")
    public String editEnv(@PathVariable String id, Model model) {
        model.addAttribute("deployment", deploymentService.find(id));
        model.addAttribute("env", deploymentService.env(id));
        return "deployments/env";
    }

    @PostMapping("/deployments/{id}/env")
    public String saveEnv(@PathVariable String id,
            @RequestParam(name = "envKey", required = false) String[] envKeys,
            @RequestParam(name = "envValue", required = false) String[] envValues,
            RedirectAttributes redirectAttributes) {
        try {
            deploymentService.updateEnv(id, readEnv(envKeys, envValues));
            redirectAttributes.addFlashAttribute("message", "Environment updated; container was recreated");
        } catch (DeploymentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deployments/" + id;
    }

    @PostMapping("/deployments/{id}/delete")
    public String delete(@PathVariable String id, RedirectAttributes redirectAttributes) {
        try {
            deploymentService.delete(id);
            redirectAttributes.addFlashAttribute("message", "Deployment deleted");
            return "redirect:/";
        } catch (DeploymentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/deployments/" + id;
        }
    }

    private String lifecycle(String id, String action, Runnable operation, RedirectAttributes redirectAttributes) {
        try {
            operation.run();
            redirectAttributes.addFlashAttribute("message", "Container " + action);
        } catch (DeploymentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deployments/" + id;
    }

    private Map<String, String> readEnv(String[] keys, String[] values) {
        Map<String, String> env = new LinkedHashMap<>();
        int length = Math.max(keys == null ? 0 : keys.length, values == null ? 0 : values.length);
        for (int i = 0; i < length; i++) {
            String key = keys != null && i < keys.length ? keys[i].trim() : "";
            String value = values != null && i < values.length ? values[i] : "";
            if (key.isEmpty() && value.isEmpty()) {
                continue;
            }
            if (env.containsKey(key)) {
                throw new ValidationException("Duplicate environment key: " + key);
            }
            env.put(key, value);
        }
        return env;
    }
}
