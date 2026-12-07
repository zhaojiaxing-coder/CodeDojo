# 架构治理任务池 · CodeDojo

> 优先级：P1 = 高价值、可安全独立实施；P2 = 低风险小改进；待确认 = 需产品决策或破坏性迁移。
> 每轮从池顶取任务，闭环（迁移调用方 → 删除旧实现 → 验证 → 防回归）后移入 PROGRESS.md。

## P1（治理轮次候选）

- [x] **T1 · ArchUnit 守卫变异审计**（Round 1，✅ 2026-12-07）
  现有 6 条规则逐条植入最小假违规 → 全部翻红 → 还原 → 回绿。证据见 `round-1-guard-mutation-audit.md`。
- [x] **T2 · 补缺失的依赖守卫**（Round 2，✅ 2026-12-07）
  新增切片无环、common 独立、security 下层位、config 依赖范围 4 条规则，全部变异验证。无环规则暴露真实存量环（mapper 泛型经 stray 实体指回特性），通过实体归位共享根治本，见 `round-2-arch-guards.md`。
- [ ] **T3 · statusByQuestion 双实现归一**（Round 3）
  `browse/application/QuestionSummaryAssembler.statusByQuestion` 与 `progress/application/QuestionCollectionServiceImpl.statusByQuestion` 是同一语义（按用户批量查做题状态）的两份实现（jscpd 11 行克隆）。消费方还有 `solution/SolutionService`、`submission/result/JudgeResultWriter`（写方）。方案对比：
  - A（选定）：抽到 `question/support/` 作 `UserProgressLookup`——与既有 `QuestionLookupService` 同模式；support 允许依赖 question.mapper 与共享实体，不新增特性间边、不动 ArchUnit 规则；browse→progress 会与既有 progress→browse（FavoriteServiceImpl→QuestionSummaryAssembler）成环，故不走特性端口路线。
  - B（否决，记录）：做题状态整体收敛进 progress 特性 + 窄端口。需先解决 progress→browse 边并动 .surface-rules 高危面 JudgeResultWriter，两阶段大改，当前总复杂度更高。
- [ ] **T4 · JudgeEngine 编译段克隆抽取**（Round 4）
  `judge/engine/JudgeEngine.java` 的 doJudge 与 run 各自内联同一段"建工作目录 → 写源文件 → 编译 → 盘限检查"（10 行克隆）。judge/** 是 .surface-rules 高危面：改动保持行为等价（私有方法抽取），跑 judge 全量测试 + 全 verify。

## P2（低风险小改进）

- [ ] **T5 · sync/ 目录 ignore 收口**：`sync/_bak_*/` 等未覆盖项造成 git status 常驻噪音（该目录整体与项目无关，见 .gitignore 既有注释）。
- [ ] **T6 · QuestionDraftServiceImpl 内部克隆核查**：32/43 行两处 8 行相似块，确认语义相同再合并，语义不同则标注说明。
- [ ] **T7 · judge-runner 语义对照实测**：README 对照表 4 行标"代码等价，未实测"。不接线的条件下用固定 ExecutionRequest 对拍 Java ProcessExecutor 与 Rust runner 输出，防止平行实现静默漂移。

## 待确认（产品决策 / 破坏性迁移，不擅自执行）

- [ ] **D1 · 语言字段 3 拼法 5 产生点归一**：库里 `submission.language='Java'` vs `question_draft.language='java'` 等（AGENTS.md 已记录，含数据迁移与 /api/languages 契约变更）。
- [ ] **D2 · dev 库 codedojo 重建**：flyway_schema_history 仍含已删除的 V2/V3 且 V1 checksum 为 NULL，下次 `spring-boot:run` 将 validate 失败。需按 AGENTS.md 三步法（mysqldump 备份 → 空库跑 V1 → 灌数据换名）执行，涉及本机开发数据。
- [ ] **D3 · 5 道仅 AI 用例的题**（id 254/311/314/336/355）：补题面/官方示例，或下线（AGENTS.md 已记录两条路径）。
- [ ] **D4 · judge-runner 接线**：替换 ProcessExecutor，属 .surface-rules 高危面单独一轮（README 已有计划）。
- [ ] **D5 · SecurityConfig/JwtAuthFilter 位置**：在 auth/ 包根而其他装配在 config/，形态不一致，但 AGENTS.md 鉴权三层描述强引用现位置；搬迁属"无价值目录搬迁"，建议不动。

## 已否决/不需要治理（避免重复上报）

- judgecase 的 domain/+policy/ 额外分层：纯判定 record + planner/applier，是真深模块，保留。
- 前后端契约：fixture 基 decode 测试已是真守卫，无手抄漂移。
- 错误处理：GlobalExceptionHandler + BizException + ErrorCode + Result 单链路，已归一。
- jscpd 大部分克隆为 import 块与测试样板，无治理价值。
