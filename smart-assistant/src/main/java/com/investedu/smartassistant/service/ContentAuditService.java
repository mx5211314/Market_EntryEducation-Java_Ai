package com.investedu.smartassistant.service;

import com.investedu.smartassistant.entity.ChatMessage;
import com.investedu.smartassistant.entity.Diary;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/** 本地预检只校验内容是否为空，其余标为待审核，不冒充已完成内容安全审核。 */
@Service
public class ContentAuditService {
    public static class AuditResult {
        public final int status;
        public final String reason;
        public final boolean blocked;

        public AuditResult(int status, String reason, boolean blocked) {
            this.status = status;
            this.reason = reason;
            this.blocked = blocked;
        }
    }

    public AuditResult preCheckDiary(Diary diary) {
        return check(diary.getContent());
    }

    public AuditResult preCheckChat(ChatMessage message) {
        return check(message.getContent());
    }

    private AuditResult check(String content) {
        if (content == null || content.isBlank()) return new AuditResult(2, "内容不能为空", true);
        return new AuditResult(0, "已通过非空预检，内容审核待处理", false);
    }

    public void applyAuditResult(Diary diary, AuditResult result) {
        diary.setAuditStatus(result.status);
        diary.setAuditReason(result.reason);
        diary.setAuditAt(result.blocked ? LocalDateTime.now() : null);
        diary.setAuditBy(null);
    }

    public void applyAuditResult(ChatMessage message, AuditResult result) {
        message.setAuditStatus(result.status);
        message.setAuditReason(result.reason);
        message.setAuditAt(result.blocked ? LocalDateTime.now() : null);
        message.setAuditBy(null);
    }
}
