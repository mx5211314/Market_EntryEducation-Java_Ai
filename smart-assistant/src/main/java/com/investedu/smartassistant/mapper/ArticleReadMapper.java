package com.investedu.smartassistant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.investedu.smartassistant.entity.ArticleRead;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ArticleReadMapper extends BaseMapper<ArticleRead> {
    // 唯一键保证重复访问与并发访问都只产生一条阅读记录。
    @Insert("""
            INSERT INTO article_read (user_id, article_id, first_read_at, last_read_at)
            VALUES (#{userId}, #{articleId}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE last_read_at = CURRENT_TIMESTAMP
            """)
    void markRead(@Param("userId") Long userId, @Param("articleId") Long articleId);

    @Select("""
            SELECT COUNT(*) FROM article_read r JOIN article a ON a.id = r.article_id
            WHERE r.user_id = #{userId} AND a.status = 1
            """)
    long countPublishedRead(@Param("userId") Long userId);

    @Select("""
            SELECT r.* FROM article_read r JOIN article a ON a.id = r.article_id
            WHERE r.user_id = #{userId} AND a.status = 1
            ORDER BY r.last_read_at DESC, r.id DESC LIMIT 6
            """)
    List<ArticleRead> recentPublished(@Param("userId") Long userId);
}
