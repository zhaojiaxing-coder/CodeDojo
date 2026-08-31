CREATE TABLE IF NOT EXISTS app_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(128),
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS question (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    frontend_id VARCHAR(32),
    slug VARCHAR(255) NOT NULL UNIQUE,
    title VARCHAR(255) NOT NULL,
    content_html TEXT,
    difficulty INT,
    frequency INT DEFAULT 0,
    heat_boost INT DEFAULT 0,
    input_format TEXT,
    output_format TEXT,
    main_template TEXT,
    convert_status VARCHAR(16) DEFAULT 'pending'
);

CREATE TABLE IF NOT EXISTS tag (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    slug VARCHAR(64) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS question_tag (
    question_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    PRIMARY KEY (question_id, tag_id),
    INDEX idx_question_tag_tag (tag_id)
);

CREATE TABLE IF NOT EXISTS judge_case (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    input_text TEXT NOT NULL,
    expected_output TEXT,
    source VARCHAR(16) NOT NULL DEFAULT 'official',
    confidence VARCHAR(16) DEFAULT 'official',
    enabled TINYINT NOT NULL DEFAULT 1,
    INDEX idx_judge_case_question (question_id)
);

CREATE TABLE IF NOT EXISTS reference_solution (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    code TEXT,
    INDEX idx_ref_question (question_id)
);

CREATE TABLE IF NOT EXISTS submission (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    code TEXT,
    language VARCHAR(16) NOT NULL DEFAULT 'Java',
    status VARCHAR(16) NOT NULL DEFAULT 'queued',
    verdict VARCHAR(32),
    time_ms BIGINT,
    memory BIGINT,
    compile_error TEXT,
    passed_count INT,
    total_count INT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_submission_question (question_id),
    INDEX idx_submission_user (user_id),
    INDEX idx_submission_user_question (user_id, question_id),
    INDEX idx_submission_status (status),
    INDEX idx_submission_verdict (verdict)
);

CREATE TABLE IF NOT EXISTS submission_result (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    submission_id BIGINT NOT NULL,
    judge_case_id BIGINT NOT NULL,
    verdict VARCHAR(32),
    actual_output TEXT,
    time_ms BIGINT,
    INDEX idx_sr_submission (submission_id),
    UNIQUE KEY uk_submission_case (submission_id, judge_case_id)
);

CREATE TABLE IF NOT EXISTS question_status (
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    status VARCHAR(16) DEFAULT 'todo',
    last_submission_id BIGINT,
    PRIMARY KEY (user_id, question_id)
);

CREATE TABLE IF NOT EXISTS favorite (
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, question_id)
);

CREATE TABLE IF NOT EXISTS problem_list (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(255),
    target_days INT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_list_user (user_id)
);

CREATE TABLE IF NOT EXISTS problem_list_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    list_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_list_question (list_id, question_id),
    INDEX idx_item_list (list_id)
);

CREATE TABLE IF NOT EXISTS question_draft (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    language VARCHAR(16) NOT NULL DEFAULT 'java',
    code TEXT,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_draft_language (user_id, question_id, language)
);

-- ============ 幂等迁移（sql.init.mode=always 会每次启动重跑 schema.sql） ============

-- 1) app_user.role：老库补列
SET @has_role := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'app_user' AND COLUMN_NAME = 'role');
SET @sql := IF(@has_role = 0,
    'ALTER TABLE app_user ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT ''USER'' AFTER password_hash',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) submission 判题明细列：老库补列
SET @has_ce := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND COLUMN_NAME = 'compile_error');
SET @sql := IF(@has_ce = 0,
    'ALTER TABLE submission ADD COLUMN compile_error TEXT AFTER memory',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_pc := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND COLUMN_NAME = 'passed_count');
SET @sql := IF(@has_pc = 0,
    'ALTER TABLE submission ADD COLUMN passed_count INT AFTER compile_error',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_tc := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND COLUMN_NAME = 'total_count');
SET @sql := IF(@has_tc = 0,
    'ALTER TABLE submission ADD COLUMN total_count INT AFTER passed_count',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) submission_result 判题幂等唯一索引（重复消费不产生重复明细）：老库补索引
SET @has_uk := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission_result' AND INDEX_NAME = 'uk_submission_case');
SET @sql := IF(@has_uk = 0,
    'ALTER TABLE submission_result ADD UNIQUE KEY uk_submission_case (submission_id, judge_case_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4) submission.status：老库从 verdict 拆分出流程状态
SET @has_status := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND COLUMN_NAME = 'status');
SET @sql := IF(@has_status = 0,
    'ALTER TABLE submission ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT ''queued'' AFTER language',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 老数据回填：queued/running 保留为 status，其余按终态 done 处理，并清空 verdict 里的流程状态
UPDATE submission
SET status = CASE
        WHEN verdict IN ('queued', 'running') THEN verdict
        ELSE 'done'
    END
WHERE verdict IS NOT NULL AND status = 'queued';

UPDATE submission
SET verdict = NULL
WHERE verdict IN ('queued', 'running');

-- 5) 常用索引：老库补索引
SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND INDEX_NAME = 'idx_submission_user');
SET @sql := IF(@has_idx = 0,
    'ALTER TABLE submission ADD INDEX idx_submission_user (user_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 6) question_draft.language：按用户、题目、语言分别保存草稿
SET @has_language := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'question_draft' AND COLUMN_NAME = 'language');
SET @sql := IF(@has_language = 0,
    'ALTER TABLE question_draft ADD COLUMN language VARCHAR(16) NOT NULL DEFAULT ''java'' AFTER question_id',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE question_draft SET language = LOWER(language) WHERE language IS NOT NULL;

SET @has_old_draft_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'question_draft' AND INDEX_NAME = 'uk_draft');
SET @sql := IF(@has_old_draft_idx > 0,
    'ALTER TABLE question_draft DROP INDEX uk_draft',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_draft_language_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'question_draft' AND INDEX_NAME = 'uk_draft_language');
SET @sql := IF(@has_draft_language_idx = 0,
    'ALTER TABLE question_draft ADD UNIQUE KEY uk_draft_language (user_id, question_id, language)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND INDEX_NAME = 'idx_submission_user_question');
SET @sql := IF(@has_idx = 0,
    'ALTER TABLE submission ADD INDEX idx_submission_user_question (user_id, question_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND INDEX_NAME = 'idx_submission_status');
SET @sql := IF(@has_idx = 0,
    'ALTER TABLE submission ADD INDEX idx_submission_status (status)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'submission' AND INDEX_NAME = 'idx_submission_verdict');
SET @sql := IF(@has_idx = 0,
    'ALTER TABLE submission ADD INDEX idx_submission_verdict (verdict)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'question_tag' AND INDEX_NAME = 'idx_question_tag_tag');
SET @sql := IF(@has_idx = 0,
    'ALTER TABLE question_tag ADD INDEX idx_question_tag_tag (tag_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
