# CodeDojo · 力扣风格在线刷题平台

<p align="center">
  <b>把爬题、ACM 转换与异步判题串起来</b><br/>
  <sub>ACM 在线判题 · 题库导入 → 前端提交 → Kafka 队列 → JudgeEngine 沙箱执行 → 结果轮询</sub>
</p>

<p align="center">
  <a href="https://gitee.com/have-a-cup-of-java11/codedojo"><img src="https://gitee.com/have-a-cup-of-java11/codedojo/badge/star.svg?theme=dark" alt="Gitee Star"></a>
  <a href="https://gitee.com/have-a-cup-of-java11/codedojo"><img src="https://gitee.com/have-a-cup-of-java11/codedojo/badge/fork.svg?theme=dark" alt="Gitee Fork"></a>
  <br/>
  <img src="https://img.shields.io/badge/Java-17+-FF9900?style=flat-square&logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring%20Boot">
  <img src="https://img.shields.io/badge/Spring%20Security-JWT-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring%20Security">
  <img src="https://img.shields.io/badge/MyBatis-Plus-持久层-000000?style=flat-square" alt="MyBatis-Plus">
  <img src="https://img.shields.io/badge/React-19-61DAFB?style=flat-square" alt="React">
  <img src="https://img.shields.io/badge/TypeScript-6-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript">
  <img src="https://img.shields.io/badge/Vite-前端构建-646CFF?style=flat-square" alt="Vite">
  <img src="https://img.shields.io/badge/MySQL-8-4479A1?style=flat-square&logo=mysql&logoColor=white" alt="MySQL">
  <img src="https://img.shields.io/badge/Kafka-3.7-231F20?style=flat-square" alt="Kafka">
  <img src="https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white" alt="Redis">
  <img src="https://img.shields.io/badge/Python-3.12-3776AB?style=flat-square&logo=python&logoColor=white" alt="Python">
  <img src="https://img.shields.io/badge/Prometheus-Grafana-E6522C?style=flat-square" alt="Prometheus">
</p>

<p align="center">
  <sub><code>156 个后端测试</code> · <code>4 种判题语言</code> · <code>2 个 JudgeConsumer 消费者</code></sub>
</p>

---

## 流程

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

---

## ✨ 功能特性

- **题库**：题目列表 / 详情 / 随机刷题，难度、标签、做题状态（todo/tried/solved）筛选，收藏与计划列表
- **题解社区**：通过题目后可发布题解（一人一题一篇，Markdown 正文 + 可选代码），标题与点赞数公开、正文仅通过者可见；支持点赞、编辑与作者/管理员删除
- **每日一题**：按自然日从**可判题**题池里确定性轮转一道（同一天任何设备、任何实例都是同一题），附带最近 7 天做没做、提交几次的记录；不建表、不依赖定时任务
- **判题**：「运行」支持单输入调试与官方示例逐例运行；「提交」走 **Kafka 异步判题队列**，前端轮询结果
- **多语言**：Java / Python / Go / JavaScript 四种判题引擎（编译 → 沙箱进程执行 → 输出比对）
- **用例可信模型**：官方用例（official）+ AI 共识用例（consensus）+ 管理员审核用例（approved）才参与正式判题；用户提交的用例默认进入**待审核**队列，杜绝未经审核的用例影响判题结果
- **AI 用例生成**：接入 LLM 生成边界输入与参考解，**暴力解 + 优化解输出一致才入库**（宁可少，不能多）
- **自动导入**：从 Codetop 高频题榜 + LeetCode 详情抓取，自动转换 ACM 格式写入 MySQL，支持断点续导
- **安全**：JWT 鉴权 + 轻量角色体系（USER / ADMIN）、Redis 限流、提交归属校验、参数白名单（防 SQL 注入）
- **可观测性**：Actuator + Micrometer → Prometheus → Grafana 大盘，Kafka UI 可视化消费进度

## 🧱 技术栈

| 端 | 技术 |
| --- | --- |
| 后端 | Spring Boot 3.5 · MyBatis-Plus · Spring Security · JWT (jjwt) · Kafka · Redis · Actuator/Micrometer · Knife4j |
| 前端 | React 19 · TypeScript · Vite · Tailwind CSS · Monaco Editor · React Router 7 |
| 中间件 | MySQL 8 · Apache Kafka · Redis 7 · Prometheus · Grafana · Kafka UI |
| 导入工具 | Python（requests / pymysql），可选 LLM 用例生成 |

## 🏗️ 架构

```mermaid
flowchart LR
  FE[React 前端] -->|REST /api| BE[Spring Boot 后端]
  BE -->|submit| K[(Kafka judge-jobs)]
  BE -->|run 同步判题| ENG[JudgeEngine]
  JC[JudgeConsumer ×2] -->|拉取任务| K
  JC -->|原子抢占 + 单事务落库| DB[(MySQL)]
  JC --> ENG
  ENG -->|编译/沙箱执行| LANG[Java / Python / Go / JavaScript]
  DB -->|轮询结果| FE
  TOOL[Python 导入/审计] -->|LLM 生成+双解验证| DB
```

**判题幂等设计**：消费者以 DB 为唯一真相——`queued → running` 采用条件更新（`WHERE verdict='queued'`）原子抢占，重复消息直接跳过；判题明细、提交终态、题目状态在**同一事务**内落库，`submission_result` 唯一索引兜底；应用重启时 `requeuePending` 先重置 running 再重投。

## 🚀 快速开始

### 0. 环境要求

JDK 17+ · Node 20+（前端构建 + JavaScript 判题运行环境）· Python 3.12+ · Docker（可选，用于中间件）

### 1. 本地启动依赖（仅 MySQL）

本地模式默认连**本机 MySQL**（brew / 原生安装，账号 `root`、空密码），先确保有这个库：

```bash
mysql -uroot -e "CREATE DATABASE IF NOT EXISTS codedojo DEFAULT CHARACTER SET utf8mb4;"
```

表结构由 Flyway 在启动时按 `src/main/resources/db/migration/V1__baseline.sql` 建好，不需要手工建表。
**这个文件是表结构的唯一真相源，而且只有一个版本**：改结构的方式是改它、然后重建库
（已建过表的老库不会因为改了 V1 而自动跟上）。步骤见 `AGENTS.md` 的「改表结构怎么做」。

想改用 docker 的 MySQL 也行（compose 里映射到宿主 **3307**，避开本机 3306，账号密码 `root/root`）：

```bash
docker compose -f docker-compose.local.yml up -d
CODEDOJO_DB_PORT=3307 CODEDOJO_DB_PASSWORD=root ./mvnw spring-boot:run
```

数据源环境变量：`CODEDOJO_DB_HOST`（默认 `localhost`）/ `CODEDOJO_DB_PORT`（默认 `3306`）/ `CODEDOJO_DB_NAME`（默认 `codedojo`）/ `CODEDOJO_DB_USERNAME`（默认 `root`）/ `CODEDOJO_DB_PASSWORD`（默认空）。`tools/` 下的 Python 导入管线读同一组变量。

后端默认使用 `local` profile，不需要 Redis 或 Kafka；提交会由本地 2 线程判题池异步处理。

### 2. 部署环境启动依赖（MySQL / Kafka / Redis / Grafana / Kafka UI）

```bash
docker compose -f docker-compose.deploy.yml up -d
export CODEDOJO_DB_PASSWORD="<数据库密码>"       # deploy profile 不再提供 root 默认密码
export JWT_SECRET="$(openssl rand -base64 48)"   # 必须显式注入，至少 32 字节
SPRING_PROFILES_ACTIVE=deploy ./mvnw spring-boot:run
```

部署模式的 MySQL 同样在宿主 **3307**（`application-deploy.yaml` 已按此配置），因此可以与本机 3306 的原生 MySQL 共存。
数据库密码必须显式注入；Kafka / Redis 地址可分别用 `CODEDOJO_KAFKA_SERVERS`、`CODEDOJO_REDIS_HOST`、
`CODEDOJO_REDIS_PORT` 覆盖。

`JWT_SECRET` 缺失或不足 32 字节时应用会**直接拒绝启动**（`jwt.secret` 不设默认值，避免用源码里的固定密钥签发 Token）。本地模式的开发密钥写在 `application-local.yaml`，仅供本机使用。

> ⚠️ **不要把本服务暴露到公网。** 判题是在应用宿主机上直接跑用户提交的代码的（只清了环境变量、
> 回收了子进程、限了 CPU 与单文件大小），没有容器、namespace、seccomp 或网络隔离：提交一段代码
> 就能读应用能读到的文件、连内网地址、开后台进程。当前定位是**本机自用**；隔离方案见
> `AGENTS.md` 的「已知的现状与风险」。

### 3. 启动后端（端口 8080）

```bash
./mvnw spring-boot:run
# 接口文档: http://localhost:8080/doc.html
```

### 4. 启动前端（端口 5173，/api 自动代理）

```bash
cd frontend
pnpm install
pnpm dev
```

前端目录用 **pnpm**（仓库提交的是 `pnpm-lock.yaml`，没有 `package-lock.json`，用 npm 会生成第二份锁文件）。
质量门：`pnpm typecheck` · `pnpm lint` · `pnpm test` · `pnpm build`；工程约定见 [`frontend/README.md`](frontend/README.md)。

### 5. 导入题目（可选，需网络）

```bash
tools/.venv/bin/pip install -r tools/requirements.txt   # 首次
tools/.venv/bin/python tools/import.py 100              # 导入 100 道高频题
```

MySQL 只有空表结构时不会自动带有题目、标签和判题用例；需要执行上面的导入命令，或连接已有的 CodeDojo 数据库卷。首次导入前请确认后端使用的数据库就是 `codedojo`。

### 6. 提升管理员（用例审核 / 重新校验需要）

```sql
UPDATE app_user SET role = 'ADMIN' WHERE username = '你的用户名';
```

## 🧪 用例可信模型（核心设计）

| source | confidence | 是否参与正式判题 | 说明 |
| --- | --- | --- | --- |
| official | official | ✅ | 题目自带官方示例，导入时转换校验通过 |
| ai | consensus | ✅ | LLM 生成，暴力解+优化解双解输出一致 |
| ai | single | ❌ | 未验证的 AI 输入，等待共识审计转正 |
| manual | pending | ❌ | 用户提交，等待管理员审核 |
| manual | approved | ✅ | 管理员审核通过 |
| manual | rejected | ❌ | 管理员驳回 |

- 正式判题只加载 `enabled=1` 且 `source=official` 或 `confidence ∈ {consensus, approved}` 的用例
- 没有可信用例的题目**永远不会被判为 AC**（`failureReason=NO_TEST_CASE`），可通过 `tools/gen_ai_cases.py --missing` 一键补齐
- 共识审计（`re-audit`，仅管理员）开始时先禁用全部 AI 用例，只有通过双解共识的才重新启用

## 📚 API 概览

| 模块 | 端点 | 说明 |
| --- | --- | --- |
| 认证 | POST /api/auth/register · /api/auth/login | 注册 / 登录 |
| 题目 | GET /api/questions | 列表（难度/标签/状态筛选） |
| 题目 | GET /api/questions/{slug} · /api/questions/random | 详情 / 随机一题 |
| 题目 | GET /api/daily?days= | 每日一题（今天 + 最近 N 天记录，默认 7，上限 30） |
| 判题 | POST /api/questions/{slug}/run · /submit | 运行 / 提交 |
| 提交 | GET /api/submissions/{id} · /api/submissions | 详情 / 历史 |
| 用例 | POST /api/questions/{slug}/judge-cases | 提交候选用例（待审核） |
| 用例 | POST /api/judge-cases/{id}/approve · /reject | 管理员审核 |
| 用例 | POST /api/questions/{slug}/re-audit | 管理员：转换回放 + 共识审计 |
| 语言 | GET /api/languages | 判题语言列表 |
| 题解 | GET /api/questions/{slug}/solutions · /solutions/state | 题解列表（未通过只给标题）/ 题解区状态 |
| 题解 | GET /api/solutions/{id} · GET /api/my/solutions | 题解正文 / 我写过的题解 |
| 题解 | POST /api/questions/{slug}/solutions · PUT/DELETE /api/solutions/{id} | 发布 / 编辑 / 删除 |
| 题解 | POST /api/solutions/{id}/like | 点赞开关 |

## 📁 目录结构

```text
.
├── src/main/java/com/codedojo/   # Spring Boot 后端
│   ├── question/                 # 题目功能链：浏览/用例/草稿/进度/提交/每日一题/题解
│   ├── judge/                    # 纯判题内核：engine/executor/language/model
│   ├── auth/                     # 注册、登录与用户模型
│   ├── security/                 # JWT / 角色 / 安全配置
│   └── common/ config/           # 公共组件与装配
├── frontend/                     # React + Vite + Monaco 前端
├── tools/                        # Python 导入管线 + LLM 用例生成
├── deploy/                       # Prometheus / Grafana 配置
└── docker-compose.yml            # 中间件编排
```

## ✅ 测试

```bash
CODEDOJO_DB_NAME=codedojo_test ./mvnw clean verify  # 后端 156 个测试 + 架构约束
cd frontend && npx vitest                              # 前端测试
cd tools && .venv/bin/python -m pytest tests/          # 工具测试
```

## 🔑 可选环境变量（AI 用例生成）

| 变量 | 说明 | 默认 |
| --- | --- | --- |
| LLM_API_KEY | LLM API Key（不配置则跳过 AI 生成） | - |
| LLM_BASE_URL | OpenAI 兼容网关地址 | https://api.openai.com/v1 |
| LLM_MODEL | 模型名 | gpt-4o-mini |

> ⚠️ 请勿将 API Key 提交到仓库；通过环境变量或本地配置文件注入。

## 📄 License

[MIT](LICENSE)
