# 架构治理进度 · CodeDojo

> 目标：把代码库演进为高度规整、极易理解、极易维护、适合大量 Agent 并行开发的工程系统。
> 方法：扫描 → 发现熵 → 分析调用方 → 多方案 → 选总复杂度最低 → 行为基线 → 迁移 → 删除旧实现 → 复审 → 验证 → 防回归约束 → 记录。
> 每轮独立分支 + worktree，闭环后 fast-forward 回 main 并推送。

## 架构地图（2026-12-07 基线，main@68908e5）

### 后端（Java 17 · Spring Boot 3.5，约 7.3k 行 / 171 文件）

```
com.codedojo
├── judge/        判题内核 engine/executor/language/model —— 零业务依赖（ArchUnit 守护）
├── question/     7 个特性切片，共享根 mapper/ + model/{entity,enums} + support/
│   ├── browse    daily/progress/solution 的读模型上游（QuestionSummaryAssembler 被跨特性复用）
│   ├── daily     依赖 browse/judgecase/submission
│   ├── draft     题目草稿（importer 冻结，reference_solution 空表）
│   ├── judgecase 用例可信模型 —— 有 domain/(纯判定 record) + policy/(planner/applier)，唯一带额外层的切片（深模块，成立）
│   ├── progress  做题状态/收藏/清单（UserQuestionProgress 实体在共享根，4 个特性 5 处消费）
│   ├── solution  题解社区（特性级依赖为叶）
│   └── submission 判题状态机/worker/lifecycle/result（.surface-rules 高危面）
├── auth/         自包含特性（含自己的 mapper；SecurityConfig/JwtAuthFilter 在包根，装配被 Spring 引用）
├── security/     共享安全原语 JwtUtil/SecurityUtil/UserRole/AuthenticatedPrincipal/RateLimit*
├── common/       Result 信封 / BizException / ErrorCode / PageResult / GlobalExceptionHandler
└── config/       4 个 @Configuration（CacheConfig、LocalCacheConfig 依赖 question.support.QuestionCacheNames 常量）
```

特性依赖 DAG（无环）：browse→judgecase；daily→browse,judgecase,submission；progress→browse,submission；submission→judgecase；solution→（特性级零依赖）。

### 其他端

- 前端 React 19：api/（按后端域 8 文件 + decode/types/client）、pages×15、components×13、hooks×9、lib×6；契约测试基于真抓包 fixture（`tools/capture-frontend-contract.sh`）
- tools/：Python 导入管线 9 脚本（aicases/fetch/parse/convert/contract/import/store/llm/gen_ai_cases），jscpd 重复率 0.95%
- judge-runner/：Rust 独立判题执行器，语义等价但**未接线**（java-adapter 仅 .example），语义对照表 4 行标"未实测"

### 现有防回归约束（Enforceable Architecture）

| 守卫 | 覆盖 |
|---|---|
| ArchitectureTest（ArchUnit 6 规则） | dto 后缀 / api 不碰 mapper / model 不碰 application,api / judge 内核独立性 / support 低层位 / judgecase 兄弟隔离 |
| check-surface + .surface-rules | 高危面清单（judge、submission、judgecase、security、config、db/migration、application*.yaml、tools 关键脚本、deploy） |
| CrossLanguage 契约测试（前端） | fixture 来自真跑后端抓包，decode 层字段级断言 |
| CI（GitHub Actions） | 前端 4 门 + 后端 verify（真实 MySQL service 容器） |
| SchemaMigrationTest | V1 唯一真相源在空库上可完整建表 |

## 轮次记录

| 轮 | 分支 | 内容 | 状态 |
|---|---|---|---|
| 0 | main | 环境修复：重建漂移的 codedojo_test（Flyway 校验和不匹配，52 个 Error 连带噪音，根因埋在第一个 surefire 报告） | ✅ 已完成（环境操作，不入库） |
| 1 | docs/governance-baseline | 治理基础设施（本目录）+ ArchUnit 6 规则变异审计：6 条规则全部翻红证明非假绿，还原后回绿 | ✅ 已完成 |
| 2 | feat/arch-dependency-guards | 新增 4 条依赖守卫（切片无环/common 独立/security 下层位/config 依赖范围，全部变异验证）；无环规则暴露真实存量环，归一实体位置（4 个 stray 实体迁共享根，23 文件）消灭环。全量 172 用例绿 | ✅ 已完成 |
| 3 | refactor/dedupe-progress-status-lookup | 做题状态读取 3 处实现收敛为 support/UserProgressLookup 单一权威（含单题/批量双入口、单一 TODO 兜底），browse 装配器移除 mapper 直依赖。全量 172 用例绿 | ✅ 已完成 |
| 4 | refactor/judge-engine-compile-extract | 高危面 JudgeEngine 编译段 10 行克隆抽取为 compileWorkspace 单一实现，异常/返回语义逐分支保留。全量 verify（含打包）172 用例绿 | ✅ 已完成 |
| 5 | chore/ignore-and-draft-clone | 草稿定位口径收敛为 locateDraft+DraftScope（getDraft/saveDraft 共享 7 行前置）；.gitignore 补 /sync/_bak_*/ 消 status 噪音。全量 verify 172 用例绿 | ✅ 已完成 |

## 收敛状态（2026-12-07）

- **P1 全部完成**：守卫变异审计（T1）、依赖守卫补强+实体归位（T2）、状态口径归一（T3）、高危面克隆抽取（T4）。
- **P2 完成 2/3**：T5（ignore 收口）、T6（草稿定位归一）；T7 阻塞于 Rust 工具链（待确认）。
- **待确认 5 项**（D1-D5，见 TASKS.md）：语言字段归一、dev 库重建、5 道仅 AI 用例的题、judge-runner 接线、SecurityConfig 位置——均涉及产品决策或破坏性迁移/环境变更，不擅动。
- 后端基线：**172 用例全绿**（含 10 条架构守卫，全部经变异验证非假绿）；前端契约 fixture 基测试未动。
- 后续候选（价值较低，按需启动）：前端深扫（现状规整）、api 跨特性依赖规则（现状零跨特性 api 边）、可观测性一致性。
