package com.investedu.smartassistant;

import com.investedu.smartassistant.controller.DiaryController;
import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.entity.ChatSession;
import com.investedu.smartassistant.entity.Diary;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.entity.AssessmentQuestion;
import com.investedu.smartassistant.entity.RiskAssessment;
import com.investedu.smartassistant.mapper.ArticleMapper;
import com.investedu.smartassistant.mapper.ArticleReadMapper;
import com.investedu.smartassistant.mapper.DiaryMapper;
import com.investedu.smartassistant.service.ArticleReadService;
import com.investedu.smartassistant.service.ArticleService;
import com.investedu.smartassistant.service.ChatSessionService;
import com.investedu.smartassistant.service.ChatMessageService;
import com.investedu.smartassistant.service.ArticleVisibilityService;
import com.investedu.smartassistant.mapper.ChatMessageMapper;
import com.investedu.smartassistant.mapper.ChatSessionMapper;
import com.investedu.smartassistant.mapper.UserMapper;
import com.investedu.smartassistant.mapper.AssessmentQuestionMapper;
import com.investedu.smartassistant.mapper.RiskAssessmentMapper;
import com.investedu.smartassistant.service.DiaryService;
import com.investedu.smartassistant.util.JwtUtil;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import com.investedu.smartassistant.util.AuthContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.Test;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.elasticsearch.ElasticsearchEmbeddingStore;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class SmartAssistantApplicationTests {

    @MockBean
    private ChatLanguageModel chatLanguageModel;

    @MockBean
    private EmbeddingModel embeddingModel;

    @MockBean(name = "milvusEmbeddingStore")
    private EmbeddingStore<TextSegment> milvusEmbeddingStore;

    @MockBean
    private ElasticsearchEmbeddingStore esEmbeddingStore;

    @Autowired
    private ArticleMapper articleMapper;

    @Autowired
    private ArticleReadMapper articleReadMapper;

    @Autowired
    private ArticleReadService articleReadService;

    @Autowired
    private DiaryMapper diaryMapper;

    @Autowired
    private DiaryController diaryController;

    @Autowired
    private AuthContext authContext;

    @Autowired private ArticleService articleService;
    @Autowired private ChatSessionService sessionService;
    @Autowired private ChatMessageService messageService;
    @Autowired private ChatMessageMapper messageMapper;
    @Autowired private ChatSessionMapper sessionMapper;
    @Autowired private MockMvc mvc;
    @Autowired private UserMapper userMapper;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ArticleVisibilityService articleVisibilityService;
    @Autowired private DiaryService diaryService;
    @Autowired private AssessmentQuestionMapper questionMapper;
    @Autowired private RiskAssessmentMapper assessmentMapper;

    @Test
    void deletedUsersTokenCannotAuthenticateReusedUsername() throws Exception {
        User original = activeUser("reused-name-");
        String token = jwtUtil.generateToken(original.getId(), original.getUsername());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        userMapper.deleteById(original.getId());
        User replacement = new User();
        replacement.setUsername(original.getUsername());
        replacement.setRole("ADMIN");
        replacement.setStatus(1);
        userMapper.insert(replacement);
        Assertions.assertNotEquals(original.getId(), replacement.getId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/user/study/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me")
                        .header("Authorization", "Bearer " + jwtUtil.generateToken(replacement.getId(), replacement.getUsername())))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void legacyTokensAreRejectedAndNormalLoginIssuesBoundToken() throws Exception {
        User user = activeUser("token-login-");
        user.setPassword(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("test-password"));
        userMapper.updateById(user);
        String legacy = io.jsonwebtoken.Jwts.builder().setSubject(user.getUsername())
                .setExpiration(new java.util.Date(System.currentTimeMillis() + 60_000))
                .signWith(io.jsonwebtoken.SignatureAlgorithm.HS512, "test-only-secret-with-no-production-access")
                .compact();
        Assertions.assertFalse(jwtUtil.validateToken(legacy));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/user/study/stats")
                        .header("Authorization", "Bearer " + legacy))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        var login = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"username\":\"" + user.getUsername() + "\",\"password\":\"test-password\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn();
        String token = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(login.getResponse().getContentAsString()).get("token").asText();
        Assertions.assertEquals(user.getId(), jwtUtil.getUserIdFromToken(token));
        user.setStatus(0);
        userMapper.updateById(user);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/user/study/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    }

    @Test
    void publicArticleHttpRecordsOnlyAuthenticatedReaders() throws Exception {
        User user = activeUser("article-reader-");
        Article article = new Article();
        article.setTitle("阅读身份回归");
        article.setContent("学习相关风险");
        article.setStatus(1);
        articleMapper.insert(article);
        var records = new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.investedu.smartassistant.entity.ArticleRead>()
                .eq("user_id", user.getId()).eq("article_id", article.getId());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/user/article/" + article.getId()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        Assertions.assertEquals(0L, articleReadMapper.selectCount(records));
        String token = jwtUtil.generateToken(user.getId(), user.getUsername());
        for (int i = 0; i < 2; i++) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/user/article/" + article.getId())
                            .header("Authorization", "Bearer " + token))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.readFlag").value(true));
        }
        Assertions.assertEquals(1L, articleReadMapper.selectCount(records));
    }

    @Test
    void coachPreservesContentSavedWhileModelIsWaiting() throws Exception {
        User user = activeUser("coach-race-");
        Diary diary = diaryService.create(user.getId(), java.util.Map.of(
                "recordType", "quick", "title", "原标题", "content", "原正文"));
        var started = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.when(chatLanguageModel.generate(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (!prompt.startsWith("你是投资者教育平台的复盘教练")) return "中性";
            started.countDown();
            if (!finish.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("等待测试保存超时");
            return "复盘结果";
        });
        var coach = java.util.concurrent.CompletableFuture.supplyAsync(() -> diaryService.coach(diary.getId(), user.getId()));
        try {
            Assertions.assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS));
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/user/diary/" + diary.getId())
                            .header("Authorization", "Bearer " + jwtUtil.generateToken(user.getId(), user.getUsername()))
                            .contentType("application/json").content("{\"title\":\"新标题\",\"content\":\"等待期间保存的新正文\"}"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.success").value(true));
        } finally {
            finish.countDown();
        }
        Assertions.assertEquals("复盘结果", coach.get(10, java.util.concurrent.TimeUnit.SECONDS));
        Diary saved = diaryMapper.selectById(diary.getId());
        Assertions.assertEquals("新标题", saved.getTitle());
        Assertions.assertEquals("等待期间保存的新正文", saved.getContent());
        Assertions.assertEquals("复盘结果", saved.getAiReview());
        Assertions.assertEquals(0, saved.getAuditStatus());
    }

    @Test
    void coachCannotReportSuccessfulSaveAfterDiaryDeletion() {
        User user = activeUser("coach-delete-");
        Diary diary = diaryService.create(user.getId(), java.util.Map.of("recordType", "quick", "content", "待删除正文"));
        org.mockito.Mockito.when(chatLanguageModel.generate(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> {
            diaryMapper.deleteById(diary.getId());
            return "迟到复盘";
        });
        RuntimeException error = Assertions.assertThrows(RuntimeException.class,
                () -> diaryService.coach(diary.getId(), user.getId()));
        Assertions.assertTrue(error.getMessage().contains("未保存"));
        Assertions.assertNull(diaryMapper.selectById(diary.getId()));
    }

    @Test
    void assessmentHttpRejectsInvalidNumbersBeforeAnyDatabaseInsert() throws Exception {
        User user = activeUser("assessment-http-");
        AssessmentQuestion question = new AssessmentQuestion();
        question.setText("回归测评题");
        question.setSortOrder(1);
        question.setStatus(1);
        question.setOptionsJson("[{\"value\":1,\"label\":\"选项一\",\"score\":1},{\"value\":2,\"label\":\"选项二\",\"score\":2}]");
        questionMapper.insert(question);
        var records = new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<RiskAssessment>().eq("user_id", user.getId());
        String token = jwtUtil.generateToken(user.getId(), user.getUsername());
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var validAnswers = json.createArrayNode();
        for (AssessmentQuestion active : questionMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<AssessmentQuestion>().eq("status", 1).orderByAsc("sort_order"))) {
            validAnswers.add(json.readTree(active.getOptionsJson()).get(0).get("value"));
        }
        try {
            for (String invalid : java.util.List.of("1.9", "1.0", "4294967297", "1e100", "null", "true", "\"1\"", "99")) {
                var answers = validAnswers.deepCopy();
                answers.set(0, json.readTree(invalid));
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/user/assessment/submit")
                                .header("Authorization", "Bearer " + token).contentType("application/json")
                                .content("{\"agreed\":true,\"answers\":" + answers + "}"))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
                Assertions.assertEquals(0L, assessmentMapper.selectCount(records), invalid);
            }
            for (String malformed : java.util.List.of("{}", "null", "[]")) {
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/user/assessment/submit")
                                .header("Authorization", "Bearer " + token).contentType("application/json")
                                .content("{\"agreed\":true,\"answers\":" + malformed + "}"))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
                Assertions.assertEquals(0L, assessmentMapper.selectCount(records), malformed);
            }
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/user/assessment/submit")
                            .header("Authorization", "Bearer " + token).contentType("application/json")
                            .content("{\"agreed\":true,\"answers\":" + validAnswers + "}"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
            Assertions.assertEquals(1L, assessmentMapper.selectCount(records));
        } finally {
            questionMapper.deleteById(question.getId());
        }
    }

    private User activeUser(String prefix) {
        User user = new User();
        user.setUsername(prefix + java.util.UUID.randomUUID());
        user.setStatus(1);
        user.setRole("USER");
        userMapper.insert(user);
        return user;
    }

    @Test
    void contextLoads() {
    }

    @Test
    void omittedSortUsesPublicationDateWithoutThrowing() {
        String category = java.util.UUID.randomUUID().toString();
        Article older = new Article();
        older.setTitle("较早发布");
        older.setCategory(category);
        older.setStatus(1);
        older.setPublishedAt(java.time.LocalDateTime.of(2026, 1, 1, 0, 0));
        articleMapper.insert(older);
        Article newer = new Article();
        newer.setTitle("较晚发布");
        newer.setCategory(category);
        newer.setStatus(1);
        newer.setPublishedAt(java.time.LocalDateTime.of(2026, 1, 2, 0, 0));
        articleMapper.insert(newer);

        var page = articleService.listPublished(1, 10, category, null, null, null);
        Assertions.assertEquals(java.util.List.of(newer.getId(), older.getId()),
                page.getRecords().stream().map(Article::getId).toList());
    }

    @Test
    void rejectedDiaryDoesNotChangeDatabaseThroughHttp() throws Exception {
        User user = new User();
        user.setUsername("diary-http-" + java.util.UUID.randomUUID());
        user.setStatus(1);
        user.setRole("USER");
        userMapper.insert(user);
        long before = diaryMapper.selectCount(null);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/user/diary").contentType("application/json")
                        .header("Authorization", "Bearer " + jwtUtil.generateToken(user.getId(), user.getUsername()))
                        .content("{\"title\":\"只有标题\",\"content\":\"   \"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.success").value(false));
        Assertions.assertEquals(before, diaryMapper.selectCount(null));
    }

    @Test
    void deletingSessionRemovesMessagesAndRejectsLateWrites() {
        ChatSession own = sessionService.createSession(50L, "待删除");
        ChatSession other = sessionService.createSession(51L, "其他用户");
        messageService.saveMessage(own.getSessionId(), 50L, "user", "用户输入");
        messageService.saveMessage(own.getSessionId(), 50L, "assistant", "回答内容");
        messageService.saveMessage(other.getSessionId(), 51L, "user", "保留内容");

        sessionService.deleteSession(51L, own.getSessionId());
        Assertions.assertEquals(2, messageMapper.listBySessionId(own.getSessionId()).size());
        sessionService.deleteSession(50L, own.getSessionId());
        Assertions.assertNull(sessionMapper.selectById(own.getId()));
        Assertions.assertTrue(messageMapper.listBySessionId(own.getSessionId()).isEmpty());
        Assertions.assertEquals(1, messageMapper.listBySessionId(other.getSessionId()).size());
        Assertions.assertThrows(IllegalStateException.class,
                () -> messageService.saveMessage(own.getSessionId(), 50L, "assistant", "迟到的回答"));
        Assertions.assertTrue(messageMapper.listBySessionId(own.getSessionId()).isEmpty());
    }

    @Test
    void sseCompletesThroughTheSecurityFilterChain() throws Exception {
        User user = new User();
        user.setUsername("sse-http-" + java.util.UUID.randomUUID());
        user.setStatus(1);
        user.setRole("USER");
        userMapper.insert(user);
        ChatSession session = sessionService.createSession(user.getId(), "问候");
        org.mockito.Mockito.when(chatLanguageModel.generate(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("__CHAT__", "你好，欢迎学习交易规则。");
        var pending = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/chat/stream").contentType("application/json")
                        .header("Authorization", "Bearer " + jwtUtil.generateToken(user.getId(), user.getUsername()))
                        .content("{\"sessionId\":\"" + session.getSessionId() + "\",\"message\":\"你好\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request().asyncStarted())
                .andReturn();
        pending.getAsyncResult(10_000);
        var result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(pending))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn();
        String events = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        Assertions.assertTrue(events.contains("event:done"));
        Assertions.assertTrue(events.contains("欢迎学习"));
        Assertions.assertEquals(2, messageMapper.listBySessionId(session.getSessionId()).size());
    }

    @Test
    void articleVisibilityUsesCurrentDatabaseStatus() {
        Article article = new Article();
        article.setTitle("状态回归");
        article.setStatus(1);
        articleMapper.insert(article);
        TextSegment stale = TextSegment.from("残留向量中的正文", new dev.langchain4j.data.document.Metadata(
                java.util.Map.of("ref_type", "article", "article_id", article.getId().toString())));
        Assertions.assertEquals(java.util.List.of(stale), articleVisibilityService.retainPublished(java.util.List.of(stale)));
        article.setStatus(2);
        articleMapper.updateById(article);
        Assertions.assertTrue(articleVisibilityService.retainPublished(java.util.List.of(stale)).isEmpty());
        articleMapper.deleteById(article.getId());
        Assertions.assertTrue(articleVisibilityService.retainPublished(java.util.List.of(stale)).isEmpty());
    }

    @Test
    void readingAnArticleTwiceCreatesOneUserProgressRecord() {
        Article article = new Article();
        article.setTitle("入门知识");
        article.setCategory("基础");
        article.setContent("学习交易规则");
        article.setStatus(1);
        articleMapper.insert(article);

        articleReadService.markRead(42L, article.getId());
        articleReadService.markRead(42L, article.getId());

        Assertions.assertEquals(1L, articleReadMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.investedu.smartassistant.entity.ArticleRead>()
                        .eq("user_id", 42L).eq("article_id", article.getId())));
        Assertions.assertEquals(1L, articleReadService.studyStats(42L).get("readCount"));
    }

    @Test
    void partialDiaryUpdatePreservesOmittedFieldsInDatabase() {
        Diary diary = new Diary();
        diary.setUserId(45L);
        diary.setTitle("原标题");
        diary.setContent("原正文");
        diary.setRecordType("full");
        diary.setSellPlan("跌破关键位时复核");
        diary.setCreatedAt(java.time.LocalDateTime.now());
        diary.setReviewDueAt(diary.getCreatedAt().plusDays(30));
        diary.setAuditStatus(1);
        diary.setAuditAt(diary.getCreatedAt());
        diary.setAuditBy(99L);
        diaryMapper.insert(diary);
        authenticate(45L);

        java.util.Map<String, Object> patch = java.util.Map.of("title", "新标题");
        java.util.Map<String, Object> result = diaryController.update(diary.getId(), patch);

        Diary saved = diaryMapper.selectById(diary.getId());
        Assertions.assertEquals(true, result.get("success"));
        Assertions.assertEquals("新标题", saved.getTitle());
        Assertions.assertEquals("原正文", saved.getContent());
        Assertions.assertEquals("full", saved.getRecordType());
        Assertions.assertEquals("跌破关键位时复核", saved.getSellPlan());
        Assertions.assertNotNull(saved.getReviewDueAt());
        Assertions.assertEquals(0, saved.getAuditStatus());
        Assertions.assertNull(saved.getAuditAt());
        Assertions.assertNull(saved.getAuditBy());
    }

    @Test
    void partialDiaryUpdateCanClearOptionalFieldAndReviewReminderInDatabase() {
        Diary diary = new Diary();
        diary.setUserId(44L);
        diary.setTitle("标题");
        diary.setContent("原正文");
        diary.setRecordType("full");
        diary.setSellPlan("跌破关键位时复核");
        diary.setExpectHoldDays(7);
        diary.setCreatedAt(java.time.LocalDateTime.now());
        diary.setReviewDueAt(diary.getCreatedAt().plusDays(7));
        diaryMapper.insert(diary);
        authenticate(44L);
        java.util.Map<String, Object> patch = new java.util.HashMap<>();
        patch.put("title", "更新后的标题");
        patch.put("sellPlan", null);

        java.util.Map<String, Object> result = diaryController.update(diary.getId(), patch);

        Diary saved = diaryMapper.selectById(diary.getId());
        Assertions.assertEquals(true, result.get("success"));
        Assertions.assertNull(saved.getSellPlan());
        Assertions.assertNull(saved.getReviewDueAt());
        Assertions.assertEquals("原正文", saved.getContent());
        Assertions.assertEquals("更新后的标题", saved.getTitle());
    }

    private void authenticate(Long userId) {
        User user = new User();
        user.setId(userId);
        user.setRole("USER");
        user.setStatus(1);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, java.util.List.of()));
    }

    @Test
    void anonymousContextHasNoUserIdAndDisabledUserIsNotAuthenticated() {
        SecurityContextHolder.clearContext();
        Assertions.assertNull(authContext.currentUserIdOrNull());

        com.investedu.smartassistant.entity.User disabled = new com.investedu.smartassistant.entity.User();
        disabled.setId(43L);
        disabled.setRole("USER");
        disabled.setStatus(0);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(disabled, null, java.util.List.of()));
        Assertions.assertNull(authContext.currentUserIdOrNull());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void modelStatusRequiresAuthenticationAndUsageIsAdminOnly() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/chat/status"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        User user = activeUser("model-status-user-");
        String userToken = jwtUtil.generateToken(user.getId(), user.getUsername());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/chat/status")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.mode").value("LOCAL_TEST"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.models").doesNotExist());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/admin/model/status")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        User admin = activeUser("model-status-admin-");
        admin.setRole("ADMIN");
        userMapper.updateById(admin);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/admin/model/status")
                        .header("Authorization", "Bearer " + jwtUtil.generateToken(admin.getId(), admin.getUsername())))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.models.length()").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.quota.status").value("NOT_CONNECTED"));
    }

}
