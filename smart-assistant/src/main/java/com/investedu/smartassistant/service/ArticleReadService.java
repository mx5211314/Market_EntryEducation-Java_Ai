package com.investedu.smartassistant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.entity.ArticleRead;
import com.investedu.smartassistant.mapper.ArticleReadMapper;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ArticleReadService {
    private final ArticleReadMapper readMapper;
    private final ArticleService articleService;

    public ArticleReadService(ArticleReadMapper readMapper, ArticleService articleService) {
        this.readMapper = readMapper;
        this.articleService = articleService;
    }

    public Set<Long> readIdsIn(Long userId, Collection<Long> articleIds) {
        if (userId == null || articleIds == null || articleIds.isEmpty()) return Set.of();
        return readMapper.selectList(new QueryWrapper<ArticleRead>()
                        .eq("user_id", userId).in("article_id", articleIds)).stream()
                .map(ArticleRead::getArticleId).collect(Collectors.toSet());
    }

    public void markRead(Long userId, Long articleId) {
        if (userId != null && articleId != null) readMapper.markRead(userId, articleId);
    }

    public Map<String, Object> studyStats(Long userId) {
        long total = articleService.countPublished();
        long readCount = readMapper.countPublishedRead(userId);
        List<ArticleRead> records = readMapper.recentPublished(userId);
        Map<Long, Article> articles = articleService.mapByIds(records.stream().map(ArticleRead::getArticleId).toList());
        List<Map<String, Object>> recent = records.stream().filter(r -> articles.containsKey(r.getArticleId()))
                .map(r -> {
                    Article article = articles.get(r.getArticleId());
                    Map<String, Object> item = new HashMap<>();
                    item.put("articleId", r.getArticleId());
                    item.put("title", article.getTitle());
                    item.put("category", article.getCategory());
                    item.put("lastReadAt", r.getLastReadAt());
                    return item;
                }).toList();
        return Map.of("total", total, "readCount", readCount, "percent",
                total == 0 ? 0L : Math.min(100L, Math.round(readCount * 100.0 / total)), "recent", recent);
    }
}
