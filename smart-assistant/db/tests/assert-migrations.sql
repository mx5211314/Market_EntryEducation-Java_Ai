-- 任意断言失败即以非零退出；测试库由调用脚本创建。
DELIMITER $$
CREATE PROCEDURE assert_market_migrations()
BEGIN
    IF (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'market_fresh') <> 11 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Fresh database is missing tables';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'market_fresh') <>
       (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'market_upgrade') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Upgrade did not produce all columns';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns f LEFT JOIN information_schema.columns u
               ON u.table_schema = 'market_upgrade' AND u.table_name = f.table_name AND u.column_name = f.column_name
               WHERE f.table_schema = 'market_fresh' AND u.column_name IS NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Upgrade column mismatch';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.statistics f LEFT JOIN information_schema.statistics u
               ON u.table_schema = 'market_upgrade' AND u.table_name = f.table_name AND u.index_name = f.index_name
                  AND u.seq_in_index = f.seq_in_index AND u.column_name = f.column_name
               WHERE f.table_schema = 'market_fresh' AND u.index_name IS NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Upgrade index mismatch';
    END IF;
    IF (SELECT COUNT(*) FROM market_upgrade.diary WHERE id = 1 AND user_id = 41 AND title = '旧标题'
        AND content = '旧日记正文' AND audit_status = 0) <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Legacy diary data changed';
    END IF;
    IF (SELECT COUNT(*) FROM market_upgrade.chat_message WHERE id = 1 AND content = '旧问答正文' AND audit_status = 0) <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Legacy message data changed';
    END IF;
    IF (SELECT COUNT(*) FROM market_upgrade.risk_assessment WHERE id = 1 AND level = '稳健型' AND expires_at IS NULL) <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Legacy assessment data changed';
    END IF;
    INSERT INTO market_fresh.article_read (user_id, article_id, first_read_at, last_read_at) VALUES (1, 1, NOW(), NOW());
    BEGIN
        DECLARE duplicate_rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1062 SET duplicate_rejected = TRUE;
        INSERT INTO market_fresh.article_read (user_id, article_id, first_read_at, last_read_at) VALUES (1, 1, NOW(), NOW());
        IF NOT duplicate_rejected THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Read uniqueness is missing'; END IF;
    END;
END$$
DELIMITER ;
CALL assert_market_migrations();
DROP PROCEDURE assert_market_migrations;
DELETE FROM market_fresh.article_read WHERE user_id = 1 AND article_id = 1;
SELECT 'PASS: fresh install, legacy upgrade, repeat execution, data retention, indexes and read uniqueness' AS result;
