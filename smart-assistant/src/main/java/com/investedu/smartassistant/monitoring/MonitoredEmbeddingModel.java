package com.investedu.smartassistant.monitoring;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;

import java.util.List;

public class MonitoredEmbeddingModel implements EmbeddingModel {
    private final EmbeddingModel delegate;
    private final ModelUsageService usage;

    public MonitoredEmbeddingModel(EmbeddingModel delegate, ModelUsageService usage) {
        this.delegate = delegate;
        this.usage = usage;
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
        return usage.observe(ModelUsageService.Kind.EMBEDDING, () -> delegate.embedAll(segments));
    }

    @Override
    public int dimension() { return delegate.dimension(); }
}
