package com.investedu.smartassistant.service;

import com.investedu.smartassistant.entity.ChatMessage;
import com.investedu.smartassistant.mapper.ChatMessageMapper;
import com.investedu.smartassistant.mapper.ChatSessionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Collections;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ChatMessageService {

    private final ChatMessageMapper messageMapper;
    private final ContentAuditService auditService;
    private final ChatSessionMapper sessionMapper;

    public ChatMessageService(ChatMessageMapper messageMapper, ContentAuditService auditService,
                               ChatSessionMapper sessionMapper) {
        this.messageMapper = messageMapper;
        this.auditService = auditService;
        this.sessionMapper = sessionMapper;
    }

    /** 保存前自动审核，返回审核结果供前端提示 */
    @Transactional
    public Map<String, Object> saveWithAudit(String sessionId, Long userId, String role, String content, String sourcesJson) {
        // 和删除操作锁定同一会话，避免后台生成结束后向已删除的会话重新写入消息。
        if (sessionMapper.lockByUserIdAndSessionId(userId, sessionId) == null) {
            throw new IllegalStateException("会话不存在或已删除");
        }
        ChatMessage message = new ChatMessage();
        message.setSessionId(sessionId);
        message.setUserId(userId);
        message.setRole(role);
        message.setContent(content);
        message.setSources(sourcesJson);
        message.setCreatedAt(LocalDateTime.now());

        ContentAuditService.AuditResult audit = auditService.preCheckChat(message);
        auditService.applyAuditResult(message, audit);

        messageMapper.insert(message);

        Map<String, Object> result = new HashMap<>();
        result.put("message", message);
        result.put("auditStatus", audit.status);
        result.put("auditReason", audit.reason);
        result.put("blocked", audit.blocked);
        return result;
    }

    // 兼容旧接口
    @Transactional
    public void saveMessage(String sessionId, Long userId, String role, String content) {
        saveWithAudit(sessionId, userId, role, content, null);
    }

    @Transactional
    public void saveMessage(String sessionId, Long userId, String role, String content, String sourcesJson) {
        saveWithAudit(sessionId, userId, role, content, sourcesJson);
    }

    public List<ChatMessage> listMessages(String sessionId) {
        return messageMapper.listBySessionId(sessionId).stream().map(this::visible).toList();
    }

    public record MessagePage(List<ChatMessage> records, boolean hasMore, Long nextBeforeId) {}

    public MessagePage page(String sessionId, Long beforeId, int pageSize) {
        if (pageSize < 1 || pageSize > 100 || (beforeId != null && beforeId < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效，每页须为 1 到 100 条");
        }
        List<ChatMessage> rows = messageMapper.pageBefore(sessionId, beforeId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        List<ChatMessage> records = new ArrayList<>(rows.subList(0, Math.min(pageSize, rows.size())));
        Collections.reverse(records);
        Long cursor = hasMore ? records.get(0).getId() : null;
        return new MessagePage(records.stream().map(this::visible).toList(), hasMore, cursor);
    }

    /** 批量查询会话预览，避免为每个会话读取整段历史。 */
    public Map<String, String> lastMessagePreviews(Long userId) {
        Map<String, String> previews = new HashMap<>();
        for (ChatMessage message : messageMapper.lastByUserId(userId)) {
            previews.put(message.getSessionId(), visible(message).getContent());
        }
        return previews;
    }

    /** 最近 24 条、最多 16000 字符，审核驳回内容不再进入模型。 */
    public List<Map<String, String>> modelHistory(String sessionId) {
        List<Map<String, String>> history = new ArrayList<>();
        int remaining = 16000;
        for (ChatMessage message : messageMapper.recentForModel(sessionId, 24)) {
            String role = message.getRole();
            String content = message.getContent();
            if (!("user".equals(role) || "assistant".equals(role)) || content == null) continue;
            int available = remaining - role.length() - 2;
            if (available <= 0) break;
            String bounded = content.substring(0, Math.min(content.length(), available));
            history.add(Map.of("role", role, "content", bounded));
            remaining -= bounded.length() + role.length() + 2;
            if (bounded.length() < content.length()) break;
        }
        Collections.reverse(history);
        return history;
    }

    private ChatMessage visible(ChatMessage message) {
        if (Integer.valueOf(2).equals(message.getAuditStatus())) {
            message.setContent("该消息已被审核驳回，请调整内容后重新提问。");
            message.setSources(null);
        }
        return message;
    }
}
