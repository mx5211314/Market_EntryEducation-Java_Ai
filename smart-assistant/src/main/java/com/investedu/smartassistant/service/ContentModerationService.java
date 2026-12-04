package com.investedu.smartassistant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.investedu.smartassistant.entity.*;
import com.investedu.smartassistant.mapper.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;

/** 人工审核与日志同事务提交，并校验管理员看到的内容版本。 */
@Service
public class ContentModerationService {
    private final DiaryMapper diaryMapper;
    private final ChatMessageMapper messageMapper;
    private final ContentAuditLogMapper logMapper;
    private final ObjectMapper json;

    public ContentModerationService(DiaryMapper diaryMapper, ChatMessageMapper messageMapper,
                                    ContentAuditLogMapper logMapper, ObjectMapper json) {
        this.diaryMapper = diaryMapper;
        this.messageMapper = messageMapper;
        this.logMapper = logMapper;
        this.json = json;
    }

    public IPage<Map<String, Object>> diaries(int pageNum, int pageSize, Integer auditStatus) {
        validatePage(pageNum, pageSize);
        QueryWrapper<Diary> query = new QueryWrapper<>();
        applyStatus(query, auditStatus);
        query.orderByDesc("created_at", "id");
        return diaryMapper.selectPage(new Page<>(pageNum, pageSize), query).convert(this::entry);
    }

    public IPage<Map<String, Object>> messages(int pageNum, int pageSize, Integer auditStatus) {
        validatePage(pageNum, pageSize);
        QueryWrapper<ChatMessage> query = new QueryWrapper<>();
        applyStatus(query, auditStatus);
        query.orderByDesc("created_at", "id");
        return messageMapper.selectPage(new Page<>(pageNum, pageSize), query).convert(this::entry);
    }

    public IPage<ContentAuditLog> history(String type, Long id, int pageNum, int pageSize) {
        validatePage(pageNum, pageSize);
        validateType(type);
        if (id == null || id < 1) throw badRequest("内容编号无效");
        return logMapper.selectPage(new Page<>(pageNum, pageSize), new QueryWrapper<ContentAuditLog>()
                .eq("content_type", type).eq("content_id", id).orderByDesc("id"));
    }

    @Transactional
    public Map<String, Object> decide(String type, Long id, String action, String reason,
                                       String expectedVersion, Long adminId) {
        validateType(type);
        if (id == null || id < 1 || adminId == null) throw badRequest("审核身份或内容编号无效");
        if (!("approve".equals(action) || "reject".equals(action))) throw badRequest("审核操作无效");
        reason = reason == null ? "" : reason.trim();
        if (reason.length() > 500) throw badRequest("审核原因不能超过 500 个字符");
        if ("reject".equals(action) && reason.isBlank()) throw badRequest("驳回时必须填写原因");
        if (expectedVersion == null || !expectedVersion.matches("[0-9a-f]{64}"))
            throw badRequest("请刷新审核列表后重新操作");

        Object record = "diary".equals(type) ? diaryMapper.lockForAudit(id) : messageMapper.lockForAudit(id);
        if (record == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "内容不存在或已删除");
        String snapshot = snapshot(record);
        if (!version(snapshot).equals(expectedVersion))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "内容或审核状态已变化，请刷新并重新查看后审核");

        int status = "approve".equals(action) ? 1 : 2;
        LocalDateTime now = LocalDateTime.now();
        ContentAuditLog log = new ContentAuditLog();
        log.setContentType(type);
        log.setContentId(id);
        log.setAction(action);
        log.setReason(reason);
        log.setAuditStatus(status);
        log.setAuditBy(adminId);
        log.setAuditAt(now);
        log.setContentVersion(expectedVersion);
        log.setContentSnapshot(snapshot);
        if (record instanceof Diary diary) {
            log.setOwnerId(diary.getUserId());
            log.setPreviousStatus(diary.getAuditStatus() == null ? 0 : diary.getAuditStatus());
            diaryMapper.update(null, new UpdateWrapper<Diary>().eq("id", id)
                    .set("audit_status", status).set("audit_reason", reason)
                    .set("audit_at", now).set("audit_by", adminId));
        } else {
            ChatMessage message = (ChatMessage) record;
            log.setOwnerId(message.getUserId());
            log.setPreviousStatus(message.getAuditStatus() == null ? 0 : message.getAuditStatus());
            messageMapper.update(null, new UpdateWrapper<ChatMessage>().eq("id", id)
                    .set("audit_status", status).set("audit_reason", reason)
                    .set("audit_at", now).set("audit_by", adminId));
        }
        logMapper.insert(log);
        return Map.of("success", true, "auditStatus", status, "auditLogId", log.getId());
    }

    private Map<String, Object> entry(Object record) {
        Map<String, Object> row = json.convertValue(record, new TypeReference<>() {});
        row.put("contentVersion", version(snapshot(record)));
        return row;
    }

    private String snapshot(Object record) {
        try {
            return json.writeValueAsString(record);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("无法记录审核内容快照", error);
        }
    }

    private String version(String snapshot) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private <T> void applyStatus(QueryWrapper<T> query, Integer status) {
        if (status == null) return;
        if (status < 0 || status > 2) throw badRequest("审核状态无效");
        if (status == 0) query.and(q -> q.isNull("audit_status").or().eq("audit_status", 0));
        else query.eq("audit_status", status);
    }

    private void validateType(String type) {
        if (!("diary".equals(type) || "chat".equals(type))) throw badRequest("内容类型无效");
    }

    private void validatePage(int pageNum, int pageSize) {
        if (pageNum < 1 || pageSize < 1 || pageSize > 100) throw badRequest("分页参数无效");
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
