package com.investedu.smartassistant.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.investedu.smartassistant.entity.ContentAuditLog;
import com.investedu.smartassistant.service.ContentModerationService;
import com.investedu.smartassistant.util.AuthContext;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class ContentAuditController {
    private final ContentModerationService moderation;
    private final AuthContext auth;

    public ContentAuditController(ContentModerationService moderation, AuthContext auth) {
        this.moderation = moderation;
        this.auth = auth;
    }

    @GetMapping("/diary/list")
    public IPage<Map<String, Object>> diaries(@RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) Integer auditStatus) {
        auth.requireAdmin();
        return moderation.diaries(pageNum, pageSize, auditStatus);
    }

    @GetMapping("/chat/list")
    public IPage<Map<String, Object>> messages(@RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) Integer auditStatus) {
        auth.requireAdmin();
        return moderation.messages(pageNum, pageSize, auditStatus);
    }

    public record Decision(String action, String reason, String contentVersion) {}

    @PutMapping("/{type:diary|chat}/{id}/audit")
    public Map<String, Object> decide(@PathVariable String type, @PathVariable Long id, @RequestBody Decision decision) {
        Long adminId = auth.requireAdmin().getId();
        return moderation.decide(type, id, decision.action(), decision.reason(), decision.contentVersion(), adminId);
    }

    @GetMapping("/content-audit/logs")
    public IPage<ContentAuditLog> history(@RequestParam String contentType, @RequestParam Long contentId,
            @RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "20") int pageSize) {
        auth.requireAdmin();
        return moderation.history(contentType, contentId, pageNum, pageSize);
    }
}
