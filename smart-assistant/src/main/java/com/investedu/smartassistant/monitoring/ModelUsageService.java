package com.investedu.smartassistant.monitoring;

import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/** 仅记录模型调用元数据，不保留提示词、回答、密钥或提供方原始错误。统计随应用重启清零。 */
@Service
public class ModelUsageService {
    public enum Kind { CHAT, EMBEDDING }

    private final boolean localTest;
    private final Instant startedAt = Instant.now();
    private final Map<Kind, Counters> counters = Map.of(Kind.CHAT, new Counters(), Kind.EMBEDDING, new Counters());
    private final Map<Kind, ModelConfig> models;

    public ModelUsageService(Environment environment) {
        localTest = environment.getProperty("app.ai.local-test-mode", Boolean.class, false);
        String baseUrl = environment.getProperty("langchain4j.open-ai.chat-model.base-url", "");
        String provider = isDashscope(baseUrl) ? "阿里云百炼" : "OpenAI 兼容服务";
        models = Map.of(
                Kind.CHAT, new ModelConfig(
                        environment.getProperty("langchain4j.open-ai.chat-model.model-name", ""), provider,
                        configured(environment.getProperty("langchain4j.open-ai.chat-model.api-key")) && !baseUrl.isBlank()),
                Kind.EMBEDDING, new ModelConfig(
                        environment.getProperty("langchain4j.dashscope.embedding-model.model-name", ""), "阿里云百炼",
                        configured(environment.getProperty("langchain4j.dashscope.embedding-model.api-key"))));
    }

    public <T> Response<T> observe(Kind kind, Supplier<Response<T>> invocation) {
        long started = System.nanoTime();
        begin(kind);
        try {
            Response<T> response = java.util.Objects.requireNonNull(invocation.get(), "模型返回空响应");
            finish(kind, System.nanoTime() - started, response.tokenUsage(), null);
            return response;
        } catch (RuntimeException | Error error) {
            finish(kind, System.nanoTime() - started, null, failure(error));
            throw error;
        }
    }

    private synchronized void begin(Kind kind) {
        Counters item = counters.get(kind);
        item.calls++;
        item.inFlight++;
    }

    private synchronized void finish(Kind kind, long nanos, TokenUsage usage, Failure failure) {
        Counters item = counters.get(kind);
        item.inFlight--;
        item.durationNanos += Math.max(0, nanos);
        if (failure != null) {
            item.failed++;
            item.lastOutcome = "FAILED";
            item.lastFailure = failure;
            item.lastFailureAt = Instant.now();
            return;
        }
        item.succeeded++;
        item.lastOutcome = "HEALTHY";
        item.lastSuccessAt = Instant.now();
        if (usage != null && usage.inputTokenCount() != null && usage.inputTokenCount() >= 0) {
            item.inputTokens += usage.inputTokenCount();
            item.inputReports++;
        }
        if (usage != null && usage.outputTokenCount() != null && usage.outputTokenCount() >= 0) {
            item.outputTokens += usage.outputTokenCount();
            item.outputReports++;
        }
        Integer total = usage == null ? null : usage.totalTokenCount();
        if (total != null && total >= 0) {
            item.totalTokens += total;
            item.tokenReports++;
        }
    }

    public Map<String, Object> publicStatus() {
        boolean configured = models.get(Kind.CHAT).configured && !models.get(Kind.CHAT).name.isBlank();
        return Map.of(
                "mode", localTest ? "LOCAL_TEST" : configured ? "LIVE" : "UNCONFIGURED",
                "title", localTest ? "本地测试模式" : configured ? "实际模型模式" : "模型配置未完成",
                "description", localTest
                        ? "当前使用固定测试回复，不调用真实模型，不消耗百炼额度；此环境中的历史对话是测试记录。"
                        : configured ? "当前使用配置的模型服务；调用是否成功及剩余额度，以实际调用结果和服务商账户为准。"
                        : "管理员尚未完成模型配置，不能据此判断真实模型可用或剩余额度。");
    }

    public synchronized Map<String, Object> adminStatus() {
        Map<String, Object> result = new LinkedHashMap<>(publicStatus());
        result.put("startedAt", startedAt);
        result.put("updatedAt", Instant.now());
        result.put("scope", "本次运行的应用层调用，包含业务重试、查询改写和分析；重启清零，不包含 SDK 内部重试或其他应用的用量。");
        result.put("models", java.util.List.of(modelStatus(Kind.CHAT), modelStatus(Kind.EMBEDDING)));
        Map<String, Object> quota = new LinkedHashMap<>();
        quota.put("status", "NOT_CONNECTED");
        quota.put("remainingTokens", null);
        quota.put("balance", null);
        quota.put("message", "尚未接入账户额度查询，请在百炼控制台核对免费额度、有效期与账户余额。");
        result.put("quota", quota);
        return result;
    }

    private Map<String, Object> modelStatus(Kind kind) {
        Counters item = counters.get(kind);
        ModelConfig config = models.get(kind);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind.name());
        row.put("name", localTest ? (kind == Kind.CHAT ? "本地固定回复" : "本地向量替身") : config.name);
        row.put("provider", localTest ? "本地测试" : config.provider);
        row.put("state", localTest ? "LOCAL_TEST" : !config.configured || config.name.isBlank() ? "UNCONFIGURED" : item.lastOutcome);
        row.put("calls", item.calls);
        row.put("succeeded", item.succeeded);
        row.put("failed", item.failed);
        row.put("inFlight", item.inFlight);
        row.put("inputTokens", item.inputReports == 0 ? null : item.inputTokens);
        row.put("outputTokens", item.outputReports == 0 ? null : item.outputTokens);
        row.put("totalTokens", item.tokenReports == 0 ? null : item.totalTokens);
        row.put("tokenReports", item.tokenReports);
        row.put("missingTokenReports", item.succeeded - item.tokenReports);
        long completed = item.succeeded + item.failed;
        row.put("averageLatencyMs", completed == 0 ? null : Math.round(item.durationNanos / 1_000_000.0 / completed));
        row.put("lastSuccessAt", item.lastSuccessAt);
        row.put("lastFailureAt", item.lastFailureAt);
        row.put("lastFailure", item.lastFailure);
        return row;
    }

    public record Failure(String code, String message) {}

    /** 只向页面提供预定义说明，原始错误可能带请求内容和认证信息。 */
    public static Failure failure(Throwable error) {
        StringBuilder chain = new StringBuilder();
        for (int i = 0; error != null && i < 8; i++, error = error.getCause()) {
            chain.append(error.getClass().getSimpleName()).append(' ').append(error.getMessage()).append(' ');
        }
        String text = chain.toString().toLowerCase(Locale.ROOT);
        if (text.contains("arrearage") || text.contains("insufficient_quota") || text.contains("insufficientquota") || text.contains("allocationquota")
                || text.contains("quotaexceeded") || text.contains("insufficient balance") || text.contains("欠费") || text.contains("额度用尽") || text.contains("余额不足"))
            return new Failure("QUOTA_EXHAUSTED", "模型额度或账户余额不足，请管理员到服务商控制台核对。");
        if (text.contains("invalid_api_key") || text.contains("invalidapikey") || text.contains("unauthorized") || text.contains("401") || text.contains("403"))
            return new Failure("AUTH_FAILED", "模型服务鉴权失败，请管理员检查密钥和访问权限。");
        if (text.contains("429") || text.contains("rate_limit") || text.contains("ratelimit") || text.contains("throttl"))
            return new Failure("RATE_LIMITED", "模型服务暂时限流，请稍后重试。");
        if (text.contains("timeout") || text.contains("timed out"))
            return new Failure("TIMEOUT", "模型服务响应超时，请稍后重试。");
        if (text.contains("connectexception") || text.contains("unknownhost") || text.contains("connection refused"))
            return new Failure("UNAVAILABLE", "暂时无法连接模型服务，请稍后重试。");
        return new Failure("MODEL_ERROR", "回复生成失败，请稍后重试");
    }

    private static boolean configured(String key) {
        if (key == null || key.isBlank()) return false;
        String lower = key.toLowerCase(Locale.ROOT);
        return !lower.startsWith("your-") && !lower.startsWith("test-") && !lower.contains("${");
    }

    private static boolean isDashscope(String baseUrl) {
        try {
            String host = URI.create(baseUrl).getHost();
            return host != null && (host.equals("dashscope.aliyuncs.com") || host.endsWith(".aliyuncs.com"));
        } catch (IllegalArgumentException ignored) { return false; }
    }

    private record ModelConfig(String name, String provider, boolean configured) {}
    private static class Counters {
        long calls, succeeded, failed, inFlight, durationNanos;
        long inputTokens, outputTokens, totalTokens, inputReports, outputReports, tokenReports;
        String lastOutcome = "UNCHECKED";
        Instant lastSuccessAt, lastFailureAt;
        Failure lastFailure;
    }
}
