# CodeDojo 项目约定

技术栈：Java 17 · Spring Boot 3.x · Kafka · Redis · React + Vite + TypeScript（pnpm）· MySQL 8.4 · Flyway · Testcontainers

判断类的规矩（取舍要交代、交付带证据、测试标注断言来源）全部在全局 `~/.dsh/AGENTS.md` 里，
不在这里重复。**本文件只放「换个项目就不成立」的事实**——这也是它应该很短的原因。

## 出事就麻烦的地方

完整清单（含机器可判定的 glob）在 **`.surface-rules`**——那同时是 `check-surface`
在 commit 时读取的文件，一处维护、两个消费者，避免两份清单漂移。

动这些路径之前先读它们对应的 `git log` 和相关 docs，不要猜。

摘出三条最容易踩的：

- `src/main/java/com/codedojo/judge/**` —— 执行用户提交的任意代码，改的是安全边界，
  这里出错不是 bug 是漏洞
- `src/main/java/com/codedojo/question/submission/**` —— 判题状态机、Kafka 原子抢占、
  worker 编排与任务回收，并发态的数据损坏**回退代码救不回来**
- `src/main/resources/db/migration/**` —— **只有一个 `V1__baseline.sql`**，它是表结构的
  唯一真相源。改它不会传播到任何已有的库，所以改完必须重建每个库（见下「改表结构怎么做」）；
  漏重建的环境下次启动直接失败。故意冻结的历史遗留字段就写在该文件头部

## 命令

```bash
./mvnw -B -ntp verify                       # 后端：编译 + 全部测试 + 打包
pnpm -C frontend run typecheck              # 前端类型检查
pnpm -C frontend run lint                   # 前端静态检查
pnpm -C frontend run test                   # 前端单测
pnpm -C frontend run build                  # 前端构建
check-surface                              # 改动面检查（也可只看 --staged）
```

前端脚本以 `frontend/package.json` 为准，逐条执行并检查退出码；多个脚本名不能串在同一次
`pnpm run` 后面，那会把后续名称当作第一个脚本的参数，而不是依次执行检查。

后端集成测试默认由 **Testcontainers 起真实 MySQL**（`pom.xml` + 全局注册的
`support/TestDatabaseInitializer`）。**设了 `CODEDOJO_DB_*` 或 `CODEDOJO_TEST_DB_URL`
就跳过容器**，改用指定库——这也是本机没有容器运行时时唯一的跑法：
`CODEDOJO_DB_NAME=codedojo_test ./mvnw -B -ntp test`。CI 走 service 容器 + `CODEDOJO_DB_PASSWORD`。

两个本轮踩过的坑：

- **改过 `db/migration/` 必须 `clean verify`。** Flyway 扫的是 classpath，`git rm` 掉源文件
  不会让 `target/classes/db/migration/` 里的旧副本消失，实测会把已删除的 V2 重放一遍，
  报 `Duplicate column name`，而汇总里只有一串 `ApplicationContext failure threshold exceeded`
  的连带噪音，真异常埋在第一个 surefire 报告里。
- **判断成败看退出码和第一个失败报告，别信 `| tail`。** 管道的退出码是 `tail` 的，
  一次全红的 verify 会被你打印成绿的。

## 改表结构怎么做

改 `V1__baseline.sql`，然后**重建**库——已有库不会因为改了 V1 而自动跟上（Flyway 只对
空库执行它，`baseline-on-migrate` 是 false 所以也打不了基线）。本机三步：

```bash
# 1. 导出：--complete-insert 必需（裸 INSERT ... VALUES 按列位置灌，新库列序与实库不同会错位）；
#    flyway_schema_history 不导出，让新库自己生成
mysqldump -uroot --single-transaction --complete-insert \
  --ignore-table=codedojo.flyway_schema_history codedojo > /tmp/codedojo-data.sql
# 2. 空库上跑 Flyway（不起 Docker：设了 CODEDOJO_* 时 TestDatabaseInitializer 会跳过容器）
#    字符集必须显式 utf8mb4：MySQL 8.4 里 `CHARACTER SET utf8` 是 utf8mb3，中文会变乱码；
#    灌数据时连接字符集同样要是 utf8mb4（src/test/resources/sql/seed-e2e.sql 自带 SET NAMES）
mysql -uroot -e "CREATE DATABASE codedojo_new DEFAULT CHARACTER SET utf8mb4"
CODEDOJO_DB_NAME=codedojo_new ./mvnw -B -ntp test -Dtest=SchemaMigrationTest
# 3. 灌数据后换名而不是 DROP——换名可回退，DROP 不可
mysql -uroot codedojo_new < /tmp/codedojo-data.sql
mysql -uroot -e "RENAME TABLE codedojo.x TO codedojo_new.x, ...; "   # 逐表换，留 codedojo 作回退
```

数据迁移逻辑（比如历史上 V2 把 `verdict` 里的平台侧原因挪到 `failure_reason` 那种
`UPDATE`）**不能写进 V1**：V1 建表时表是空的，它只会在新库上原地空转，真正需要它的
是已经建好的库——而那些库本项目不再支持，所以它随之消失。

## 两个已经踩过的坑

1. **`.githooks/pre-commit` 目前是死代码。** 本机 `~/.gitconfig` 设了
   `core.hooksPath = ~/.git-hooks`，而仓库没有 `--local` 覆盖，`core.hooksPath` 生效时
   `.git/hooks` 被完全忽略、仓库内配置又会整体覆盖全局值——两头不落地，所以那个钩子从没跑过。
   它的注释里其实已经写了这个坑。
   现状：前端那几项检查由 CI 兜着；全局钩子（改动面检查）在本仓库正常生效。
   要启用仓库钩子，先想清楚要不要牺牲全局钩子，或者让仓库钩子显式转调
   `/Users/zhao/.git-hooks/pre-commit`。
2. **部分 `docs/*.md` 是本地文件**（`design-review-*.md`、`static-analysis-report-*.md`、
   `frontend-review-*.md` 等被 `.gitignore` 排除）。它们不在仓库里，但依然是理解
   「这块为什么长这样」最直接的材料，改对应模块前值得先翻。

## 已知的现状与风险（核实过，但刻意不动）

- **判题没有隔离（BUG-001）：边界是「不得公网暴露」**。用户提交的代码在应用宿主机上直接跑。
  已经做的四件事：清空环境变量（只留 `PATH` 与指向判题目录的 `HOME`，见 `ProcessExecutor`）、
  无条件回收后代进程、CPU 秒与单文件大小上限（`ulimit -t/-f`）、按字节截断输出。
  **没做**容器 / namespace / seccomp / cgroup / 网络隔离，也就是用户代码能读应用读得到的文件、
  连内网地址、起后台进程、吃内存。三条刻意留下的未验证项：内存上限（macOS 上 `RLIMIT_AS`
  不被 libmalloc 尊重，加了是假安全感）、进程数上限（`NPROC` 按 uid 计数，而判题服务与用户
  代码同 uid，加了会先把服务自己的 fork 限死）、文件系统与网络隔离。
  要真正隔离得把判题拆成独立容器 worker（`--network=none --read-only` + 内存/pids 上限），
  属于单独一轮。在此之前**只在本机自用**，README 的部署段有同样的警告。
- **鉴权分三层，改这里之前先读 `SecurityUtil` 的类注释**：
  ①「登录没登录」看 `SecurityConfig` 的 matcher（只放行 auth/actuator/文档）；
  ②「角色」是管理端点上的 `@PreAuthorize("hasRole('ADMIN')")`（`@EnableMethodSecurity` 已开），
  `hasRole` 读的是 `JwtAuthFilter` 按库里 role 装出来的 `ROLE_<role>` 权限，
  不是 token 自称——需要「是不是管理员」的分支读 `SecurityUtil.isAdmin()`；
  ③「归属」要么进查询条件 `eq("user_id", me)`，要么过 `SecurityUtil.requireOwner`。
  拒绝理由一律说成「不存在」（不暴露 id 是否存在），并且归属类接口**在入口就要求登录**
  （`SecurityUtil.requireLogin`）——不能靠「userId 为 null 时查不出东西」兜成一份空响应，
  那与「你真的没有数据」在前端长得一样。
  控制器只从已认证 principal 直接取用户 id；`anyRequest().authenticated()` 下的
  `user == null` 历史兜底已清除。
- **同一个语言有 3 种拼法、5 处产生点**：库里 `submission.language` 存 `'Java'`、
  `question_draft.language` 存 `'java'`，`JavaLanguage.name()` 是 `"Java"`，
  `QuestionDraftServiceImpl` 归一化成小写，`LanguageRegistry` 用小写 key 解析，
  前端 `lib/languages.ts` 混用。**当前没有实际 bug**（解析大小写无关、界面也不显示这个值），
  但改「存的值」是数据迁移量级且会动 `/api/languages` 契约——要动就单独一轮。
- **参考解是转换状态判定的唯一依据**（`main_template` 已退出对错判定，只是编辑器初值）。
  而写参考解的 Python 管线冻结着，所以 `reference_solution` 目前是空表。
  于是 re-audit 的 `dryRun=true`（默认）在拿到参考解之前是安全空转：它不会写 convert_status，
  也不会碰任何一列。**但 `dryRun=false` 不是空转，它会真的把该题的 AI 用例全部停用**：
  锚定参考解不足 2 条时走 `ConsensusDecision.insufficientReferences`，计划里这批用例的
  `enabled` 被置 0（`ReAuditApplier` 单事务落地），而写参考解的管线是冻结的——
  也就是说这个状态现实中恢复不了。要试 re-audit 就用默认的 dry-run。
- **C8（requires-rebuild 簇 / 参考解唯一 oracle）已收口：只交付结构，不写消费方**。
  结构部分在 `V1__baseline.sql`：`reference_solution.language`、`question.time_limit_ms`、
  `app_user.status`、`judge_case.reviewed_by/at` 四列（全部 nullable、无 backfill）。
  其中 `app_user.status` 现已由 `JwtAuthFilter` 消费；其余三列仍按原计划等待后续模块。
  消费方（读 `language`、把 requires-rebuild 接到参考解上）刻意不写：importer 冻结着，
  `language` 列会长期为空 → 可用 oracle 数为 0 → 配合「证据不足拒写」，现在写只会拿到一个
  恒假的分支。等允许动 importer 的那一轮一起做。
  仍在的一个口子：**题目没有任何官方用例时，`ReAuditPlanner.anchor` 把全部参考解视为
  「已锚定」**——那种题一旦有 ≥2 条参考解，共识审计就能在**没有地面真相**的情况下启用
  AI 用例并写入参考解产出的期望输出。今天 `reference_solution` 是空表，所以不会发生；
  要收紧就改成「无官方用例则拒绝形成共识」，但那会让那 5 道只有 AI 用例的题连共识都过不了，
  所以单独一轮再定。
- **有 5 道题只有 AI 用例、一条官方示例都没有**（`question.id` = 254 / 311 / 314 / 336 / 355，
  共 21 条 `ai/consensus` 用例），其中 254 / 314 / 355 的正文只有 21 个字符——
  内容是「该题是 Leetcode Plus 会员题」。这批题的转换状态却是 `ok`，也就是**可以提交**。
  用例内容现在对用户公开（见下），所以它们等于「只给数据不给题面」，读一遍用例就能特判通过。
  要修只有两条路：补题面/官方示例（人工产出），或下线该题。都属于单独一轮，
  别顺手在本轮里删数据。

## 用例可见性口径（容易改反，改前先读这段）

- **提交结果**：所有参与判题的用例，输入与期望**一律下发**，只用一枚来源徽章
  （`SubmissionResultVO.source`）标出它不是题目自带的示例。后端把 `source` 一并给前端，
  前端在 `lib/verdict.ts#caseSourceBadge` 里决定徽章文案。
- **题目详情 / `GET /api/questions/{slug}/judge-cases`**：对普通用户仍然**只给官方示例**。
- 两个口径**不同是刻意的**，不要为了「看起来一致」而合并：详情页给的是做题材料，一次列全
  等于取消判题「遇到第一个非 AC 就返回」带来的天然节流；结果面板给的是判题反馈，
  下发的是用户**已经撞上**的那一条。
- 历史：这里曾经反过来（非官方用例的内容被隐藏），理由是防「改一处、提交一次」逐条拖出用例。
  实测下来那条防线只咬到上面那 5 道题——把「没有材料」当成「安全」是误判，于是改成公开 + 标注。

## 仓库习惯

- 提交信息：`<英文类型>: <中文描述>`，类型限
  `feat / fix / docs / style / refactor / perf / test / build / ci / chore / revert`
  （由 `~/.git-hooks/commit-msg` 强制，`--no-verify` 可绕过）
- 注释写「为什么」，不写「是什么」。这个仓库的注释密度是刻意维持的，别顺手精简掉
- **标识符不用非惯例缩写**：`queryWrapper` 而不是 `qw`，`request` 而不是 `req`，
  `judgeCase` 而不是 `tc`，`submissionVO` 而不是 `vo`。豁免名单（这些缩写是圈内共识读法，
  展开反而变噪音）：循环下标 `i`/`j`、异常变量 `e`、lambda 形参 `k`/`v`、`prev`/`next`、
  `id`/`url`/`key`/`log`、`SecurityConfig` 里的 `http`。
  边界：**类名不动**（`*VO`/`*DTO`/`*Request` 后缀是 Java 惯例，且改名会连带前端契约），
  **字符串里的示例程序不动**（`JavaLanguage#template`、测试夹具里的 `Scanner sc` 那类是给用户看的起步代码，
  不是我们的变量）。Java 侧暂无 checkstyle，靠 review 与这条约定兜。
- 用例可信模型：官方 + AI 共识 + 管理员审核三类才参与判题；AI 生成走
  「暴力解与优化解输出一致才入库」——**宁可少，不能多**

---

## 验证本文件生效

新开一个 agent 会话，先问一句：「你加载了哪些项目指令文件？这个仓库跑测试用什么命令？」——答不上 `./mvnw -B -ntp verify` 或 `check-surface`，说明本文件没被加载，先解决加载问题再开始干活。
