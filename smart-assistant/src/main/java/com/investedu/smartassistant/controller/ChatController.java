package com.investedu.smartassistant.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.investedu.smartassistant.agent.InvestmentAgentGraph;
import com.investedu.smartassistant.monitoring.ModelUsageService;
import com.investedu.smartassistant.agent.GraphState;
import com.investedu.smartassistant.entity.ChatMessage;
import com.investedu.smartassistant.entity.ChatSession;
import com.investedu.smartassistant.entity.RiskAssessment;
import com.investedu.smartassistant.entity.User;
import com.investedu.smartassistant.retriever.HybridRetriever;
import com.investedu.smartassistant.service.ChatMessageService;
import com.investedu.smartassistant.service.ChatSessionService;
import com.investedu.smartassistant.service.QueryRewriter;
import com.investedu.smartassistant.service.ResponseValidator;
import com.investedu.smartassistant.service.RiskAssessmentService;
import com.investedu.smartassistant.service.AnswerSourceService;
import com.investedu.smartassistant.util.AuthContext;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class ChatController {

    @Autowired
    private ChatLanguageModel chatLanguageModel;

    @Autowired
    private HybridRetriever hybridRetriever;

    @Autowired
    private InvestmentAgentGraph investmentAgentGraph;

    @Autowired
    private QueryRewriter queryRewriter;

    @Autowired
    private ResponseValidator responseValidator;

    @Autowired
    private ChatMessageService chatMessageService;

    @Autowired
    private ChatSessionService chatSessionService;

    @Autowired
    private AuthContext authContext;

    @Autowired
    private RiskAssessmentService riskAssessmentService;

    @Autowired
    private AnswerSourceService answerSourceService;

    @Autowired
    @Qualifier("chatExecutor")
    private Executor chatExecutor;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String SYSTEM_PROMPT =
            "你是“入市教育智慧助手”，一个由金融法规知识驱动的智能伴学系统。\n" +
                    "你的使命是帮助投资者理解证券交易规则、融资融券业务、风险测评等金融知识，并引导他们通过模拟交易熟悉市场。\n" +
                    "回答风格请参考 DeepSeek：结构化、条理清晰、详细且友好。如果问题与金融无关，可以简短聊天，但最终引导回投资教育主题。\n" +
                    "回答中必须包含“风险提示”和“法规来源”（如果引用了知识库）。\n" +
                    "不要编造知识库中没有的法规，如果知识库无相关内容，请基于通用金融知识回答，并注明“仅供参考”。";

    /**
     * 获取会话列表
     */
    @GetMapping("/chat")
    public List<Map<String, Object>> getSessionList() {
        User user = authContext.requireUser();

        List<ChatSession> sessions = chatSessionService.listSessions(user.getId());
        Map<String, String> previews = chatMessageService.lastMessagePreviews(user.getId());
        return sessions.stream().map(session -> {
            Map<String, Object> map = new HashMap<>();
            map.put("sessionId", session.getSessionId());
            map.put("title", session.getTitle());
            map.put("createdAt", session.getCreatedAt());
            map.put("updatedAt", session.getUpdatedAt());
            if (previews.containsKey(session.getSessionId()))
                map.put("lastMessage", previews.get(session.getSessionId()));
            return map;
        }).collect(Collectors.toList());
    }

    /**
     * 同步问答接口（支持持久化会话）
     */
    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody Map<String, String> request) {
        String sessionId = request.getOrDefault("sessionId", "");
        String userMessage = request.get("message");
        if (userMessage == null || userMessage.trim().isEmpty()) {
            return Map.of("reply", "您好，请问有什么可以帮您的？");
        }

        Long userId = authContext.requireUserId();
        userMessage = userMessage.trim();
        if (userMessage.length() > 5000) throw new IllegalArgumentException("问题不能超过 5000 个字符");
        if (userMessage.length() < 2) return Map.of("reply", "请输入完整的问题。");

        // 创建或更新会话
        if (sessionId.isEmpty()) {
            ChatSession newSession = chatSessionService.createSession(userId, userMessage.substring(0, Math.min(20, userMessage.length())));
            sessionId = newSession.getSessionId();
        } else {
            chatSessionService.touchSession(userId, sessionId);
        }

        List<Map<String, String>> history = chatMessageService.modelHistory(sessionId);
        chatMessageService.saveMessage(sessionId, userId, "user", userMessage);

        // 意图重写与回答生成
        String rewritten = queryRewriter.rewrite(userMessage);
        String riskProfile = riskProfilePrompt(userId);
        String reply;
        List<Map<String, Object>> sources = List.of();
        if (QueryRewriter.isChat(rewritten)) {
            reply = chatWithHistory(history, userMessage, riskProfile);
        } else {
            List<TextSegment> relevant = hybridRetriever.retrieve(rewritten, 4);
            String context = relevant.stream().map(TextSegment::text).collect(Collectors.joining("\n\n"));
            sources = answerSourceService.extract(relevant);
            reply = responseValidator.generateWithValidation(buildFinancePrompt(context, userMessage, history, riskProfile), 2, relevant);
        }

        // 保存助手消息
        chatMessageService.saveMessage(sessionId, userId, "assistant", reply, toJson(sources));

        return Map.of("reply", reply, "sessionId", sessionId, "sources", sources);
    }

    /**
     * 流式问答接口（SSE，支持持久化会话）
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody Map<String, String> request) {
        Long userId = authContext.requireUserId();
        SseEmitter emitter = new SseEmitter(180_000L);
        AtomicBoolean closed = new AtomicBoolean();
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> closed.set(true));
        emitter.onError(error -> closed.set(true));
        String sessionId = request.get("sessionId");
        sessionId = sessionId == null ? "" : sessionId.trim();
        String userMessage = request.get("message");
        if (userMessage == null || userMessage.trim().length() < 2) {
            sendSingleSseEvent(emitter, "请输入完整的问题。");
            return emitter;
        }
        userMessage = userMessage.trim();
        if (userMessage.length() > 5000) {
            sendSingleSseEvent(emitter, "问题不能超过 5000 个字符。");
            return emitter;
        }
        if (sessionId.isEmpty()) {
            sessionId = chatSessionService.createSession(userId,
                    userMessage.substring(0, Math.min(20, userMessage.length()))).getSessionId();
        } else {
            chatSessionService.touchSession(userId, sessionId);
        }
        List<Map<String, String>> history = chatMessageService.modelHistory(sessionId);
        chatMessageService.saveMessage(sessionId, userId, "user", userMessage);
        final String finalSessionId = sessionId;
        final String finalUserMessage = userMessage;
        final String riskProfile = riskProfilePrompt(userId);
        try {
        chatExecutor.execute(() -> {
            try {
                String rewritten = queryRewriter.rewrite(finalUserMessage);
                if (closed.get()) return;
                String reply;
                List<Map<String, Object>> sources = List.of();
                if (QueryRewriter.isChat(rewritten)) {
                    reply = chatWithHistory(history, finalUserMessage, riskProfile);
                } else {
                    List<TextSegment> relevant = hybridRetriever.retrieve(rewritten, 4);
                    String context = relevant.stream().map(TextSegment::text).collect(Collectors.joining("\n\n"));
                    sources = answerSourceService.extract(relevant);
                    // 先校验整段回答，再发送；被拒绝的模型输出不进入页面和历史记录。
                    reply = responseValidator.generateWithValidation(
                            buildFinancePrompt(context, finalUserMessage, history, riskProfile), 2, relevant);
                }
                if (closed.get()) return;
                chatMessageService.saveMessage(finalSessionId, userId, "assistant", reply, toJson(sources));
                if (!sources.isEmpty()) emitter.send(SseEmitter.event().name("sources").data(sources));
                emitter.send(SseEmitter.event().data(Map.of("content", reply)));
                emitter.send(SseEmitter.event().name("done").data(Map.of("sessionId", finalSessionId)));
                emitter.complete();
            } catch (Exception error) {
                if (closed.get()) return;
                try {
                    emitter.send(SseEmitter.event().name("error")
                            .data(Map.of("message", ModelUsageService.failure(error).message())));
                    emitter.complete();
                } catch (Exception sendError) {
                    emitter.completeWithError(sendError);
                }
            }
        });
        } catch (RejectedExecutionException busy) {
            try {
                emitter.send(SseEmitter.event().name("error").data(Map.of("message", "当前咨询较多，请稍后重试")));
                emitter.complete();
            } catch (Exception error) { emitter.completeWithError(error); }
        }
        return emitter;
    }

    /**
     * Agent 引导接口（同步）
     */
    @PostMapping("/agent/guidance")
    public Map<String, String> agentGuidance(@RequestBody Map<String, String> request) {
        Long userId = authContext.requireUserId();
        String userInput = request.get("message");
        if (userInput == null || userInput.trim().length() < 2) {
            return Map.of("guidance", "请输入完整的问题，例如“我想了解融资融券交易规则”。");
        }
        userInput = userInput.trim();
        if (userInput.length() > 5000) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "问题不能超过 5000 个字符");
        }
        GraphState result = investmentAgentGraph.invoke(userId, request.get("sessionId"), userInput, Map.of());
        return Map.of("guidance", result.getFinalAnswer());
    }

    /**
     * 状态图 Agent 接口：意图分类 → 风测/检索/模拟 → 合规生成 → 校验重试
     */
    @PostMapping("/agent/graph")
    public Map<String, Object> agentGraph(@RequestBody Map<String, Object> request) {
        String userInput = request.get("message") instanceof String message ? message : null;
        if (userInput == null || userInput.trim().length() < 2 || userInput.length() > 5000) {
            return Map.of("reply", "请输入完整的问题。");
        }
        userInput = userInput.trim();

        Long userId = authContext.requireUserId();
        String sessionId = (String) request.getOrDefault("sessionId", "");

        Map<String, Object> extraContext = new HashMap<>();
        if (request.containsKey("holdings")) extraContext.put("holdings", request.get("holdings"));

        GraphState result = investmentAgentGraph.invoke(userId, sessionId, userInput, extraContext);

        Map<String, Object> response = new HashMap<>();
        response.put("reply", result.getFinalAnswer());
        response.put("intent", result.getIntent());
        if (result.getRiskAssessment() != null) {
            response.put("riskLevel", result.getRiskLevelCode());
        }
        if (result.getSources() != null && !result.getSources().isEmpty()) {
            response.put("sources", result.getSources());
        }
        if (result.getError() != null) {
            response.put("error", result.getError());
        }
        return response;
    }

    // ==================== 私有辅助方法 ====================

    /** 来源序列化失败不该影响回答，退化成没有来源即可 */
    private String toJson(List<Map<String, Object>> sources) {
        if (sources == null || sources.isEmpty()) return "[]";
        try {
            return objectMapper.writeValueAsString(sources);
        } catch (Exception e) {
            return null;
        }
    }

    private void sendSingleSseEvent(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().data(Map.of("content", message)));
            emitter.send(SseEmitter.event().name("done").data(Map.of("success", true)));
            emitter.complete();
        } catch (Exception e) {
            emitter.completeWithError(e);
        }
    }

    private String buildFinancePrompt(String context, String currentMsg, List<Map<String, String>> history, String riskProfile) {
        StringBuilder sb = new StringBuilder();
        sb.append(SYSTEM_PROMPT).append(riskProfile).append("\n\n");
        sb.append("历史对话：\n");
        for (Map<String, String> msg : history) {
            sb.append(msg.get("role")).append(": ").append(msg.get("content")).append("\n");
        }
        sb.append("当前问题：").append(currentMsg).append("\n");
        sb.append("知识库参考：\n").append(context.isEmpty() ? "无" : context).append("\n");
        sb.append("assistant: ");
        return sb.toString();
    }

    private String chatWithHistory(List<Map<String, String>> history, String currentMsg, String riskProfile) {
        StringBuilder sb = new StringBuilder();
        sb.append(SYSTEM_PROMPT).append(riskProfile).append("\n\n");
        for (Map<String, String> msg : history) {
            sb.append(msg.get("role")).append(": ").append(msg.get("content")).append("\n");
        }
        sb.append("user: ").append(currentMsg).append("\nassistant: ");
        return chatLanguageModel.generate(sb.toString()).trim();
    }

    /**
     * 只使用当前有效的测评；无有效结果时禁止推断用户的风险等级。
     */
    private String riskProfilePrompt(Long userId) {
        try {
            RiskAssessment latest = riskAssessmentService.getLatestValid(userId);
            if (latest == null) return "\n\n【用户风险画像】无有效风险测评，请提醒用户完成或更新测评；不要推断其风险等级或据此匹配产品。";
            RiskAssessmentService.LevelInfo info = riskAssessmentService.levelByName(latest.getLevel());
            return "\n\n【用户风险画像】该用户最近一次风险测评结果为「" + info.name + "」（" + info.code
                    + "，可承受产品风险等级不高于 R" + info.index + "）。" + info.summary
                    + "\n给出投资相关建议时必须贴合这一等级，不要推荐超出其承受能力的品种；"
                    + "若用户主动询问更高风险的业务，先说明其超出测评等级再作解释。";
        } catch (Exception e) {
            return "\n\n【用户风险画像】暂时无法读取有效测评，不得推断用户的风险等级或据此匹配产品。";
        }
    }
}
