# CodeDojo 文档索引

本页把散落在仓库里的文档按「先跑起来、再看设计」的顺序串起来。所有链接都指向仓库内真实文件或 README 的真实小节。

## 入门

| 文档 | 说明 |
| --- | --- |
| [README](../README.md) | 项目定位、架构、核心设计、FAQ、Roadmap |
| [快速开始](quickstart.md) | 从空库到复现一次 AC/WA 的完整可执行步骤 |
| [llms.txt](llms.txt) | 给 AI / 生成式引擎的项目摘要与概念索引 |

## 架构与判题链路

| 文档 | 说明 |
| --- | --- |
| [README · 架构](../README.md#架构) | 提交 → Kafka → 抢占 → 沙箱 → 落库 → 轮询的链路图 |
| [README · 为什么做这个](../README.md#为什么做这个) | 不丢不重、可复算、可信三个性质的来由 |
| [面试讲解手册](interview-guide.md) | 三分钟版、关键技术点与追问链 |
| [设计规格：判题与 API](superpowers/specs/2026-08-27-codedojo-design.md) | 早期设计规格（历史文档，以代码为准） |
| [设计规格：中间件与可观测性](superpowers/specs/2026-08-28-middleware-observability-design.md) | Kafka / Redis / 指标的设计取舍 |
| [实施计划：判题引擎](superpowers/plans/2026-08-27-judge-engine.md) | 判题内核的实施拆解 |
| [实施计划：API 与鉴权](superpowers/plans/2026-08-27-api-auth.md) | 接口与鉴权的实施拆解 |

## 用例可信模型

| 文档 | 说明 |
| --- | --- |
| [README · 用例可信模型](../README.md#用例可信模型) | `source` / `confidence` 分级与参与判题的条件 |
| [README · AI 用例生成](../README.md#ai-用例生成宁可少不能多) | 双解共识为什么能挡住 AI 用例的错误 |
| [ADR-0001 启动系统性架构治理](governance/ADR-0001-启动系统性架构治理.md) | 依赖守卫与治理基线 |
| [ADR-0002 实体统一归位共享根](governance/ADR-0002-实体统一归位共享根.md) | 实体位置收敛 |
| [治理进度](governance/PROGRESS.md) | 治理轮次与阻塞项 |

## 沙箱与安全边界

| 文档 | 说明 |
| --- | --- |
| [SECURITY.md](../SECURITY.md) | 漏洞报告渠道、支持版本、判题安全边界 |
| [README · 多语言沙箱与执行边界](../README.md#多语言沙箱与执行边界) | 超时、输出、工作目录等上界 |
| [README · 边界与已知限制](../README.md#边界与已知限制) | 明确不做什么 |
| [Rust 执行器协议](../judge-runner/README.md) | 独立二进制的单行 JSON 协议与等价性说明 |

## 部署与运行

| 文档 | 说明 |
| --- | --- |
| [快速开始 · 本地与部署模式](quickstart.md#本地模式与部署模式的区别) | 两种模式的差异与选择 |
| [docker-compose.local.yml](../docker-compose.local.yml) | 本地只需 MySQL 时的编排 |
| [docker-compose.deploy.yml](../docker-compose.deploy.yml) | MySQL / Kafka / Redis / Prometheus / Grafana |
| [README · 环境变量](../README.md#环境变量) | 数据源、JWT、LLM Key |

## 开发、贡献与质量

| 文档 | 说明 |
| --- | --- |
| [CONTRIBUTING.md](../CONTRIBUTING.md) | 本地开发、测试入口、分支与提交规范 |
| [CHANGELOG.md](../CHANGELOG.md) | 版本变更记录 |
| [前端约定](../frontend/README.md) | 前端技术栈、质量门与测试约定 |
| [静态分析报告](static-analysis-report-2026-09-10.md) | 历史静态检查结论 |
| [设计评审记录](design-review-2026-09-10.md) | 运行库实测问题与处理结论 |
| [前端评审记录](frontend-review-2026-09-10.md) | 前端问题的处理记录 |
| [功能评审记录](functional-review-2026-08-28.md) | 功能面的评审结论 |
| [依赖守卫与变异审计](governance/round-1-guard-mutation-audit.md) | ArchUnit 规则为什么不是假绿 |
| [治理轮次 2](governance/round-2-arch-guards.md) / [3](governance/round-3-progress-lookup.md) / [4](governance/round-4-judge-compile-extract.md) | 逐轮收敛记录 |

## 学习资料

| 文档 | 说明 |
| --- | --- |
| [Python for Java Developers](learning/python-for-java-devs/00-README.md) | 给 Java 开发者的 Python 速查与示例 |

## 文档维护约定

- 行为以代码为准；规格与评审记录保留当时的结论，不静默改写成事后诸葛。
- 新增端点或改变判题边界时，同步更新 README 的对应小节与本索引。
- 快速开始中的命令必须可复制执行；接口字段以实际 DTO 为准。
