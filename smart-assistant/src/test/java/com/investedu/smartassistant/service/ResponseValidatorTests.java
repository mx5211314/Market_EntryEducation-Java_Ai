package com.investedu.smartassistant.service;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ResponseValidatorTests {
    private final ChatLanguageModel model = mock(ChatLanguageModel.class);
    private final ResponseValidator validator = new ResponseValidator(model, new AnswerSourceService());
    private final TextSegment evidence = TextSegment.from("第一条 交易应遵守相关规则。", new Metadata(Map.of(
            "source", "交易规则.pdf", "title", "交易规则", "rule_id", "第一条")));

    @Test
    void fabricatedLawCannotPassWithOnlyRequiredLabels() {
        when(model.generate(anyString())).thenReturn("《虚构获利法》第九十九条规定可以免于核查。\n风险提示：自行承担损失。\n法规来源：《虚构获利法》第九十九条");
        String result = validator.generateWithValidation("测试问题", 2, List.of(evidence));
        assertTrue(result.startsWith("暂时无法生成通过校验的回答"));
        assertFalse(result.contains("虚构获利法"));
        verify(model, times(3)).generate(anyString());
    }

    @Test
    void sourceIsResolvedFromRetrievedMetadataAfterRejectedDraft() {
        when(model.generate(anyString())).thenReturn(
                "《交易规则》第九十九条允许自由交易。\n风险提示：可能发生损失。\n法规来源：[1]",
                "《交易规则》第一条要求遵守规则。[1]\n风险提示：可能发生损失。\n法规来源：[1]");
        String result = validator.generateWithValidation("测试问题", 2, List.of(evidence));
        assertTrue(result.contains("《交易规则》第一条"));
        assertTrue(result.endsWith("法规来源：[1] 交易规则（第一条）"));
        assertFalse(result.contains("第九十九条"));
        verify(model, times(2)).generate(anyString());
    }

    @Test
    void unknownSourceIdIsRejectedEvenWithValidLawName() {
        when(model.generate(anyString())).thenReturn("《交易规则》第一条要求谨慎。\n风险提示：可能亏损。\n法规来源：[2]");
        assertTrue(validator.generateWithValidation("测试问题", 0, List.of(evidence)).startsWith("暂时无法"));
    }

    @Test
    void noEvidenceRequiresExplicitUnverifiedNotice() {
        when(model.generate(anyString())).thenReturn("可以先学习基础知识。\n风险提示：投资可能亏损。\n法规来源：本次未检索到相关资料。");
        String result = validator.generateWithValidation("测试问题", 0, List.of());
        assertTrue(result.endsWith("法规来源：本次未检索到可核验的法规来源，仅供学习参考。"));
        assertFalse(result.startsWith("暂时无法"));
    }

    @Test
    void inventedLawInBodyIsRejectedEvenWhenSourceClaimsNoEvidence() {
        when(model.generate(anyString())).thenReturn("《虚构规则》第一条允许交易。\n风险提示：自行承担损失。\n法规来源：本次未检索到相关资料。");
        assertTrue(validator.generateWithValidation("测试问题", 0).startsWith("暂时无法"));
    }

    @Test
    void emptyRiskDescriptionCannotPass() {
        when(model.generate(anyString())).thenReturn("学习知识。\n风险提示：\n法规来源：[1]");
        assertTrue(validator.generateWithValidation("测试问题", 0, List.of(evidence)).startsWith("暂时无法"));
    }

    @Test
    void titlesAndClausesFromDifferentSourcesCannotBeCombined() {
        TextSegment other = TextSegment.from("第二条 另一份资料。", new Metadata(Map.of(
                "source", "其他规则.pdf", "title", "其他规则", "rule_id", "第二条")));
        when(model.generate(anyString())).thenReturn("《交易规则》第二条提出要求。\n风险提示：可能亏损。\n法规来源：[1]、[2]");
        assertTrue(validator.generateWithValidation("测试问题", 0, List.of(evidence, other)).startsWith("暂时无法"));
    }
}
