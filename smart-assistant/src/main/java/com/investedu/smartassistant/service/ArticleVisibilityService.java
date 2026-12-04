package com.investedu.smartassistant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.mapper.ArticleMapper;
import dev.langchain4j.data.segment.TextSegment;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/** 在检索结果进入模型之前过滤已下架、已删除或来源标识损坏的文章片段。 */
@Service
public class ArticleVisibilityService {
    private final ArticleMapper articleMapper;

    public ArticleVisibilityService(ArticleMapper articleMapper) {
        this.articleMapper = articleMapper;
    }

    public List<TextSegment> retainPublished(List<TextSegment> segments) {
        Set<Long> ids = segments.stream().filter(this::isArticle)
                .map(this::articleId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> published = ids.isEmpty() ? Set.of() : articleMapper.selectList(
                        new QueryWrapper<Article>().select("id").in("id", ids).eq("status", 1))
                .stream().map(Article::getId).collect(Collectors.toSet());
        // 查询失败时向上传递，不能把未知状态的文章当成已发布继续回答。
        return segments.stream().filter(segment -> !isArticle(segment)
                || (articleId(segment) != null && published.contains(articleId(segment)))).toList();
    }

    private boolean isArticle(TextSegment segment) {
        Map<String, Object> metadata = segment.metadata().toMap();
        return metadata.containsKey("article_id") || "article".equals(metadata.get("ref_type"));
    }

    private Long articleId(TextSegment segment) {
        Object id = segment.metadata().toMap().get("article_id");
        try {
            long value = Long.parseLong(String.valueOf(id));
            return value > 0 ? value : null;
        } catch (NumberFormatException error) {
            return null;
        }
    }
}
