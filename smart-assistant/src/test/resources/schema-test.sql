CREATE TABLE IF NOT EXISTS assessment_question (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    text VARCHAR(1000), options_json CLOB, dimension VARCHAR(50), sort_order INT, status INT
);
CREATE TABLE IF NOT EXISTS article (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(255), category VARCHAR(100),
    summary VARCHAR(1000), content CLOB, cover_image VARCHAR(1000), tags VARCHAR(255),
    author VARCHAR(100), read_count INT, status INT,
    published_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS article_read (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, article_id BIGINT NOT NULL,
    first_read_at TIMESTAMP NOT NULL, last_read_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_article_read_user_article UNIQUE (user_id, article_id)
);
CREATE TABLE IF NOT EXISTS kb_vector_ref (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, ref_type VARCHAR(32) NOT NULL, ref_id VARCHAR(255) NOT NULL,
    store VARCHAR(32) NOT NULL, vector_ids CLOB NOT NULL, segment_count INT NOT NULL, created_at TIMESTAMP NOT NULL
);
CREATE TABLE IF NOT EXISTS risk_assessment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, report_no VARCHAR(255), level VARCHAR(100),
    score INT, max_score INT, detail CLOB, created_at TIMESTAMP, signed_at TIMESTAMP, expires_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS `user` (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(255), password VARCHAR(255), nickname VARCHAR(255),
    role VARCHAR(32), gender VARCHAR(32), age INT, signature VARCHAR(2000), status INT,
    avatar VARCHAR(2000), phone VARCHAR(32), openid VARCHAR(255), github_id BIGINT, created_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS favorite (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, article_id BIGINT, created_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS diary (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, title VARCHAR(255), content CLOB,
    record_type VARCHAR(32), symbol VARCHAR(64), direction VARCHAR(32), position_ratio INT,
    reason_tags VARCHAR(1000), expect_hold_days INT, sell_plan CLOB, mood VARCHAR(64), mood_score INT,
    sentiment VARCHAR(64), trade_action VARCHAR(64), review_due_at TIMESTAMP, reviewed_at TIMESTAMP,
    review_triggered BOOLEAN, review_executed BOOLEAN, review_note CLOB, result_tag VARCHAR(64),
    discipline_score INT, bias_tags VARCHAR(1000), ai_review CLOB,
    created_at TIMESTAMP, updated_at TIMESTAMP, audit_status INT, audit_reason CLOB, audit_at TIMESTAMP, audit_by BIGINT
);
CREATE TABLE IF NOT EXISTS chat_session (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, session_id VARCHAR(255), title VARCHAR(255),
    created_at TIMESTAMP, updated_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS chat_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, session_id VARCHAR(255), user_id BIGINT, role VARCHAR(32),
    content CLOB, sources CLOB, created_at TIMESTAMP, audit_status INT, audit_reason CLOB, audit_at TIMESTAMP, audit_by BIGINT
);
CREATE TABLE IF NOT EXISTS content_audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, content_type VARCHAR(16) NOT NULL, content_id BIGINT NOT NULL,
    owner_id BIGINT, action VARCHAR(16) NOT NULL, reason VARCHAR(500), previous_status INT, audit_status INT NOT NULL,
    audit_by BIGINT NOT NULL, audit_at TIMESTAMP NOT NULL, content_version VARCHAR(64) NOT NULL, content_snapshot CLOB NOT NULL
);
