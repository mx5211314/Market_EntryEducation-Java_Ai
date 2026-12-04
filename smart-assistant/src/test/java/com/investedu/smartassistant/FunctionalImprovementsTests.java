package com.investedu.smartassistant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.investedu.smartassistant.entity.*;
import com.investedu.smartassistant.mapper.*;
import com.investedu.smartassistant.retriever.HybridRetriever;
import com.investedu.smartassistant.service.*;
import com.investedu.smartassistant.util.JwtUtil;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.elasticsearch.ElasticsearchEmbeddingStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class FunctionalImprovementsTests {
    @MockBean private ChatLanguageModel model;
    @MockBean private EmbeddingModel embedding;
    @MockBean(name = "milvusEmbeddingStore") private EmbeddingStore<TextSegment> milvus;
    @MockBean private ElasticsearchEmbeddingStore elasticsearch;
    @MockBean private HybridRetriever retriever;
    @SpyBean private ContentAuditLogMapper auditLogs;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserMapper users;
    @Autowired private DiaryMapper diaries;
    @Autowired private ChatMessageMapper messages;
    @Autowired private RiskAssessmentMapper assessments;
    @Autowired private RiskAssessmentService assessmentService;
    @Autowired private ChatSessionService sessions;
    @Autowired private ChatMessageService messageService;
    @Autowired private DiaryService diaryService;
    @Autowired private ContentModerationService moderation;
    @Autowired private JwtUtil jwt;

    @Test
    void legacyGuidanceUsesValidatedGraphAndNeverDemoPortfolio() throws Exception {
        User user = user("USER");
        when(retriever.retrieve(anyString(), anyInt())).thenReturn(List.of());
        when(model.generate(anyString())).thenReturn("交易规则", "稳赚必涨",
                "请先了解规则。\n风险提示：投资可能亏损。\n法规来源：本次未检索到相关资料。");
        String response = mvc.perform(post("/api/agent/guidance").header("Authorization", token(user))
                        .contentType("application/json").content("{\"message\":\"交易有哪些规则\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(response.contains("风险提示"));
        assertFalse(response.contains("稳赚"));
        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(model, times(3)).generate(prompts.capture());
        assertTrue(prompts.getAllValues().stream().noneMatch(p -> p.contains("1000股") || p.contains("500股") || p.contains("积极型")));
        mvc.perform(post("/api/agent/guidance").header("Authorization", token(user)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("message", "字".repeat(5001))))).andExpect(status().isBadRequest());
    }

    @Test
    void validAssessmentIsSharedByChatAndAgentAndLatestInvalidDoesNotFallBack() throws Exception {
        User user = user("USER");
        RiskAssessment assessment = assessment(user, LocalDateTime.now().plusDays(1), "稳健型");
        assertNotNull(assessmentService.getLatestValid(user.getId()));
        when(model.generate(anyString())).thenReturn("__CHAT__", "你好");
        mvc.perform(post("/api/chat").header("Authorization", token(user)).contentType("application/json")
                .content("{\"message\":\"你好\"}")).andExpect(status().isOk());
        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(model, times(2)).generate(prompts.capture());
        assertTrue(prompts.getAllValues().get(1).contains("稳健型"));
        mvc.perform(post("/api/agent/guidance").header("Authorization", token(user)).contentType("application/json")
                .content("{\"message\":\"我的风险等级\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.guidance").value(org.hamcrest.Matchers.containsString("C3")));
        RiskAssessment invalid = assessment(user, LocalDateTime.now().minusSeconds(1), "积极型");
        invalid.setCreatedAt(assessment.getCreatedAt());
        assessments.updateById(invalid);
        assertNull(assessmentService.getLatestValid(user.getId()));
        invalid.setExpiresAt(LocalDateTime.now().plusDays(1));
        invalid.setLevel("未知级别");
        assessments.updateById(invalid);
        assertNull(assessmentService.getLatestValid(user.getId()));
    }

    @Test
    void expiredAndUndatedAssessmentsNeverBecomeCurrentProfile() throws Exception {
        for (LocalDateTime expiry : Arrays.asList(LocalDateTime.now().minusDays(1), null)) {
            User user = user("USER");
            assessment(user, expiry, "激进型");
            assertNull(assessmentService.getLatestValid(user.getId()));
            assertEquals(true, assessmentService.describeRecord(assessmentService.getLatest(user.getId())).get("expired"));
            reset(model);
            when(model.generate(anyString())).thenReturn("__CHAT__", "你好");
            mvc.perform(post("/api/chat").header("Authorization", token(user)).contentType("application/json")
                    .content("{\"message\":\"你好\"}")).andExpect(status().isOk());
            ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
            verify(model, times(2)).generate(prompts.capture());
            assertTrue(prompts.getAllValues().get(1).contains("无有效风险测评"));
            assertFalse(prompts.getAllValues().get(1).contains("激进型"));
            mvc.perform(post("/api/agent/guidance").header("Authorization", token(user)).contentType("application/json")
                    .content("{\"message\":\"我的风险等级\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.guidance").value(org.hamcrest.Matchers.containsString("尚无有效")));
        }
    }

    @Test
    void messageCursorIsStableWhileNewMessagesArriveAndChecksOwnership() throws Exception {
        User owner = user("USER");
        User other = user("USER");
        ChatSession session = sessions.createSession(owner.getId(), "分页");
        LocalDateTime sameTime = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) ids.add(message(session, "消息" + i, sameTime).getId());
        String url = "/api/session/" + session.getSessionId() + "/messages/page";
        JsonNode first = body(mvc.perform(get(url).header("Authorization", token(owner)).param("pageSize", "2"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals(ids.get(3).longValue(), first.at("/records/0/id").asLong());
        assertEquals(ids.get(4).longValue(), first.at("/records/1/id").asLong());
        assertTrue(first.get("hasMore").asBoolean());
        message(session, "分页后新增", sameTime);
        JsonNode second = body(mvc.perform(get(url).header("Authorization", token(owner)).param("pageSize", "2")
                .param("beforeId", first.get("nextBeforeId").asText())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(ids.get(1).longValue(), second.at("/records/0/id").asLong());
        assertEquals(ids.get(2).longValue(), second.at("/records/1/id").asLong());
        var third = messageService.page(session.getSessionId(), second.get("nextBeforeId").asLong(), 2);
        assertFalse(third.hasMore());
        assertNull(third.nextBeforeId());
        assertEquals(List.of(ids.get(0)), third.records().stream().map(ChatMessage::getId).toList());
        mvc.perform(get(url).header("Authorization", token(other))).andExpect(status().isNotFound());
        for (String invalid : List.of("0", "101", "-1")) mvc.perform(get(url).header("Authorization", token(owner))
                .param("pageSize", invalid)).andExpect(status().isBadRequest());
    }

    @Test
    void modelContextIsBoundedAndPreviewUsesLatestId() {
        User user = user("USER");
        ChatSession session = sessions.createSession(user.getId(), "长对话");
        for (int i = 0; i < 30; i++) message(session, ("第" + i + "条 " ) + "长".repeat(2000), LocalDateTime.now());
        var history = messageService.modelHistory(session.getSessionId());
        assertTrue(history.size() <= 24);
        assertTrue(history.stream().mapToInt(m -> m.get("content").length() + m.get("role").length() + 2).sum() <= 16000);
        assertTrue(history.get(history.size() - 1).get("content").startsWith("第29条"));
        assertFalse(history.stream().anyMatch(m -> m.get("content").startsWith("第0条")));
        assertTrue(messageService.lastMessagePreviews(user.getId()).get(session.getSessionId()).startsWith("第29条"));
        assertTrue(messageService.lastMessagePreviews(user.getId()).get(session.getSessionId()).length() <= 200);
    }

    @Test
    void diaryAuditRequiresAdminAndPersistsReasonAndImmutableHistory() throws Exception {
        User owner = user("USER");
        User admin = user("ADMIN");
        Diary diary = diaryService.create(owner.getId(), Map.of("recordType", "quick", "content", "待审核原文"));
        String url = "/api/admin/diary/" + diary.getId() + "/audit";
        Map<String, Object> row = diaryRow(diary.getId());
        mvc.perform(get("/api/admin/diary/list").header("Authorization", token(owner))).andExpect(status().isForbidden());
        mvc.perform(put(url).header("Authorization", token(owner)).contentType("application/json")
                .content(decision(row, "reject", "调整表述"))).andExpect(status().isForbidden());
        mvc.perform(put(url).header("Authorization", token(admin)).contentType("application/json")
                .content(decision(row, "reject", " "))).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("Authorization", token(admin)).contentType("application/json")
                .content(decision(row, "reject", "请删除收益承诺"))).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        Diary saved = diaries.selectById(diary.getId());
        assertEquals(2, saved.getAuditStatus());
        assertEquals(admin.getId(), saved.getAuditBy());
        assertNotNull(saved.getAuditAt());
        mvc.perform(put(url).header("Authorization", token(admin)).contentType("application/json")
                .content(decision(row, "approve", ""))).andExpect(status().isConflict());
        mvc.perform(get("/api/admin/content-audit/logs").header("Authorization", token(admin))
                .param("contentType", "diary").param("contentId", diary.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.records[0].reason").value("请删除收益承诺"));
        mvc.perform(put("/api/user/diary/" + diary.getId()).header("Authorization", token(owner)).contentType("application/json")
                .content("{\"content\":\"修改后的正文\"}")).andExpect(status().isOk());
        assertEquals(0, diaries.selectById(diary.getId()).getAuditStatus());
        assertNull(diaries.selectById(diary.getId()).getAuditBy());
        ContentAuditLog log = moderation.history("diary", diary.getId(), 1, 20).getRecords().get(0);
        assertEquals("待审核原文", body(log.getContentSnapshot()).get("content").asText());
        mvc.perform(put(url).header("Authorization", token(admin)).contentType("application/json")
                .content(decision(diaryRow(diary.getId()), "approve", "已调整"))).andExpect(status().isOk());
        assertEquals(1, diaries.selectById(diary.getId()).getAuditStatus());
        assertEquals(2, moderation.history("diary", diary.getId(), 1, 20).getTotal());
    }

    @Test
    void changedDiaryCannotBeApprovedFromStalePageAndAuditFailureRollsBack() {
        User owner = user("USER");
        User admin = user("ADMIN");
        Diary diary = diaryService.create(owner.getId(), Map.of("content", "旧正文"));
        String oldVersion = (String) diaryRow(diary.getId()).get("contentVersion");
        diary.setContent("已更新正文");
        diaries.updateById(diary);
        var stale = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> moderation.decide("diary", diary.getId(), "approve", "", oldVersion, admin.getId()));
        assertEquals(409, stale.getStatusCode().value());
        String version = (String) diaryRow(diary.getId()).get("contentVersion");
        Integer previousStatus = diaries.selectById(diary.getId()).getAuditStatus();
        doThrow(new IllegalStateException("日志写入失败")).when(auditLogs).insert(any(ContentAuditLog.class));
        try {
            assertThrows(IllegalStateException.class, () -> moderation.decide("diary", diary.getId(), "approve", "", version, admin.getId()));
            assertEquals(previousStatus, diaries.selectById(diary.getId()).getAuditStatus());
            assertEquals(0, moderation.history("diary", diary.getId(), 1, 20).getTotal());
        } finally { reset(auditLogs); }
    }

    @Test
    void rejectedChatIsHiddenFromHistoryAndExcludedFromModel() throws Exception {
        User owner = user("USER");
        User admin = user("ADMIN");
        ChatSession session = sessions.createSession(owner.getId(), "审核消息");
        ChatMessage message = message(session, "待驳回的原始内容", LocalDateTime.now());
        Map<String, Object> row = moderation.messages(1, 100, null).getRecords().stream()
                .filter(record -> ((Number) record.get("id")).longValue() == message.getId()).findFirst().orElseThrow();
        mvc.perform(put("/api/admin/chat/" + message.getId() + "/audit").header("Authorization", token(admin)).contentType("application/json")
                .content(decision(row, "reject", "内容需调整"))).andExpect(status().isOk());
        assertEquals("待驳回的原始内容", messages.selectById(message.getId()).getContent());
        assertTrue(messageService.modelHistory(session.getSessionId()).isEmpty());
        mvc.perform(get("/api/session/" + session.getSessionId() + "/messages/page").header("Authorization", token(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.records[0].content").value(org.hamcrest.Matchers.containsString("已被审核驳回")));
        assertFalse(messageService.lastMessagePreviews(owner.getId()).get(session.getSessionId()).contains("原始内容"));
        assertEquals(1, moderation.history("chat", message.getId(), 1, 20).getTotal());
    }

    @Test
    void reviewAndCoachReturnDiaryToPendingWithoutOverwritingAuditSnapshot() {
        User owner = user("USER");
        User admin = user("ADMIN");
        Diary diary = diaryService.create(owner.getId(), Map.of("content", "投资记录", "recordType", "full", "sellPlan", "计划条件"));
        moderation.decide("diary", diary.getId(), "approve", "", (String) diaryRow(diary.getId()).get("contentVersion"), admin.getId());
        diaryService.review(diary.getId(), owner.getId(), true, false, "亏损", "新增回顾");
        assertEquals(0, diaries.selectById(diary.getId()).getAuditStatus());
        moderation.decide("diary", diary.getId(), "approve", "", (String) diaryRow(diary.getId()).get("contentVersion"), admin.getId());
        when(model.generate(anyString())).thenReturn("新增复盘点评");
        diaryService.coach(diary.getId(), owner.getId());
        assertEquals(0, diaries.selectById(diary.getId()).getAuditStatus());
        assertNull(diaries.selectById(diary.getId()).getAuditBy());
        assertEquals(2, moderation.history("diary", diary.getId(), 1, 20).getTotal());
    }

    private Map<String, Object> diaryRow(Long id) {
        return moderation.diaries(1, 100, null).getRecords().stream()
                .filter(row -> ((Number) row.get("id")).longValue() == id).findFirst().orElseThrow();
    }
    private JsonNode body(String body) throws com.fasterxml.jackson.core.JsonProcessingException { return json.readTree(body); }
    private String decision(Map<String, Object> row, String action, String reason) throws com.fasterxml.jackson.core.JsonProcessingException {
        return json.writeValueAsString(Map.of("action", action, "reason", reason, "contentVersion", row.get("contentVersion")));
    }
    private String token(User user) { return "Bearer " + jwt.generateToken(user.getId(), user.getUsername()); }
    private User user(String role) {
        User user = new User();
        user.setUsername("improve-" + UUID.randomUUID()); user.setRole(role); user.setStatus(1); users.insert(user);
        return user;
    }
    private RiskAssessment assessment(User user, LocalDateTime expiry, String level) {
        RiskAssessment record = new RiskAssessment();
        record.setUserId(user.getId()); record.setLevel(level); record.setCreatedAt(LocalDateTime.now()); record.setExpiresAt(expiry);
        assessments.insert(record); return record;
    }
    private ChatMessage message(ChatSession session, String content, LocalDateTime time) {
        ChatMessage message = new ChatMessage();
        message.setSessionId(session.getSessionId()); message.setUserId(session.getUserId()); message.setRole("user");
        message.setContent(content); message.setCreatedAt(time); message.setAuditStatus(0); messages.insert(message); return message;
    }
}
