package com.investedu.smartassistant.production;

import com.investedu.smartassistant.entity.ChatMessage;
import com.investedu.smartassistant.mapper.ChatMessageMapper;
import com.investedu.smartassistant.service.ChatAnalysisService;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AnalysisCachingTests {
    @Test void sameMessagesReuseAnalysisAndNewMessageInvalidatesIt() {
        var service = new ChatAnalysisService();
        var mapper = mock(ChatMessageMapper.class);
        var model = mock(ChatLanguageModel.class);
        ReflectionTestUtils.setField(service, "chatMessageMapper", mapper);
        ReflectionTestUtils.setField(service, "chatLanguageModel", model);
        var first = new ChatMessage(); first.setId(1L); first.setContent("想学习风险");
        var second = new ChatMessage(); second.setId(2L); second.setContent("希望保持理性");
        when(mapper.selectList(any())).thenReturn(List.of(first), List.of(first), List.of(second, first));
        when(model.generate(anyString())).thenReturn("{\"primaryEmotion\":\"理性\",\"emotionScore\":60,\"riskLevel\":1}");
        assertEquals("理性", service.analyzeSession("owned").get("primaryEmotion"));
        assertEquals("理性", service.analyzeSession("owned").get("primaryEmotion"));
        verify(model, times(1)).generate(anyString());
        service.analyzeSession("owned");
        verify(model, times(2)).generate(anyString());
    }

    @Test void invalidOrFailedAnalysisDoesNotClaimTheUserIsCalm() {
        var service = new ChatAnalysisService();
        var model = mock(ChatLanguageModel.class);
        ReflectionTestUtils.setField(service, "chatLanguageModel", model);
        when(model.generate(anyString())).thenReturn("not json");
        assertEquals(false, service.analyzeText("学习").get("available"));
        assertEquals("", service.createDefaultAnalysis().get("primaryEmotion"));
    }
}
