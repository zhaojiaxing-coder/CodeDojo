# Changelog

本文件记录 CodeDojo 的用户可见变更，格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [Semantic Versioning](https://semver.org/lang/zh-CN/)。

## [Unreleased]

### Fixed

- 判题进程不读取 stdin 时，主线程不再被管道写入阻塞，超时判定恢复生效，避免消费者线程被占死。
- 用例复审在参考解不足、预演被阻塞时拒绝非 dry-run 执行，避免 AI 用例被批量停用且无法恢复。
- 管理端待审用例列表改为分页返回，避免待审队列无限拉取。

## [0.1.0] - 2026-12-11

首个公开版本：一条完整的「题库导入 → 提交 → 异步判题 → 结果轮询」链路。

### Added

- **ACM 判题**：Java / Python / Go / JavaScript 四种语言，编译 → 子进程执行 → 输出归一化 → 逐例比对。
- **异步判题队列**：Kafka `judge-jobs` + 2 个并发消费者；本地模式退化为 2 线程判题池，不依赖 Kafka。
- **判题幂等**：条件更新原子抢占、判题明细与提交终态单事务落库、`submission_result` 唯一索引、重启重投。
- **用例可信模型**：`official` / `ai+consensus` / `manual+approved` 才参与正式判题；无可信用例判 `NO_TEST_CASE`。
- **AI 用例生成**：LLM 生成边界输入与参考解，暴力解与优化解输出一致才入库；支持按缺失题目补齐。
- **管理端**：用例审核、重审（共识审计）、重新判题。
- **刷题产品面**：题库列表/详情、难度/标签/状态筛选、随机一题、收藏、题单、提交历史与做题统计。
- **每日一题**：按自然日确定性选题，重启不漂移。
- **题解社区**：通过题目后可发布题解，正文按通过状态解锁，支持点赞与删除。
- **可观测性**：Actuator + Micrometer + Prometheus + Grafana，Kafka UI 观察消费进度。
- **执行边界**：编译 10 s、单用例 2 s、运行 5 s、单次输出 10 MiB、工作目录 512 MiB，超限判 OLE / DLE。
- **Rust 判题执行器**：与 Java `ProcessExecutor` 语义等价的独立二进制，通过单行 JSON 协议对接。
- **工程约束**：ArchUnit 固化依赖方向（6 条规则经变异审计），后端 162 个测试，前端 22 个测试文件。

### Changed

- 实体统一归位到共享根，命名收敛为 `QuestionSummaryVO`、`QuestionCollection`、`mapper` 等单一词表。
- 消除 `auth/security` 与 `judge/question` 的包级循环依赖；判题编译段收敛为 `compileWorkspace` 单一实现。
- 前端移除 Tailwind，样式统一为自定义语义类与设计令牌。

### Security

- 部署模式强制 `JWT_SECRET` 长度校验，缺失或过短拒绝启动。
- AI 用例验证不再以完全权限裸跑 LLM 输出。
- 用户投稿用例默认待审，未验证用例不参与判题。
