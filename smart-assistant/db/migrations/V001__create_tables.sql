-- MySQL 8.0 / 8.4：先选择目标数据库，再依次执行 V001、V002。
-- 只创建缺失表，不删除数据，不生成默认管理员或演示持仓。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `user` (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(255), password VARCHAR(255), nickname VARCHAR(255),
    role VARCHAR(32) DEFAULT 'USER', gender VARCHAR(32), age INT, signature VARCHAR(2000),
    status INT DEFAULT 1, avatar VARCHAR(2000), phone VARCHAR(32), openid VARCHAR(255), github_id BIGINT,
    created_at DATETIME(6) DEFAULT CURRENT_TIMESTAMP(6),
    KEY idx_user_username (username), KEY idx_user_github (github_id), KEY idx_user_openid (openid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS assessment_question (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    text VARCHAR(1000), options_json LONGTEXT, dimension VARCHAR(50), sort_order INT, status INT DEFAULT 1,
    KEY idx_question_active_sort (status, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS article (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, title VARCHAR(255), category VARCHAR(100),
    summary VARCHAR(1000), content LONGTEXT, cover_image VARCHAR(1000), tags VARCHAR(255),
    author VARCHAR(100), read_count INT DEFAULT 0, status INT DEFAULT 0,
    published_at DATETIME(6), created_at DATETIME(6), updated_at DATETIME(6),
    KEY idx_article_status_published (status, published_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS article_read (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, article_id BIGINT NOT NULL,
    first_read_at DATETIME(6) NOT NULL, last_read_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_article_read_user_article (user_id, article_id),
    KEY idx_article_read_article (article_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS favorite (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, article_id BIGINT, created_at DATETIME(6),
    KEY idx_favorite_user_article (user_id, article_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS kb_vector_ref (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, ref_type VARCHAR(32) NOT NULL, ref_id VARCHAR(255) NOT NULL,
    store VARCHAR(32) NOT NULL, vector_ids LONGTEXT NOT NULL, segment_count INT NOT NULL, created_at DATETIME(6) NOT NULL,
    KEY idx_kb_vector_source (ref_type, ref_id, store)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS risk_assessment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, report_no VARCHAR(255), level VARCHAR(100),
    score INT, max_score INT, detail LONGTEXT, created_at DATETIME(6), signed_at DATETIME(6), expires_at DATETIME(6),
    KEY idx_assessment_user_created (user_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS diary (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, title VARCHAR(255), content LONGTEXT,
    record_type VARCHAR(32), symbol VARCHAR(64), direction VARCHAR(32), position_ratio INT,
    reason_tags VARCHAR(1000), expect_hold_days INT, sell_plan LONGTEXT, mood VARCHAR(64), mood_score INT,
    sentiment VARCHAR(64), trade_action VARCHAR(64), review_due_at DATETIME(6), reviewed_at DATETIME(6),
    review_triggered BOOLEAN, review_executed BOOLEAN, review_note LONGTEXT, result_tag VARCHAR(64),
    discipline_score INT, bias_tags VARCHAR(1000), ai_review LONGTEXT, created_at DATETIME(6), updated_at DATETIME(6),
    audit_status INT DEFAULT 0, audit_reason LONGTEXT, audit_at DATETIME(6), audit_by BIGINT,
    KEY idx_diary_user_created (user_id, created_at, id),
    KEY idx_diary_user_due (user_id, reviewed_at, review_due_at),
    KEY idx_diary_audit (audit_status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS chat_session (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, session_id VARCHAR(255), title VARCHAR(255),
    created_at DATETIME(6), updated_at DATETIME(6),
    UNIQUE KEY uk_chat_session_id (session_id), KEY idx_session_user_updated (user_id, updated_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS chat_message (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, session_id VARCHAR(255), user_id BIGINT, role VARCHAR(32),
    content LONGTEXT, sources LONGTEXT, created_at DATETIME(6),
    audit_status INT DEFAULT 0, audit_reason LONGTEXT, audit_at DATETIME(6), audit_by BIGINT,
    KEY idx_message_session_id (session_id, id), KEY idx_message_user_session_id (user_id, session_id, id),
    KEY idx_message_audit (audit_status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS content_audit_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, content_type VARCHAR(16) NOT NULL, content_id BIGINT NOT NULL,
    owner_id BIGINT, action VARCHAR(16) NOT NULL, reason VARCHAR(500), previous_status INT, audit_status INT NOT NULL,
    audit_by BIGINT NOT NULL, audit_at DATETIME(6) NOT NULL, content_version VARCHAR(64) NOT NULL, content_snapshot LONGTEXT NOT NULL,
    KEY idx_audit_log_content (content_type, content_id, id), KEY idx_audit_log_admin (audit_by, audit_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
