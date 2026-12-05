package com.investedu.smartassistant.monitoring;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;

import java.util.List;
import java.util.Set;

/** 在 SDK 的 Response 尚未丢失 Token 元数据时统计，包含业务层重试。 */
public class MonitoredChatModel implements ChatLanguageModel {
    private final ChatLanguageModel delegate;
    private final ModelUsageService usage;

    public MonitoredChatModel(ChatLanguageModel delegate, ModelUsageService usage) {
        this.delegate = delegate;
        this.usage = usage;
    }

    @Override
    public Response<AiMessage> generate(List<ChatMessage> messages) {
        return usage.observe(ModelUsageService.Kind.CHAT, () -> delegate.generate(messages));
    }

    @Override
    public Response<AiMessage> generate(List<ChatMessage> messages, List<ToolSpecification> tools) {
        return usage.observe(ModelUsageService.Kind.CHAT, () -> delegate.generate(messages, tools));
    }

    @Override
    public Response<AiMessage> generate(List<ChatMessage> messages, ToolSpecification tool) {
        return usage.observe(ModelUsageService.Kind.CHAT, () -> delegate.generate(messages, tool));
    }

    @Override
    public Set<Capability> supportedCapabilities() { return delegate.supportedCapabilities(); }
}
