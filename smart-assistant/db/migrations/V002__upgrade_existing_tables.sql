-- MySQL 8.0 / 8.4：兼容已有表，只添加缺失列与索引，不覆盖用户数据。
-- 先执行 V001；本脚本可以重复执行。创建唯一索引遇到历史重复数据时会明确失败。
SET NAMES utf8mb4;
DROP PROCEDURE IF EXISTS market_add_column;
DROP PROCEDURE IF EXISTS market_add_index;
DELIMITER $$
CREATE PROCEDURE market_add_column(IN target_table VARCHAR(64), IN target_column VARCHAR(64), IN definition TEXT)
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = target_table AND column_name = target_column) THEN
        SET @market_ddl = CONCAT('ALTER TABLE `', target_table, '` ADD COLUMN `', target_column, '` ', definition);
        PREPARE market_stmt FROM @market_ddl;
        EXECUTE market_stmt;
        DEALLOCATE PREPARE market_stmt;
    END IF;
END$$
CREATE PROCEDURE market_add_index(IN target_table VARCHAR(64), IN target_index VARCHAR(64), IN definition TEXT)
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
                   AND table_name = target_table AND index_name = target_index) THEN
        SET @market_ddl = CONCAT('ALTER TABLE `', target_table, '` ADD ', definition);
        PREPARE market_stmt FROM @market_ddl;
        EXECUTE market_stmt;
        DEALLOCATE PREPARE market_stmt;
    END IF;
END$$
DELIMITER ;

CALL market_add_column('user', 'username', 'VARCHAR(255)');
CALL market_add_column('user', 'password', 'VARCHAR(255)');
CALL market_add_column('user', 'nickname', 'VARCHAR(255)');
CALL market_add_column('user', 'role', 'VARCHAR(32) DEFAULT ''USER''');
CALL market_add_column('user', 'gender', 'VARCHAR(32)');
CALL market_add_column('user', 'age', 'INT');
CALL market_add_column('user', 'signature', 'VARCHAR(2000)');
CALL market_add_column('user', 'status', 'INT DEFAULT 1');
CALL market_add_column('user', 'avatar', 'VARCHAR(2000)');
CALL market_add_column('user', 'phone', 'VARCHAR(32)');
CALL market_add_column('user', 'openid', 'VARCHAR(255)');
CALL market_add_column('user', 'github_id', 'BIGINT');
CALL market_add_column('user', 'created_at', 'DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6)');
CALL market_add_index('user', 'idx_user_username', 'KEY idx_user_username (username)');
CALL market_add_index('user', 'idx_user_github', 'KEY idx_user_github (github_id)');
CALL market_add_index('user', 'idx_user_openid', 'KEY idx_user_openid (openid)');
CALL market_add_column('assessment_question', 'text', 'VARCHAR(1000)');
CALL market_add_column('assessment_question', 'options_json', 'LONGTEXT');
CALL market_add_column('assessment_question', 'dimension', 'VARCHAR(50)');
CALL market_add_column('assessment_question', 'sort_order', 'INT');
CALL market_add_column('assessment_question', 'status', 'INT DEFAULT 1');
CALL market_add_index('assessment_question', 'idx_question_active_sort', 'KEY idx_question_active_sort (status, sort_order)');
CALL market_add_column('article', 'title', 'VARCHAR(255)');
CALL market_add_column('article', 'category', 'VARCHAR(100)');
CALL market_add_column('article', 'summary', 'VARCHAR(1000)');
CALL market_add_column('article', 'content', 'LONGTEXT');
CALL market_add_column('article', 'cover_image', 'VARCHAR(1000)');
CALL market_add_column('article', 'tags', 'VARCHAR(255)');
CALL market_add_column('article', 'author', 'VARCHAR(100)');
CALL market_add_column('article', 'read_count', 'INT DEFAULT 0');
CALL market_add_column('article', 'status', 'INT DEFAULT 0');
CALL market_add_column('article', 'published_at', 'DATETIME(6)');
CALL market_add_column('article', 'created_at', 'DATETIME(6)');
CALL market_add_column('article', 'updated_at', 'DATETIME(6)');
CALL market_add_index('article', 'idx_article_status_published', 'KEY idx_article_status_published (status, published_at)');
CALL market_add_column('article_read', 'user_id', 'BIGINT NOT NULL');
CALL market_add_column('article_read', 'article_id', 'BIGINT NOT NULL');
CALL market_add_column('article_read', 'first_read_at', 'DATETIME(6) NOT NULL');
CALL market_add_column('article_read', 'last_read_at', 'DATETIME(6) NOT NULL');
CALL market_add_index('article_read', 'uk_article_read_user_article', 'UNIQUE KEY uk_article_read_user_article (user_id, article_id)');
CALL market_add_index('article_read', 'idx_article_read_article', 'KEY idx_article_read_article (article_id)');
CALL market_add_column('favorite', 'user_id', 'BIGINT');
CALL market_add_column('favorite', 'article_id', 'BIGINT');
CALL market_add_column('favorite', 'created_at', 'DATETIME(6)');
CALL market_add_index('favorite', 'idx_favorite_user_article', 'KEY idx_favorite_user_article (user_id, article_id)');
CALL market_add_column('kb_vector_ref', 'ref_type', 'VARCHAR(32) NOT NULL');
CALL market_add_column('kb_vector_ref', 'ref_id', 'VARCHAR(255) NOT NULL');
CALL market_add_column('kb_vector_ref', 'store', 'VARCHAR(32) NOT NULL');
CALL market_add_column('kb_vector_ref', 'vector_ids', 'LONGTEXT NOT NULL');
CALL market_add_column('kb_vector_ref', 'segment_count', 'INT NOT NULL');
CALL market_add_column('kb_vector_ref', 'created_at', 'DATETIME(6) NOT NULL');
CALL market_add_index('kb_vector_ref', 'idx_kb_vector_source', 'KEY idx_kb_vector_source (ref_type, ref_id, store)');
CALL market_add_column('risk_assessment', 'user_id', 'BIGINT');
CALL market_add_column('risk_assessment', 'report_no', 'VARCHAR(255)');
CALL market_add_column('risk_assessment', 'level', 'VARCHAR(100)');
CALL market_add_column('risk_assessment', 'score', 'INT');
CALL market_add_column('risk_assessment', 'max_score', 'INT');
CALL market_add_column('risk_assessment', 'detail', 'LONGTEXT');
CALL market_add_column('risk_assessment', 'created_at', 'DATETIME(6)');
CALL market_add_column('risk_assessment', 'signed_at', 'DATETIME(6)');
CALL market_add_column('risk_assessment', 'expires_at', 'DATETIME(6)');
CALL market_add_index('risk_assessment', 'idx_assessment_user_created', 'KEY idx_assessment_user_created (user_id, created_at, id)');
CALL market_add_column('diary', 'user_id', 'BIGINT');
CALL market_add_column('diary', 'title', 'VARCHAR(255)');
CALL market_add_column('diary', 'content', 'LONGTEXT');
CALL market_add_column('diary', 'record_type', 'VARCHAR(32)');
CALL market_add_column('diary', 'symbol', 'VARCHAR(64)');
CALL market_add_column('diary', 'direction', 'VARCHAR(32)');
CALL market_add_column('diary', 'position_ratio', 'INT');
CALL market_add_column('diary', 'reason_tags', 'VARCHAR(1000)');
CALL market_add_column('diary', 'expect_hold_days', 'INT');
CALL market_add_column('diary', 'sell_plan', 'LONGTEXT');
CALL market_add_column('diary', 'mood', 'VARCHAR(64)');
CALL market_add_column('diary', 'mood_score', 'INT');
CALL market_add_column('diary', 'sentiment', 'VARCHAR(64)');
CALL market_add_column('diary', 'trade_action', 'VARCHAR(64)');
CALL market_add_column('diary', 'review_due_at', 'DATETIME(6)');
CALL market_add_column('diary', 'reviewed_at', 'DATETIME(6)');
CALL market_add_column('diary', 'review_triggered', 'BOOLEAN');
CALL market_add_column('diary', 'review_executed', 'BOOLEAN');
CALL market_add_column('diary', 'review_note', 'LONGTEXT');
CALL market_add_column('diary', 'result_tag', 'VARCHAR(64)');
CALL market_add_column('diary', 'discipline_score', 'INT');
CALL market_add_column('diary', 'bias_tags', 'VARCHAR(1000)');
CALL market_add_column('diary', 'ai_review', 'LONGTEXT');
CALL market_add_column('diary', 'created_at', 'DATETIME(6)');
CALL market_add_column('diary', 'updated_at', 'DATETIME(6)');
CALL market_add_column('diary', 'audit_status', 'INT DEFAULT 0');
CALL market_add_column('diary', 'audit_reason', 'LONGTEXT');
CALL market_add_column('diary', 'audit_at', 'DATETIME(6)');
CALL market_add_column('diary', 'audit_by', 'BIGINT');
CALL market_add_index('diary', 'idx_diary_user_created', 'KEY idx_diary_user_created (user_id, created_at, id)');
CALL market_add_index('diary', 'idx_diary_user_due', 'KEY idx_diary_user_due (user_id, reviewed_at, review_due_at)');
CALL market_add_index('diary', 'idx_diary_audit', 'KEY idx_diary_audit (audit_status, created_at, id)');
CALL market_add_column('chat_session', 'user_id', 'BIGINT');
CALL market_add_column('chat_session', 'session_id', 'VARCHAR(255)');
CALL market_add_column('chat_session', 'title', 'VARCHAR(255)');
CALL market_add_column('chat_session', 'created_at', 'DATETIME(6)');
CALL market_add_column('chat_session', 'updated_at', 'DATETIME(6)');
CALL market_add_index('chat_session', 'uk_chat_session_id', 'UNIQUE KEY uk_chat_session_id (session_id)');
CALL market_add_index('chat_session', 'idx_session_user_updated', 'KEY idx_session_user_updated (user_id, updated_at, id)');
CALL market_add_column('chat_message', 'session_id', 'VARCHAR(255)');
CALL market_add_column('chat_message', 'user_id', 'BIGINT');
CALL market_add_column('chat_message', 'role', 'VARCHAR(32)');
CALL market_add_column('chat_message', 'content', 'LONGTEXT');
CALL market_add_column('chat_message', 'sources', 'LONGTEXT');
CALL market_add_column('chat_message', 'created_at', 'DATETIME(6)');
CALL market_add_column('chat_message', 'audit_status', 'INT DEFAULT 0');
CALL market_add_column('chat_message', 'audit_reason', 'LONGTEXT');
CALL market_add_column('chat_message', 'audit_at', 'DATETIME(6)');
CALL market_add_column('chat_message', 'audit_by', 'BIGINT');
CALL market_add_index('chat_message', 'idx_message_session_id', 'KEY idx_message_session_id (session_id, id)');
CALL market_add_index('chat_message', 'idx_message_user_session_id', 'KEY idx_message_user_session_id (user_id, session_id, id)');
CALL market_add_index('chat_message', 'idx_message_audit', 'KEY idx_message_audit (audit_status, created_at, id)');
CALL market_add_column('content_audit_log', 'content_type', 'VARCHAR(16) NOT NULL');
CALL market_add_column('content_audit_log', 'content_id', 'BIGINT NOT NULL');
CALL market_add_column('content_audit_log', 'owner_id', 'BIGINT');
CALL market_add_column('content_audit_log', 'action', 'VARCHAR(16) NOT NULL');
CALL market_add_column('content_audit_log', 'reason', 'VARCHAR(500)');
CALL market_add_column('content_audit_log', 'previous_status', 'INT');
CALL market_add_column('content_audit_log', 'audit_status', 'INT NOT NULL');
CALL market_add_column('content_audit_log', 'audit_by', 'BIGINT NOT NULL');
CALL market_add_column('content_audit_log', 'audit_at', 'DATETIME(6) NOT NULL');
CALL market_add_column('content_audit_log', 'content_version', 'VARCHAR(64) NOT NULL');
CALL market_add_column('content_audit_log', 'content_snapshot', 'LONGTEXT NOT NULL');
CALL market_add_index('content_audit_log', 'idx_audit_log_content', 'KEY idx_audit_log_content (content_type, content_id, id)');
CALL market_add_index('content_audit_log', 'idx_audit_log_admin', 'KEY idx_audit_log_admin (audit_by, audit_at)');

DROP PROCEDURE market_add_column;
DROP PROCEDURE market_add_index;
