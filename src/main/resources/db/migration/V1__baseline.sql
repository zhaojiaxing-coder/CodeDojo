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
--   judge_case                —— 缺唯一键：存量数据里 (question_id, input_text) 有重复，
--                                加上去会让「dump → 重建 → 回灌」直接失败，得先清重复
--
-- 本轮新加、但**暂时没有消费方**的四列（不是遗漏，是刻意的：先备好结构，消费方下一轮做）：
--   reference_solution.language —— 转换状态判定的唯一依据是参考解，而判定需要知道它是什么语言；
--                                 写参考解的 Python 管线本轮冻结，所以这一列暂时没有生产者
--   question.time_limit_ms      —— 题目级时限；判题现在用的是全局 judge.case-timeout-ms
--   app_user.status             —— 账号状态；JwtAuthFilter 只回查 role，尚未据此封号
--   judge_case.reviewed_by/at   —— 审核轨迹；目前只有 confidence 一个字段表达审核结果

CREATE TABLE IF NOT EXISTS app_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(128),
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    -- 账号状态。目前没有消费方：JwtAuthFilter 只回查 role，deleted/disabled 的账号仍会通过；
    -- 要真正封号得让过滤器一并检查这一列。
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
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
    convert_status VARCHAR(16) DEFAULT 'pending',
    -- 题目级时限。目前没有消费方：判题用的是 judge.case-timeout-ms 那个全局值，
    -- 所以「运行过得去、提交却 TLE」这类差异还没有按题治理。
    time_limit_ms INT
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
    -- 审核轨迹：谁在什么时候把这条用例审过（confidence 变成 approved 的依据）
    reviewed_by BIGINT,
    reviewed_at DATETIME,
    INDEX idx_judge_case_question (question_id)
);

CREATE TABLE IF NOT EXISTS reference_solution (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    -- 参考解自身的语言。判定转换状态时要按它分派到对应的语言实现，
    -- 此前无论什么语言都当 Java 跑（Python 参考解因此恒判失败）。
    -- 注意：把参考解写进来的导入管线本轮冻结，所以这一列暂时没有生产者。
    language VARCHAR(16),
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

CREATE TABLE IF NOT EXISTS question_solution (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    title VARCHAR(128) NOT NULL,
    content TEXT NOT NULL,
    -- 代码是可选的；没有代码时 language 也为 NULL
    language VARCHAR(16),
    code TEXT,
    like_count INT NOT NULL DEFAULT 0,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    -- 一人一题一篇：防刷屏，也让「编辑我的题解」有确定目标
    UNIQUE KEY uk_solution_question_user (question_id, user_id),
    KEY idx_solution_question_hot (question_id, like_count, id)
);

CREATE TABLE IF NOT EXISTS question_solution_like (
    solution_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (solution_id, user_id)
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
