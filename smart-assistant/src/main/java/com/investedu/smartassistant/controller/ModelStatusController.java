package com.investedu.smartassistant.controller;

import com.investedu.smartassistant.monitoring.ModelUsageService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class ModelStatusController {
    private final ModelUsageService usage;

    public ModelStatusController(ModelUsageService usage) { this.usage = usage; }

    @GetMapping("/api/chat/status")
    public ResponseEntity<Map<String, Object>> chatStatus() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(usage.publicStatus());
    }

    @GetMapping("/api/admin/model/status")
    public ResponseEntity<Map<String, Object>> adminStatus() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(usage.adminStatus());
    }
}
