package com.investedu.smartassistant.monitoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ModelUsageServiceTests {
    private MockEnvironment environment() {
        return new MockEnvironment().withProperty("langchain4j.open-ai.chat-model.api-key", "private-key-never-return")
                .withProperty("langchain4j.open-ai.chat-model.base-url", "https://dashscope.aliyuncs.com/compatible-mode/v1")
                .withProperty("langchain4j.open-ai.chat-model.model-name", "configured-model")
                .withProperty("langchain4j.dashscope.embedding-model.api-key", "private-key-never-return")
                .withProperty("langchain4j.dashscope.embedding-model.model-name", "configured-embedding");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> row(ModelUsageService usage, int index) {
        return ((List<Map<String, Object>>) usage.adminStatus().get("models")).get(index);
    }

    @Test
    void stringAndMessageCallsRetainTokenMetadataAndNeverCountStatusReads() {
        ModelUsageService usage = new ModelUsageService(environment());
        ChatLanguageModel delegate = messages -> Response.from(AiMessage.from("回答"), new TokenUsage(12, 7));
        MonitoredChatModel model = new MonitoredChatModel(delegate, usage);
        assertEquals("UNCHECKED", row(usage, 0).get("state"));
        assertEquals("回答", model.generate("不应出现在统计中的提示词"));
        model.generate(List.of(UserMessage.from("第二次调用")));
        assertEquals(2L, row(usage, 0).get("calls"));
        assertEquals(24L, row(usage, 0).get("inputTokens"));
        assertEquals(14L, row(usage, 0).get("outputTokens"));
        assertEquals(38L, row(usage, 0).get("totalTokens"));
        assertEquals("HEALTHY", row(usage, 0).get("state"));
        usage.publicStatus(); usage.adminStatus();
        assertEquals(2L, row(usage, 0).get("calls"));
    }

    @Test
    void localFixturesRemainExplicitAndMissingUsageIsNotReportedAsZero() {
        ModelUsageService usage = new ModelUsageService(environment().withProperty("app.ai.local-test-mode", "true"));
        new MonitoredChatModel(messages -> Response.from(AiMessage.from("固定回复")), usage).generate("问题");
        assertEquals("LOCAL_TEST", usage.publicStatus().get("mode"));
        assertEquals("本地固定回复", row(usage, 0).get("name"));
        assertEquals("LOCAL_TEST", row(usage, 0).get("state"));
        assertNull(row(usage, 0).get("totalTokens"));
        assertEquals(1L, row(usage, 0).get("missingTokenReports"));
        Map<?, ?> quota = (Map<?, ?>) usage.adminStatus().get("quota");
        assertNull(quota.get("remainingTokens"));
        assertNull(quota.get("balance"));
    }

    @Test
    void embeddingsAreCountedSeparatelyAndPreservePartialTokenInformation() {
        ModelUsageService usage = new ModelUsageService(environment());
        var model = new MonitoredEmbeddingModel(segments -> Response.from(
                segments.stream().map(segment -> Embedding.from(new float[]{1, 0})).toList(),
                new TokenUsage(9, null, 9)), usage);
        model.embed("学习资料");
        assertEquals(0L, row(usage, 0).get("calls"));
        assertEquals(1L, row(usage, 1).get("calls"));
        assertEquals(9L, row(usage, 1).get("inputTokens"));
        assertNull(row(usage, 1).get("outputTokens"));
        assertEquals(9L, row(usage, 1).get("totalTokens"));
    }

    @Test
    void failedAttemptsCountAndErrorsNeverExposeKeysPromptsOrProviderBodies() throws Exception {
        ModelUsageService usage = new ModelUsageService(environment());
        ChatLanguageModel failing = messages -> {
            throw new IllegalStateException("请求失败", new RuntimeException("Arrearage private-key-never-return 私密提示词"));
        };
        var model = new MonitoredChatModel(failing, usage);
        assertThrows(IllegalStateException.class, () -> model.generate("私密提示词"));
        assertThrows(IllegalStateException.class, () -> model.generate("重试"));
        assertEquals(2L, row(usage, 0).get("failed"));
        assertEquals(0L, row(usage, 0).get("inFlight"));
        assertEquals("FAILED", row(usage, 0).get("state"));
        assertEquals("QUOTA_EXHAUSTED", ((ModelUsageService.Failure) row(usage, 0).get("lastFailure")).code());
        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(usage.adminStatus());
        assertFalse(json.contains("private-key-never-return"));
        assertFalse(json.contains("私密提示词"));
        new MonitoredChatModel(messages -> Response.from(AiMessage.from("恢复")), usage).generate("问题");
        assertEquals("HEALTHY", row(usage, 0).get("state"));
        assertNotNull(row(usage, 0).get("lastFailure"));
    }

    @Test
    void concurrentInvocationsRetainAllCountsAndExposeInFlightCalls() throws Exception {
        ModelUsageService usage = new ModelUsageService(environment());
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        var pending = CompletableFuture.runAsync(() -> usage.observe(ModelUsageService.Kind.CHAT, () -> {
            entered.countDown();
            try { assertTrue(release.await(5, TimeUnit.SECONDS)); }
            catch (InterruptedException error) { throw new RuntimeException(error); }
            return Response.from("done");
        }));
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertEquals(1L, row(usage, 0).get("inFlight"));
        } finally { release.countDown(); }
        pending.get(5, TimeUnit.SECONDS);
        CompletableFuture<?>[] calls = java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> CompletableFuture.runAsync(() -> usage.observe(ModelUsageService.Kind.CHAT, () -> Response.from("ok", new TokenUsage(1, 1)))))
                .toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(calls).get(5, TimeUnit.SECONDS);
        assertEquals(101L, row(usage, 0).get("succeeded"));
        assertEquals(200L, row(usage, 0).get("totalTokens"));
        assertEquals(0L, row(usage, 0).get("inFlight"));
    }

    @Test
    void missingConfigurationAndNullResponsesCannotAppearHealthy() {
        ModelUsageService usage = new ModelUsageService(new MockEnvironment());
        assertEquals("UNCONFIGURED", usage.publicStatus().get("mode"));
        assertEquals("UNCONFIGURED", row(usage, 0).get("state"));
        assertThrows(NullPointerException.class, () -> usage.observe(ModelUsageService.Kind.CHAT, () -> null));
        assertEquals(1L, row(usage, 0).get("failed"));
    }

    @Test
    void failureCategoriesDistinguishQuotaRateLimitsTimeoutAndCredentials() {
        assertEquals("QUOTA_EXHAUSTED", ModelUsageService.failure(new RuntimeException("429 insufficient_quota")).code());
        assertEquals("QUOTA_EXHAUSTED", ModelUsageService.failure(new RuntimeException("HTTP 429", new RuntimeException("insufficient_quota"))).code());
        assertEquals("RATE_LIMITED", ModelUsageService.failure(new RuntimeException("429 requests")).code());
        assertEquals("AUTH_FAILED", ModelUsageService.failure(new RuntimeException("401 InvalidApiKey")).code());
        assertEquals("TIMEOUT", ModelUsageService.failure(new RuntimeException("timed out")).code());
        assertEquals("UNAVAILABLE", ModelUsageService.failure(new java.net.ConnectException()).code());
    }

    @Test
    void liveModelConfigurationCannotMislabelPaidCallsAsLocalTests() {
        var config = new com.investedu.smartassistant.config.AiConfig();
        org.springframework.test.util.ReflectionTestUtils.setField(config, "localTestMode", true);
        ModelUsageService usage = new ModelUsageService(environment());
        assertThrows(IllegalStateException.class, () -> config.chatLanguageModel(usage));
        assertThrows(IllegalStateException.class, () -> config.embeddingModel(usage));
    }

    @Test
    void openAiCompatibleHttpResponseSuppliesActualUsageAndSafeQuotaFailure() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/v1/chat/completions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            boolean success = requests.getAndIncrement() == 0;
            String body = success ? """
                    {"id":"local-response","object":"chat.completion","created":1,"model":"configured-model",
                     "choices":[{"index":0,"message":{"role":"assistant","content":"回答"},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":13,"completion_tokens":5,"total_tokens":18}}
                    """ : "{\"error\":{\"code\":\"insufficient_quota\",\"message\":\"private-key-never-return\"}}";
            byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(success ? 200 : 429, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try {
            var usage = new ModelUsageService(environment());
            var model = new MonitoredChatModel(dev.langchain4j.model.openai.OpenAiChatModel.builder()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                    .apiKey("local-http-test").modelName("configured-model").maxRetries(0).build(), usage);
            assertEquals("回答", model.generate("问题"));
            assertEquals(13L, row(usage, 0).get("inputTokens"));
            assertEquals(5L, row(usage, 0).get("outputTokens"));
            assertEquals(18L, row(usage, 0).get("totalTokens"));
            assertThrows(RuntimeException.class, () -> model.generate("第二个问题"));
            assertEquals(2, requests.get());
            assertEquals(1L, row(usage, 0).get("failed"));
            assertEquals("QUOTA_EXHAUSTED", ((ModelUsageService.Failure) row(usage, 0).get("lastFailure")).code());
        } finally { server.stop(0); }
    }
}
