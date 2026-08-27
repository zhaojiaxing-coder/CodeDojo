CREATE TABLE IF NOT EXISTS app_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(128),
    password_hash VARCHAR(255) NOT NULL,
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
    PRIMARY KEY (question_id, tag_id)
);

CREATE TABLE IF NOT EXISTS judge_case (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    input_text TEXT,
    expected_output TEXT,
    source VARCHAR(16) DEFAULT 'official',
    confidence VARCHAR(16) DEFAULT 'official',
    enabled TINYINT DEFAULT 1,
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
    user_id BIGINT,
    question_id BIGINT NOT NULL,
    code TEXT,
    language VARCHAR(16) DEFAULT 'Java',
    verdict VARCHAR(32),
    time_ms BIGINT,
    memory BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_submission_question (question_id)
);

CREATE TABLE IF NOT EXISTS submission_result (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    submission_id BIGINT NOT NULL,
    judge_case_id BIGINT NOT NULL,
    verdict VARCHAR(32),
    actual_output TEXT,
    time_ms BIGINT,
    INDEX idx_sr_submission (submission_id)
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
    code TEXT,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_draft (user_id, question_id)
);
