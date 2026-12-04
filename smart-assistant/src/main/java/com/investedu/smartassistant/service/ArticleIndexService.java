package com.investedu.smartassistant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.mapper.ArticleMapper;
import dev.langchain4j.data.segment.TextSegment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Service
public class ArticleIndexService {
    private static final Logger log = LoggerFactory.getLogger(ArticleIndexService.class);
    private final ArticleMapper articleMapper;
    private final DocumentProcessor documentProcessor;
    private final VectorStoreService vectorStoreService;
    private final Object progressLock = new Object();
    private boolean running;
    private long total;
    private long completed;
    private long failed;
    private String error = "";

    public ArticleIndexService(ArticleMapper articleMapper, DocumentProcessor documentProcessor,
                               VectorStoreService vectorStoreService) {
        this.articleMapper = articleMapper;
        this.documentProcessor = documentProcessor;
        this.vectorStoreService = vectorStoreService;
    }

    /** 文章已保存时，索引服务故障不能伪装成正文保存失败。 */
    public boolean sync(Article article) {
        try {
            index(article);
            return true;
        } catch (RuntimeException e) {
            log.warn("文章 {} 索引同步失败，可通过重建接口重试", article.getId(), e);
            return false;
        }
    }

    private void index(Article article) {
        if (article.getId() == null) throw new IllegalArgumentException("文章必须先保存后再建立索引");
        if (!Integer.valueOf(1).equals(article.getStatus())) {
            remove(article.getId());
            return;
        }
        Map<String, String> metadata = Map.of(
                "ref_type", VectorStoreService.REF_ARTICLE, "article_id", article.getId().toString(),
                "title", article.getTitle() == null ? "" : article.getTitle(),
                "category", article.getCategory() == null ? "" : article.getCategory());
        List<TextSegment> segments = documentProcessor.splitText(article.getContent(),
                article.getTitle() == null ? "article-" + article.getId() : article.getTitle(), metadata);
        vectorStoreService.ingestFor(VectorStoreService.REF_ARTICLE, article.getId().toString(), segments);
    }

    public void remove(Long articleId) {
        vectorStoreService.removeFor(VectorStoreService.REF_ARTICLE, articleId.toString());
    }

    public boolean tryRemove(Long articleId) {
        try {
            remove(articleId);
            return true;
        } catch (RuntimeException error) {
            log.warn("文章 {} 已删除，向量清理待重试", articleId, error);
            return false;
        }
    }

    public Map<String, Object> reindex(Long articleId) {
        Article article = articleMapper.selectById(articleId);
        if (article == null) {
            boolean removed = tryRemove(articleId);
            return Map.of("success", removed, "message", removed ? "已清理已删除文章的索引" : "索引清理失败，请重试");
        }
        try {
            index(article);
            return Map.of("success", true, "articleId", articleId);
        } catch (RuntimeException e) {
            log.warn("文章 {} 重建索引失败", articleId, e);
            return Map.of("success", false, "message", "索引重建失败，请检查嵌入服务和向量库");
        }
    }

    public Map<String, Object> startReindexAll() {
        synchronized (progressLock) {
            if (running) return reindexProgress();
            running = true;
            total = 0;
            completed = 0;
            failed = 0;
            error = "";
            CompletableFuture.runAsync(this::reindexAll);
            return reindexProgress();
        }
    }

    private void reindexAll() {
        try {
            for (int pageNum = 1; ; pageNum++) {
                Page<Article> page = articleMapper.selectPage(new Page<>(pageNum, 100),
                        new QueryWrapper<Article>().orderByAsc("id"));
                synchronized (progressLock) { total = page.getTotal(); }
                for (Article article : page.getRecords()) {
                    try {
                        index(article);
                    } catch (RuntimeException e) {
                        synchronized (progressLock) { failed++; }
                        log.warn("文章 {} 批量重建失败", article.getId(), e);
                    } finally {
                        synchronized (progressLock) { completed++; }
                    }
                }
                if (pageNum >= page.getPages()) break;
            }
        } catch (RuntimeException e) {
            synchronized (progressLock) { error = "批量索引重建中断，请检查服务日志"; }
            log.warn("批量索引重建中断", e);
        } finally {
            synchronized (progressLock) { running = false; }
        }
    }

    public Map<String, Object> reindexProgress() {
        synchronized (progressLock) {
            return Map.of("running", running, "total", total, "completed", completed,
                    "failed", failed, "error", error);
        }
    }
}
