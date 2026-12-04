package com.investedu.smartassistant.service;

import dev.langchain4j.data.segment.TextSegment;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 引用仅取自检索片段已有的元数据。 */
@Service
public class AnswerSourceService {
    public List<Map<String, Object>> extract(List<TextSegment> segments) {
        Map<List<String>, Map<String, Object>> sources = new LinkedHashMap<>();
        if (segments == null) return List.of();
        for (TextSegment segment : segments) {
            if (segment == null) continue;
            Map<String, Object> metadata = segment.metadata().toMap();
            String source = text(metadata.get("source"));
            String articleId = text(metadata.get("article_id"));
            String ruleId = text(metadata.get("rule_id"));
            if (source.isBlank() && articleId.isBlank()) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("source", source);
            item.put("title", metadata.getOrDefault("title", source));
            item.put("ruleId", ruleId);
            item.put("titlePath", text(metadata.get("title_path")));
            if (!articleId.isBlank()) {
                item.put("articleId", articleId);
                if (articleId.matches("[0-9]+")) item.put("url", "/knowledge/" + articleId);
            }
            sources.putIfAbsent(List.of(source, articleId, ruleId, text(metadata.get("title_path"))), item);
        }
        return new ArrayList<>(sources.values());
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
