-- 判题 worker 租约：只有过期的 running 任务才允许被别的 worker 重新认领。
ALTER TABLE submission
    ADD COLUMN worker_token VARCHAR(64) NULL AFTER total_count,
    ADD COLUMN lease_until DATETIME(3) NULL AFTER worker_token,
    ADD INDEX idx_submission_lease (status, lease_until);
