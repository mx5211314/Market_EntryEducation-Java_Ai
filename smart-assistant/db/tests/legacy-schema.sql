-- 构造缺少新字段的旧库，验证升级不会丢失原记录。仅用于隔离测试库。
CREATE TABLE diary (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, title VARCHAR(255), content LONGTEXT) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO diary (user_id, title, content) VALUES (41, '旧标题', '旧日记正文');
CREATE TABLE chat_message (id BIGINT AUTO_INCREMENT PRIMARY KEY, session_id VARCHAR(255), user_id BIGINT, role VARCHAR(32), content LONGTEXT) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO chat_message (session_id, user_id, role, content) VALUES ('legacy-session', 41, 'user', '旧问答正文');
CREATE TABLE risk_assessment (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, level VARCHAR(100)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO risk_assessment (user_id, level) VALUES (41, '稳健型');
