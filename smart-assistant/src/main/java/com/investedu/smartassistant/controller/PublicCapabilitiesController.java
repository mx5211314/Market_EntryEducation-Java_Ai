package com.investedu.smartassistant.controller;

import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
public class PublicCapabilitiesController {
    private final Environment env;
    public PublicCapabilitiesController(Environment env) { this.env = env; }
    @GetMapping("/api/public/capabilities")
    public Map<String, Boolean> capabilities() {
        return Map.of("githubLogin", configured("github.client-id") && configured("github.client-secret"));
    }
    private boolean configured(String name) {
        String value = env.getProperty(name, "");
        return !value.isBlank() && !value.startsWith("your-") && !value.startsWith("test-");
    }
}
