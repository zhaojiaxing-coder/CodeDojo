-- ============================================================================
-- V1：表结构的唯一真相源（本项目只有一个迁移文件）
-- ============================================================================
--
-- 为什么只有一个版本：这个项目的数据库不做长期演进，结构变更的方式是**改这个文件 +
-- 重建库**。所以历史上那些增量迁移（曾有的 V2 拆 verdict 三维度、V3 加 worker 租约）
-- 已压平进下面的建表语句，不再单独留版本号——版本号只在「同一份 schema 要在多个长期
-- 存在的库上逐级演进」时才有价值，那种场景这里不存在。
--
-- 代价（必须知道的部分）：Flyway 只会对**空库**执行本文件。任何已经建过表、又不在
-- 本文件描述的结构上的库，都不受支持——所以 spring.flyway.baseline-on-migrate 是
-- false：这类库上启动会**直接报错**，而不是静默跳过后建不起表。
-- 改结构之后，每个环境都要重建（见 AGENTS.md「改表结构怎么做」）。
--
-- 已知的历史遗留（故意冻结，不在这里顺手改）：
--   question.heat_boost       —— Java 侧无任何引用，删它是独立的一次改动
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

-- status / verdict / failure_reason 三者互斥的语义约定见 Submission 实体：
-- status 只管生命周期（queued/running/done），verdict 只管用户代码的结果，
-- failure_reason 只管平台侧没跑成的原因（正常判题时为 NULL）。
CREATE TABLE IF NOT EXISTS submission (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    code TEXT,
    language VARCHAR(16) NOT NULL DEFAULT 'Java',
    status VARCHAR(16) NOT NULL DEFAULT 'queued',
    verdict VARCHAR(32),
    failure_reason VARCHAR(32),
    time_ms BIGINT,
    compile_error TEXT,
    passed_count INT,
    total_count INT,
    worker_token VARCHAR(64),
    lease_until DATETIME(3),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_submission_question (question_id),
    INDEX idx_submission_user (user_id),
    INDEX idx_submission_user_question (user_id, question_id),
    INDEX idx_submission_status (status),
    INDEX idx_submission_verdict (verdict),
    INDEX idx_submission_lease (status, lease_until)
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
