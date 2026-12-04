package com.investedu.smartassistant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.investedu.smartassistant.entity.ChatMessage;
import com.investedu.smartassistant.entity.ChatSession;
import com.investedu.smartassistant.mapper.ChatMessageMapper;
import com.investedu.smartassistant.mapper.ChatSessionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class ChatSessionService {

    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;

    public ChatSessionService(ChatSessionMapper sessionMapper, ChatMessageMapper messageMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
    }

    public ChatSession createSession(Long userId, String title) {
        ChatSession session = new ChatSession();
        session.setUserId(userId);
        session.setSessionId(UUID.randomUUID().toString().replace("-", ""));
        session.setTitle(title == null || title.isEmpty() ? "新对话" : title);
        session.setCreatedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.insert(session);
        return session;
    }

    public List<ChatSession> listSessions(Long userId) {
        return sessionMapper.listByUserId(userId);
    }

    /** 会话必须属于当前用户，否则拿着别人的 sessionId 就能读到别人的聊天记录 */
    public ChatSession requireOwned(Long userId, String sessionId) {
        ChatSession session = sessionMapper.findByUserIdAndSessionId(userId, sessionId);
        if (session == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "会话不存在");
        }
        return session;
    }

    @Transactional
    public void deleteSession(Long userId, String sessionId) {
        ChatSession session = sessionMapper.lockByUserIdAndSessionId(userId, sessionId);
        if (session != null) {
            messageMapper.delete(new QueryWrapper<ChatMessage>()
                    .eq("session_id", sessionId).eq("user_id", userId));
            sessionMapper.deleteById(session.getId());
        }
    }

    public boolean renameSession(Long userId, String sessionId, String title) {
        ChatSession session = sessionMapper.findByUserIdAndSessionId(userId, sessionId);
        if (session == null) return false;
        String trimmed = title == null ? "" : title.trim();
        if (trimmed.isEmpty()) return false;
        session.setTitle(trimmed.length() > 50 ? trimmed.substring(0, 50) : trimmed);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        return true;
    }

    public void touchSession(Long userId, String sessionId) {
        ChatSession session = requireOwned(userId, sessionId);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
    }
}
