-- ============================================================================
-- V2：判题结果拆成三个维度
-- ============================================================================
--
-- 改造前 submission.verdict 一个列同时装三种东西：
--   1) 用户代码的结果       AC / WA / TLE / CE / RE / MLE
--   2) 平台侧没跑成的原因   NO_TEST_CASE / CONVERT_BROKEN / SYSTEM_ERROR
--   3) 与 status 列重复表达的「还在排队/正在判」
-- 读侧因此各自发明反推规则（status 不合法就看 verdict 猜测状态），
-- 统计与界面也无法区分「你的代码没过」和「平台没准备好」。
--
-- 现在：
--   status          只表达生命周期 queued / running / done
--   verdict         只表达用户代码的结果（平台侧失败时为 NULL）
--   failure_reason  只表达平台侧原因（正常判题时为 NULL）
-- 二者互斥，绝不同时有值。
--
-- 另外：submission.memory 从建表起就没有任何代码写入过（判题是进程级执行，
-- 拿不到可信内存峰值），对外却一直返回一个永远为 null 的字段。删掉。

-- 1) 平台侧原因独立成列
ALTER TABLE submission ADD COLUMN failure_reason VARCHAR(32) NULL AFTER verdict;

-- 2) 存量数据搬迁：把塞在 verdict 列里的平台侧原因挪到 failure_reason
UPDATE submission
   SET failure_reason = verdict,
       verdict = NULL
 WHERE verdict IN ('NO_TEST_CASE', 'CONVERT_BROKEN', 'SYSTEM_ERROR');

-- 3) status 成为唯一的状态来源：清掉历史上被当作状态用的 verdict 取值
--    （只有 status 也缺失时才需要，正常行不受影响）
UPDATE submission
   SET status = 'done'
 WHERE status IS NULL OR status NOT IN ('queued', 'running', 'done');

-- 4) 删掉从未被写入过的 memory 列
ALTER TABLE submission DROP COLUMN memory;
