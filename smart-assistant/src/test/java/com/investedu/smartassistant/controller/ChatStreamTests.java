package com.investedu.smartassistant.controller;

import com.investedu.smartassistant.retriever.HybridRetriever;
import com.investedu.smartassistant.service.*;
import com.investedu.smartassistant.util.AuthContext;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ChatStreamTests {
    private MockMvc mvc;
    private ChatLanguageModel model;
    private ChatMessageService messages;
    private QueryRewriter rewriter;

    @BeforeEach
    void setup() {
        ChatController controller = new ChatController();
        ReflectionTestUtils.setField(controller, "chatExecutor", (java.util.concurrent.Executor) java.util.concurrent.ForkJoinPool.commonPool());
        AuthContext auth = mock(AuthContext.class);
        when(auth.requireUserId()).thenReturn(55L);
        ReflectionTestUtils.setField(controller, "authContext", auth);
        ReflectionTestUtils.setField(controller, "chatSessionService", mock(ChatSessionService.class));
        ReflectionTestUtils.setField(controller, "riskAssessmentService", mock(RiskAssessmentService.class));
        messages = mock(ChatMessageService.class);
        when(messages.listMessages(anyString())).thenReturn(List.of());
        ReflectionTestUtils.setField(controller, "chatMessageService", messages);
        rewriter = mock(QueryRewriter.class);
        when(rewriter.rewrite(anyString())).thenReturn("交易规则");
        ReflectionTestUtils.setField(controller, "queryRewriter", rewriter);
        HybridRetriever retriever = mock(HybridRetriever.class);
        when(retriever.retrieve(anyString(), anyInt())).thenReturn(List.of());
        ReflectionTestUtils.setField(controller, "hybridRetriever", retriever);
        ReflectionTestUtils.setField(controller, "answerSourceService", new AnswerSourceService());
        model = mock(ChatLanguageModel.class);
        ResponseValidator validator = new ResponseValidator(model, new AnswerSourceService());
        ReflectionTestUtils.setField(controller, "responseValidator", validator);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void rejectedDraftNeverReachesSseOrHistory() throws Exception {
        String accepted = "学习交易规则。\n风险提示：投资可能亏损。\n法规来源：本次未检索到相关资料。";
        when(model.generate(anyString())).thenReturn("稳赚必涨", accepted);
        String body = stream();
        assertFalse(body.contains("稳赚"));
        assertTrue(body.contains("风险提示"));
        assertTrue(body.contains("event:done"));
        verify(model, times(2)).generate(anyString());
        verify(messages).saveMessage(eq("owned"), eq(55L), eq("assistant"),
                contains("本次未检索到可核验的法规来源"), eq("[]"));
        verify(messages, never()).saveMessage(eq("owned"), eq(55L), eq("assistant"), contains("稳赚"), anyString());
    }

    @Test
    void invalidOutputsExhaustRetriesAndOnlySendFallback() throws Exception {
        when(model.generate(anyString())).thenReturn("风险很小，《规则》即可");
        String body = stream();
        assertTrue(body.contains("暂时无法生成通过校验的回答"));
        assertFalse(body.contains("风险很小"));
        verify(model, times(3)).generate(anyString());
    }

    @Test
    void generationFailureProducesErrorEventWithoutAssistantRecord() throws Exception {
        when(rewriter.rewrite(anyString())).thenThrow(new IllegalStateException("provider down"));
        String body = stream();
        assertTrue(body.contains("event:error"));
        assertFalse(body.contains("provider down"));
        verify(messages, never()).saveMessage(eq("owned"), eq(55L), eq("assistant"), anyString(), anyString());
    }

    private String stream() throws Exception {
        MvcResult pending = mvc.perform(post("/api/chat/stream").contentType("application/json")
                        .content("{\"sessionId\":\"owned\",\"message\":\"交易规则是什么\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        pending.getAsyncResult(10_000);
        return mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void quotaFailureProducesSafeActionableMessageAndNoAssistantRecord() throws Exception {
        when(rewriter.rewrite(anyString())).thenThrow(new RuntimeException("insufficient_quota secret-provider-key"));
        String body = stream();
        assertTrue(body.contains("额度或账户余额不足"));
        assertFalse(body.contains("secret-provider-key"));
        verify(messages, never()).saveMessage(eq("owned"), eq(55L), eq("assistant"), anyString(), anyString());
    }
}
