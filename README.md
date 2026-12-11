# CodeDojo

<p align="center">
  <b>把一次提交变成可追踪、可复算、可审计的判题任务。</b><br/>
  <sub>ACM 在线判题 · 题库导入 → 提交 → Kafka 队列 → 沙箱执行 → 结果轮询</sub>
</p>

<p align="center">
  <a href="https://github.com/zhaojiaxing-coder/CodeDojo"><img src="https://img.shields.io/github/stars/zhaojiaxing-coder/CodeDojo?style=flat-square&logo=github&label=Stars" alt="GitHub Stars"></a>
  <a href="https://github.com/zhaojiaxing-coder/CodeDojo"><img src="https://img.shields.io/github/forks/zhaojiaxing-coder/CodeDojo?style=flat-square&logo=github&label=Forks" alt="GitHub Forks"></a>
  <img src="https://img.shields.io/badge/license-MIT-2F74C0?style=flat-square" alt="MIT License">
  <br/>
  <img src="https://img.shields.io/badge/Java-17+-FF9900?style=flat-square&logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot">
  <img src="https://img.shields.io/badge/MyBatis-Plus-000000?style=flat-square" alt="MyBatis-Plus">
  <img src="https://img.shields.io/badge/React-19-61DAFB?style=flat-square&logo=react&logoColor=white" alt="React">
  <img src="https://img.shields.io/badge/TypeScript-6-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript">
  <img src="https://img.shields.io/badge/MySQL-8-4479A1?style=flat-square&logo=mysql&logoColor=white" alt="MySQL">
  <img src="https://img.shields.io/badge/Kafka-3.7-231F20?style=flat-square" alt="Kafka">
  <img src="https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white" alt="Redis">
  <img src="https://img.shields.io/badge/Prometheus-Grafana-E6522C?style=flat-square" alt="Prometheus">
</p>

<p align="center">
  <sub><code>162 个后端测试</code> · <code>4 种判题语言</code> · <code>15 张表</code> · <code>2 个并发消费者</code></sub>
</p>

---

## CodeDojo 是什么

CodeDojo 是一个可自托管的 **ACM 在线判题平台（Online Judge）**：导入题目后，用户在浏览器里写代码并提交，后端通过 Kafka 异步队列把任务交给沙箱执行，Java / Python / Go / JavaScript 四种语言编译运行后逐例比对，结果回写并由前端轮询展示。

它的重点不是「能跑代码」，而是把判题做成一条**可追踪、可复算、可审计**的任务：消息重复、消费者并发、应用重启都不会让同一次提交被判两次；用例本身经过来源与置信度校验，未验证的 AI 用例或用户投稿不会悄悄影响结果。

适合：想自己搭一套 OJ 的课程 / 社团、需要研究异步判题与用例治理的开发者、想读一条完整判题链路的后端同学。

## 目录

- [为什么做这个](#为什么做这个)
- [架构](#架构)
- [核心设计](#核心设计)
- [与同类方案的定位差异](#与同类方案的定位差异)
- [快速开始](#快速开始)
- [技术栈](#技术栈)
- [测试](#测试)
- [常见问题](#常见问题)
- [目录结构](#目录结构)
- [设计决策与文档](#设计决策与文档)
- [Roadmap](#roadmap)
- [边界与已知限制](#边界与已知限制)
- [环境变量](#环境变量)
- [License](#license)

---

## 为什么做这个

在线判题看起来只是「接收代码、跑一遍、比输出」。真正难的是在**执行不可信代码**的前提下，让结果同时满足三个性质：

- **不丢不重**：消息重复投递、应用重启、多个消费者并发抢占时，一次提交只能被判一次；
- **可复算**：同一份代码、同一组用例，任何时候重跑都得到同一结论；
- **可信**：用例本身可能是错的、未审核的、AI 生成未验证的——它们不能悄悄影响判题结果。

CodeDojo 把这三件事收敛到一条主链路里：提交落库 → Kafka 队列 → 原子抢占 → 沙箱执行 → 单事务落库 → 前端轮询。下面每个设计都围绕这条链路展开。

## 架构

```mermaid
flowchart LR
  FE["React 前端"] -->|"REST /api"| BE["Spring Boot 后端"]
  BE -->|"submit"| K[("Kafka judge-jobs")]
  BE -->|"run 同步判题"| ENG["JudgeEngine"]
  JC["JudgeConsumer ×2"] -->|"拉取任务"| K
  JC -->|"原子抢占 + 单事务落库"| DB[("MySQL")]
  JC --> ENG
  ENG -->|"编译 / 沙箱执行"| LANG["Java / Python / Go / JavaScript"]
  DB -->|"轮询结果"| FE
  TOOL["Python 导入 / 审计"] -->|"LLM 生成 + 双解验证"| DB
```

**判题幂等设计**：消费者始终以数据库为唯一真相。`queued → running` 用条件更新（`WHERE verdict='queued'`）原子抢占，重复消息直接跳过；判题明细、提交终态、题目状态在**同一事务**内落库，`submission_result` 唯一索引兜底；应用重启时 `requeuePending` 先重置 running 再重投。

## 核心设计

### 用例可信模型

判题结果不可信，通常不是判题器写错了，而是用例本身没被验证过。这个项目给每组用例标注 `source` 与 `confidence`，只有通过验证的组合才参与正式判题：

| source | confidence | 是否参与判题 | 来源与验证 |
| --- | --- | --- | --- |
| official | official | 是 | 题目自带官方示例，导入时转换校验通过 |
| ai | consensus | 是 | LLM 生成，暴力解与优化解双解输出一致 |
| ai | single | 否 | 未验证的 AI 输入，等待共识审计转正 |
| manual | pending | 否 | 用户投稿，默认进入待审核队列 |
| manual | approved | 是 | 管理员审核通过 |
| manual | rejected | 否 | 管理员驳回 |

- 正式判题只加载 `enabled=1` 且 `source=official` 或 `confidence ∈ {consensus, approved}` 的用例；
- 没有可信用例的题目**永远不会被判为 AC**（`failureReason=NO_TEST_CASE`），可用 `tools/gen_ai_cases.py --missing` 补齐；
- 共识审计（`re-audit`，仅管理员）开始时先禁用全部 AI 用例，只有重新通过双解共识的才启用。

### AI 用例生成：宁可少，不能多

`tools/` 用 LLM 生成边界输入与参考解，但**输入只有同时通过暴力解与优化解的输出比对才入库**。这一步把「模型觉得对」换成「两种独立实现结果一致」，避免 AI 把错误用例带进判题链路。

### 多语言沙箱与执行边界

四种语言各自实现 `Language` 协议：编译 → 子进程执行 → 输出归一化 → 逐例比对。执行器给每个提交套上**上界**（只准收紧，放宽会在启动时被拒绝）：

| 限制 | 值 |
| --- | --- |
| 编译超时 | 10 s |
| 单用例超时 | 2 s |
| 运行超时 | 5 s |
| 单次输出 | 10 MiB |
| 工作目录总占用 | 512 MiB（看门狗每 250 ms 采样，超限即杀进程判 DLE） |

限制同时写进 `application.yaml` 和 `JudgeEngine.BASELINE_*`，让「谁把限制放宽了」在 diff 里可见。

### 每日一题：确定性轮转

按自然日从**可判题**题池里确定性选一道：同一天任何设备、任何实例拿到同一题。不建表、不依赖定时任务，重启也不会漂移，并附带最近 7 天的完成与提交次数。

### 题解社区与权限

通过题目后才可发布题解，一人一题一篇；标题与点赞数公开，正文仅通过者可见；支持点赞、编辑与作者/管理员删除。权限判断落在 Service 层，而不是散落在 Controller。

### 可观测性

Actuator + Micrometer 暴露指标，Prometheus 抓取，Grafana 看板；Kafka UI 观察消费进度与积压。

### 刷题产品面

题库列表与详情、难度/标签/做题状态筛选、随机一题、收藏与题单、提交历史与做题统计，配合每日一题和题解社区构成完整的刷题闭环。

### 工程约束

- `ArchitectureTest` 用 ArchUnit 固化依赖方向：`judge` 内核不得依赖任何业务功能包，`api` 不得直接访问 `mapper`，`model` 不得反向依赖 `application/api`；
- 162 个后端测试覆盖状态迁移、幂等、鉴权与判题边界，CI 跑完整 `verify` 而不是「跳过测试只编译」；
- 前端用 oxlint + tsc + vitest，测试在 `fetch` 层用 MSW 拦截，不 mock 业务模块。

## 与同类方案的定位差异

| 维度 | 常见轻量 OJ | 在线 IDE / 代码运行服务 | CodeDojo |
| --- | --- | --- | --- |
| 定位 | 课程或校内刷题 | 单次运行 / 调试代码 | 自托管 ACM 判题 + 用例治理 |
| 判题调度 | 多为同步判题或简单队列 | 通常同步执行 | Kafka 消费者 + 原子抢占 + 结果唯一索引 |
| 用例可信 | 依赖题目自带用例 | 不涉及 | `source`/`confidence` 分级，AI 用例需双解共识 |
| 隔离能力 | 视部署而定，常无进程外隔离 | 由平台方负责 | 只有进程级限制，明确要求本机 / 可信内网 |
| 运营能力 | 手工建题 | 不涉及 | Python 导入 + 管理端审核 / 重审 / 重判 |
| 适合场景 | 小规模校内使用 | 临时跑一段代码 | 研究完整判题链路，或自用刷题 |

这不是「比所有方案更好」的对比，而是定位差异：CodeDojo 把力气放在判题一致性与用例治理上，代价是隔离能力有限、运营功能收敛在单仓库内。

## 快速开始

> 需要一条从空库到复现 AC/WA 的完整命令序列？见 [快速开始（可执行版）](docs/quickstart.md)。

### 环境要求

JDK 17+ · Node 20+（前端构建与 JavaScript 判题运行环境）· Python 3.12+（可选，题库导入）· Docker（可选，中间件）

```bash
git clone https://github.com/zhaojiaxing-coder/CodeDojo.git
cd CodeDojo
```

### 本地模式（只需 MySQL）

默认连本机 MySQL（`root` / 空密码），建一个空库即可，表由 Flyway 在启动时创建：

```bash
mysql -uroot -e "CREATE DATABASE IF NOT EXISTS codedojo DEFAULT CHARACTER SET utf8mb4;"
./mvnw spring-boot:run          # http://localhost:8080/doc.html
```

数据源可用 `CODEDOJO_DB_HOST` / `CODEDOJO_DB_PORT` / `CODEDOJO_DB_NAME` / `CODEDOJO_DB_USERNAME` / `CODEDOJO_DB_PASSWORD` 覆盖。本地模式不需要 Redis 或 Kafka，提交由本地 2 线程判题池异步处理。

想用 Docker 的 MySQL：`docker compose -f docker-compose.local.yml up -d`（映射到宿主 **3307**），再以 `CODEDOJO_DB_PORT=3307 CODEDOJO_DB_PASSWORD=root` 启动。

### 部署模式（MySQL / Kafka / Redis / Prometheus / Grafana）

```bash
docker compose -f docker-compose.deploy.yml up -d
export CODEDOJO_DB_PASSWORD="<数据库密码>"
export JWT_SECRET="$(openssl rand -base64 48)"
SPRING_PROFILES_ACTIVE=deploy ./mvnw spring-boot:run
```

`JWT_SECRET` 缺失或不足 32 字节时应用**直接拒绝启动**，避免用源码里的固定密钥签发 Token。

> **不要把本服务暴露到公网。** 判题直接在应用宿主机上运行用户提交的代码：清理了环境变量、回收子进程、限制了 CPU 与文件大小，但没有容器、namespace、seccomp 或网络隔离。提交一段代码就能读应用可读的文件、连内网地址、开后台进程。当前定位是**本机自用**，隔离方案见 `AGENTS.md` 的「已知的现状与风险」。

### 前端（端口 5173，`/api` 自动代理）

```bash
cd frontend
pnpm install
pnpm dev
```

前端只认 **pnpm**（仓库提交的是 `pnpm-lock.yaml`）。质量门：`pnpm typecheck` · `pnpm lint` · `pnpm test` · `pnpm build`，约定见 [`frontend/README.md`](frontend/README.md)。

### 导入题目（可选，需网络）

```bash
tools/.venv/bin/pip install -r tools/requirements.txt
tools/.venv/bin/python tools/import.py 100      # 导入 100 道高频题
```

空库不会自带题目、标签和判题用例。需要审核用例时，把账号提为管理员：

```sql
UPDATE app_user SET role = 'ADMIN' WHERE username = '你的用户名';
```

## 技术栈

| 端 | 技术 |
| --- | --- |
| 后端 | Spring Boot 3.5 · MyBatis-Plus · Spring Security · JWT (jjwt) · Kafka · Redis · Actuator/Micrometer · Knife4j |
| 前端 | React 19 · TypeScript · Vite · Monaco Editor · React Router 7 · MSW + Vitest |
| 中间件 | MySQL 8 · Apache Kafka · Redis 7 · Prometheus · Grafana · Kafka UI |
| 导入工具 | Python（requests / pymysql），可选 LLM 用例生成 |

## 测试

```bash
CODEDOJO_DB_NAME=codedojo_test ./mvnw clean verify   # 后端 162 个测试 + 架构约束
cd frontend && pnpm test                             # 22 个前端测试文件（MSW）
cd tools && .venv/bin/python -m pytest tests/        # 导入工具测试
```

## 常见问题

**Q：为什么用 Kafka，而不是直接在线程池里判？**

判题是典型的「提交峰值高、执行慢」负载。Kafka 把提交与执行解耦，消费者可以独立扩容，消息重复投递时由数据库的条件更新与唯一索引兜底。本地模式不需要 Kafka，会退化为 2 线程判题池，方便单机调试。

**Q：判题沙箱安全吗？能不能公网部署？**

不能公网部署。执行器只做了进程级防护（清理环境变量、回收子进程、CPU/文件大小/输出/工作目录上限），没有容器、namespace 或网络隔离。当前定位是本机自用或可信内网，详见 [SECURITY.md](SECURITY.md)。

**Q：用例可信模型解决了什么？**

它回答的是「这组用例凭什么参与判题」。官方用例导入即校验；AI 生成用例必须通过暴力解与优化解的输出比对；用户投稿默认待审，管理员通过后才生效。没有可信用例的题目会被判为 `NO_TEST_CASE`，而不是拿未验证用例凑合。

**Q：为什么数据库只有一个 baseline 迁移？**

项目仍在早期，结构变更的方式是修改 `V1__baseline.sql` 并重建库，避免在还没有稳定用户时维护一条容易断裂的增量迁移链。等接口稳定后再引入增量迁移。

**Q：支持哪些语言？新增语言要改哪里？**

当前是 Java、Python、Go、JavaScript。新增语言需要实现 `com.codedojo.judge.language.Language` 协议（编译命令、运行命令、源码文件名、输出归一化），注册进 `LanguageRegistry`，并补执行边界测试。

**Q：没有导入题目，装好能直接用吗？**

能启动，但题库为空。可以用 `tools/import.py` 导入公开题目，或通过管理端手工建题；判题用例为空时题目不会被判 AC。

**Q：不配置 `LLM_API_KEY` 会影响判题吗？**

不会。AI 用例生成是可选工具；没配置 Key 时跳过生成，已有用例照常判题。

**Q：为什么同时有 Java 和 Rust 两套执行器？**

Java `ProcessExecutor` 是主链路；Rust runner 是语义等价的独立二进制，用于验证「执行内核可以脱离 JVM 交付」，并通过单行 JSON 协议对接。两者边界一致，都只做进程级限制。

## 目录结构

```text
.
├── src/main/java/com/codedojo/   # Spring Boot 后端
│   ├── question/                 # 题目功能链：浏览 / 用例 / 草稿 / 进度 / 提交 / 每日一题 / 题解
│   ├── judge/                    # 纯判题内核：engine / executor / language / model
│   ├── auth/ security/           # 注册登录、JWT、角色与安全配置
│   └── common/ config/           # 公共组件与装配
├── frontend/                     # React + Vite + Monaco 前端
├── tools/                        # Python 导入管线 + LLM 用例生成
├── deploy/                       # Prometheus / Grafana 配置
└── docker-compose*.yml           # 本地与部署中间件编排
```

## 设计决策与文档

- [面试讲解手册](docs/interview-guide.md)：三分钟版、十一个技术点、追问链与已知不足
- [ADR-0001 启动系统性架构治理](docs/governance/ADR-0001-启动系统性架构治理.md)
- [ADR-0002 实体统一归位共享根](docs/governance/ADR-0002-实体统一归位共享根.md)
- [设计评审记录](docs/design-review-2026-09-10.md)：当时运行库的实测问题与处理结论

## Roadmap

以下是计划中的方向，不构成交付承诺；优先级会按实际使用反馈调整。

- [ ] 容器级沙箱：namespace / seccomp / cgroup 与只读文件系统，突破「仅本机自用」的限制
- [ ] 交互式判题与 Special Judge（当前只支持 ACM 标准输入输出）
- [ ] 增量数据库迁移链，替代「改 baseline 重建库」
- [ ] 更多判题语言与可插拔编译模板
- [ ] 判题队列的任务分片与公平调度
- [ ] 题库导入的更多来源、去重与版本化
- [ ] 题解与讨论的 moderation 能力

## 边界与已知限制

- **不做公网部署**：判题没有容器级隔离，只适合本机或可信内网；
- **不做分布式判题调度**：消费者直接竞争同一批队列，不引入调度中心与任务分片；
- **数据库迁移只有一个 baseline**：改结构的方式是改 `V1__baseline.sql` 并重建库，不做增量迁移链；
- **不追求覆盖所有题型**：ACM 输入输出模式，不含交互式判题与特殊评测（Special Judge）。

## 环境变量

| 变量 | 说明 | 默认 |
| --- | --- | --- |
| `CODEDOJO_DB_*` | 数据源主机 / 端口 / 库名 / 用户 / 密码 | localhost / 3306 / codedojo / root / 空 |
| `JWT_SECRET` | 签发 Token 的密钥，deploy 模式必填且 ≥ 32 字节 | 仅 local 有开发密钥 |
| `LLM_API_KEY` | AI 用例生成用的 Key，不配置则跳过生成 | - |
| `LLM_BASE_URL` | OpenAI 兼容网关 | `https://api.openai.com/v1` |
| `LLM_MODEL` | 生成模型 | `gpt-4o-mini` |

密钥一律通过环境变量注入，不要提交到仓库。

## License

[MIT](LICENSE)
