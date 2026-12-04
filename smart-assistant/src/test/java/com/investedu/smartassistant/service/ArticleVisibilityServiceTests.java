package com.investedu.smartassistant.service;

import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.mapper.ArticleMapper;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArticleVisibilityServiceTests {
    @Test
    void filtersWithdrawnDeletedAndMalformedArticlesWhileKeepingPublicDocuments() {
        ArticleMapper mapper = mock(ArticleMapper.class);
        Article published = new Article();
        published.setId(1L);
        when(mapper.selectList(any())).thenReturn(List.of(published));
        TextSegment valid = article("1");
        TextSegment withdrawn = article("2");
        TextSegment deleted = article("3");
        TextSegment malformed = article("bad");
        TextSegment missingId = TextSegment.from("损坏元数据", Metadata.from("ref_type", "article"));
        TextSegment document = TextSegment.from("公开法规", Metadata.from("source", "公开文件.pdf"));

        assertEquals(List.of(valid, document), new ArticleVisibilityService(mapper)
                .retainPublished(List.of(valid, withdrawn, deleted, malformed, missingId, document)));
        verify(mapper, times(1)).selectList(any());
    }

    @Test
    void databaseFailureDoesNotAllowStaleArticlesThrough() {
        ArticleMapper mapper = mock(ArticleMapper.class);
        when(mapper.selectList(any())).thenThrow(new IllegalStateException("database unavailable"));
        assertThrows(IllegalStateException.class,
                () -> new ArticleVisibilityService(mapper).retainPublished(List.of(article("1"))));
    }

    private TextSegment article(String id) {
        return TextSegment.from("文章 " + id, new Metadata(Map.of("ref_type", "article", "article_id", id)));
    }
}
