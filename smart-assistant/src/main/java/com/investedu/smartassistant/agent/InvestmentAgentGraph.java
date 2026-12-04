package com.investedu.smartassistant.agent;

import com.investedu.smartassistant.entity.RiskAssessment;
import com.investedu.smartassistant.retriever.HybridRetriever;
import com.investedu.smartassistant.service.AnswerSourceService;
import com.investedu.smartassistant.service.ChatSessionService;
import com.investedu.smartassistant.service.QueryRewriter;
import com.investedu.smartassistant.service.ResponseValidator;
import com.investedu.smartassistant.service.RiskAssessmentService;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 复用已有问答服务的分支流程；缺失的模拟服务明确返回不可用。 */
@Service
public class InvestmentAgentGraph {
    private final RiskAssessmentService assessmentService;
    private final QueryRewriter queryRewriter;
    private final HybridRetriever retriever;
    private final ResponseValidator validator;
    private final ChatLanguageModel chatModel;
    private final AnswerSourceService sourceService;
    private final ChatSessionService sessionService;

    public InvestmentAgentGraph(RiskAssessmentService assessmentService, QueryRewriter queryRewriter,
                                HybridRetriever retriever, ResponseValidator validator, ChatLanguageModel chatModel,
                                AnswerSourceService sourceService, ChatSessionService sessionService) {
        this.assessmentService = assessmentService;
        this.queryRewriter = queryRewriter;
        this.retriever = retriever;
        this.validator = validator;
        this.chatModel = chatModel;
        this.sourceService = sourceService;
        this.sessionService = sessionService;
    }

    public GraphState invoke(Long userId, String sessionId, String input, Map<String, Object> extraContext) {
        if (userId == null) throw new IllegalArgumentException("缺少用户身份");
        if (sessionId != null && !sessionId.isBlank()) sessionService.requireOwned(userId, sessionId);
        GraphState state = new GraphState();
        if (input == null || input.isBlank()) {
            state.setIntent("unknown");
            state.setFinalAnswer("请输入完整的问题。");
            return state;
        }
        RiskAssessment assessment = assessmentService.getLatestValid(userId);
        boolean validAssessment = assessment != null;
        if (validAssessment) {
            state.setRiskAssessment(assessment);
            state.setRiskLevelCode(assessmentService.levelByName(assessment.getLevel()).code);
        }
        if ((extraContext != null && extraContext.containsKey("holdings"))
                || input.contains("模拟") || input.contains("组合诊断")) {
            state.setIntent("simulation");
            state.setError("SIMULATION_NOT_AVAILABLE");
            state.setFinalAnswer("模拟组合诊断服务尚未接通，暂时无法计算适当性、风险分或收益。您可以先学习相关产品的交易规则与风险。");
            return state;
        }
        if (input.contains("测评") || input.contains("风险等级") || input.contains("风险承受")) {
            state.setIntent("risk_assessment");
            state.setFinalAnswer(validAssessment
                    ? "您最近一次有效测评为 " + state.getRiskLevelCode() + "（" + assessment.getLevel()
                        + "），有效期至 " + assessment.getExpiresAt().toLocalDate() + "。测评仅供学习参考，投资仍有亏损风险。"
                    : "您尚无有效的风险测评结果，请先到风险测评页面完成问卷。系统不会根据一句提问推断您的风险等级。");
            return state;
        }
        String rewritten = queryRewriter.rewrite(input);
        if (QueryRewriter.isChat(rewritten)) {
            state.setIntent("chat");
            state.setFinalAnswer(chatModel.generate("你是入市教育助手，请友好简短地回答，不提供具体买卖建议。用户：" + input));
            return state;
        }
        state.setIntent("rule_lookup");
        List<TextSegment> relevant = retriever.retrieve(rewritten, 4);
        state.setSources(sourceService.extract(relevant));
        String context = relevant.stream().map(TextSegment::text).collect(Collectors.joining("\n\n"));
        String profile = validAssessment ? state.getRiskLevelCode() + "（" + assessment.getLevel() + "）" : "无有效测评";
        state.setFinalAnswer(validator.generateWithValidation(
                "你是投教助手，仅解释规则与风险，不提供具体买卖建议。用户测评：" + profile
                        + "。必须包含风险提示与法规来源，来源仅使用以下资料；资料为空时明确说明未检索到，不得编造。\n资料：\n"
                        + context + "\n用户问题：" + input, 2, relevant));
        return state;
    }

    /** 查询个人画像只读取用户自己的最新测评；不使用其他用户数据。 */
    public String currentRiskProfile(Long userId) {
        if (userId == null) return "你尚未完成风险测评，请先完成测评。";
        RiskAssessment assessment = assessmentService.getLatestValid(userId);
        if (assessment == null) {
            return "你目前没有有效的风险测评记录，请先完成测评。";
        }
        RiskAssessmentService.LevelInfo level = assessmentService.levelByName(assessment.getLevel());
        return "你的最近一次有效测评为 " + level.code + "（" + level.name + "），有效期至 "
                + assessment.getExpiresAt().toLocalDate() + "。测评仅供学习参考，投资仍有亏损风险。";
    }

    /** 不伪造未接入交易与持仓服务，不输出静态账户余额或虚拟行情。 */
    public String simulationStatus(Long userId) {
        if (userId == null) return "模拟组合服务尚未接通；当前不会创建组合、读取持仓或计算收益。";
        return "模拟组合诊断服务尚未接通，无法校验产品适当性或计算模拟收益；当前不会读取您的账户持仓。";
    }
}
