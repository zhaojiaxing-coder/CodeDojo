# 架构治理任务池 · CodeDojo

> 优先级：P1 = 高价值、可安全独立实施；P2 = 低风险小改进；待确认 = 需产品决策或破坏性迁移。
> 每轮从池顶取任务，闭环（迁移调用方 → 删除旧实现 → 验证 → 防回归）后移入 PROGRESS.md。

## P1（治理轮次候选）

- [x] **T1 · ArchUnit 守卫变异审计**（Round 1，✅ 2026-12-07）
  现有 6 条规则逐条植入最小假违规 → 全部翻红 → 还原 → 回绿。证据见 `round-1-guard-mutation-audit.md`。
- [x] **T2 · 补缺失的依赖守卫**（Round 2，✅ 2026-12-07）
  新增切片无环、common 独立、security 下层位、config 依赖范围 4 条规则，全部变异验证。无环规则暴露真实存量环（mapper 泛型经 stray 实体指回特性），通过实体归位共享根治本，见 `round-2-arch-guards.md`。
- [x] **T3 · statusByQuestion 双实现归一**（Round 3，✅ 2026-12-07）
  实为 3 处同语义（批量×2 + 单题×1）收敛为 `question/support/UserProgressLookup` 单一权威。方案 A 落地；方案 B（progress 全权拥有+窄端口）记录为后续候选。见 `round-3-progress-lookup.md`。
- [x] **T4 · JudgeEngine 编译段克隆抽取**（Round 4，✅ 2026-12-07）
  doJudge 与 run 的共享编译段收敛为 `compileWorkspace`，全量 verify 绿。见 `round-4-judge-compile-extract.md`。

## P2（低风险小改进）

- [x] **T5 · sync/ 目录 ignore 收口**（Round 5，✅ 2026-12-07）：`/sync/_bak_*/` 入 .gitignore，git status 常驻噪音消除。
- [x] **T6 · QuestionDraftServiceImpl 内部克隆**（Round 5，✅ 2026-12-07）：getDraft/saveDraft 共享的"登录校验→语言归一→题目解析→查行"收敛为 `locateDraft` + 内部 `DraftScope` record，语义归一。
- [ ] **T7 · judge-runner 语义对照实测**（阻塞：本机无 Rust 工具链，安装 rustup/rustc 属环境变更待确认）
  README 对照表 4 行标"代码等价，未实测"。方案：`cargo build --release` 后用固定 ExecutionRequest 集对拍 Java ProcessExecutor 与 runner 输出，把"未实测"变成实测证据；不接线、不动高危面。装好工具链后可独立成轮。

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
