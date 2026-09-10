-- ============================================================================
-- V1 基线：迁移制之前由 db/schema.sql 创建的表结构（原样冻结）
-- ============================================================================
--
-- 背景（见 docs/design-review-2026-09-10.md 第 9 节 / 11.5 节）：
-- 此前表结构由 spring.sql.init.mode=always 每次启动重跑 db/schema.sql 维护，脚本里用
-- information_schema 探测 + PREPARE/EXECUTE 做条件 DDL，还夹着全表回填与索引重建。
-- 结果是：没有版本表、失败不回滚、每次启动都尝试重放全部迁移，而且脚本已经不是任何
-- 真实库的忠实描述（例如 question.heat_boost 是手工 ALTER 加的，脚本里没有对应迁移）。
--
-- 现在：本文件是「已经存在于所有环境」的表结构快照，对已有库由 Flyway 打基线跳过执行，
-- 对空库正常执行。此后任何结构变更都必须新增 V2、V3…，不允许再改这个文件。
--
-- 已知的历史遗留（留给后续迁移处理，不在基线里顺手改）：
--   question.heat_boost       —— Java 侧无任何引用
--   submission.memory         —— 从未被写入
--   convert_status            —— 取值混排中英（'pending' / 'ok' / '待修复'）
--   judge_case                —— 缺可见性列、审核轨迹与唯一约束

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
