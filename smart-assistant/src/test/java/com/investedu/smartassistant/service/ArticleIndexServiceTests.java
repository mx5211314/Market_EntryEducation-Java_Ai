package com.investedu.smartassistant.service;

import com.investedu.smartassistant.entity.Article;
import com.investedu.smartassistant.mapper.ArticleMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleIndexServiceTests {
    @Test
    void withdrawalCleanupFailureIsVisibleAndCanBeRetried() {
        ArticleMapper mapper = mock(ArticleMapper.class);
        VectorStoreService vectors = mock(VectorStoreService.class);
        ArticleIndexService index = new ArticleIndexService(mapper, mock(DocumentProcessor.class), vectors);
        Article withdrawn = new Article();
        withdrawn.setId(7L);
        withdrawn.setStatus(2);
        doThrow(new IllegalStateException("vector store offline")).doNothing()
                .when(vectors).removeFor("article", "7");
        assertFalse(index.sync(withdrawn));
        when(mapper.selectById(7L)).thenReturn(withdrawn);
        assertEquals(true, index.reindex(7L).get("success"));
        verify(vectors, times(2)).removeFor("article", "7");
    }

    @Test
    void deletedArticleCanStillRetryIndexRemovalById() {
        ArticleMapper mapper = mock(ArticleMapper.class);
        VectorStoreService vectors = mock(VectorStoreService.class);
        ArticleIndexService index = new ArticleIndexService(mapper, mock(DocumentProcessor.class), vectors);
        doThrow(new IllegalStateException("vector store offline")).doNothing()
                .when(vectors).removeFor("article", "8");
        assertFalse(index.tryRemove(8L));
        assertEquals(true, index.reindex(8L).get("success"));
        verify(vectors, times(2)).removeFor("article", "8");
    }
}
