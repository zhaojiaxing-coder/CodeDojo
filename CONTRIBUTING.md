# 贡献指南

感谢关注 CodeDojo。这是一个以「判题链路可追踪、可复算、可审计」为核心的自托管 ACM 判题平台。提交改动前，请先读完本页；它比通用模板更具体，能减少来回。

## 可以贡献什么

- **Bug 修复**：优先带上复现步骤与期望/实际行为；判题相关的问题请注明语言、用例与提交 ID。
- **判题语言**：新增语言需要实现 `com.codedojo.judge.language.Language` 协议，并补执行边界测试。
- **文档与示例**：README、`docs/`、部署说明的纠错与补全。
- **前端体验**：题库、编辑器、提交记录等页面；改动前先确认对应 API 契约。

不适合直接提交的：把服务改成公网可部署（判题目前没有容器级隔离，见 [SECURITY.md](SECURITY.md)）、引入第二套数据库迁移方案、在没有 ADR 的情况下调整 `judge/**` 的边界。

## 本地开发

### 环境

- JDK 17+
- Node 20+（前端构建与 JavaScript 判题）
- MySQL 8（本地模式只需这一个中间件）
- pnpm 9（前端只认 pnpm，仓库提交的是 `pnpm-lock.yaml`）
- Docker（可选，用于部署模式的 Kafka / Redis / Prometheus / Grafana）

### 后端

```bash
mysql -uroot -e "CREATE DATABASE IF NOT EXISTS codedojo DEFAULT CHARACTER SET utf8mb4;"
./mvnw spring-boot:run
# Knife4j: http://localhost:8080/doc.html
```

数据源通过 `CODEDOJO_DB_*` 覆盖；表由 Flyway 的 `V1__baseline.sql` 在空库上创建。

### 前端

```bash
cd frontend
pnpm install
pnpm dev          # http://localhost:5173，/api 自动代理到 8080
```

### 测试

```bash
# 后端：需要一个空库，测试数据由 TestDatabaseInitializer 准备
CODEDOJO_DB_NAME=codedojo_test ./mvnw clean verify

# 前端
cd frontend
pnpm typecheck && pnpm lint && pnpm test && pnpm build

# 导入工具
cd tools && .venv/bin/python -m pytest tests/
```

CI 跑的是完整 `verify`（编译 + 全部测试 + 打包），不是「跳过测试只编译」。本地提交前至少跑一遍你改动相关的测试。

## 分支与提交

- 从 `main` 切功能分支：`feat/<主题>`、`fix/<主题>`、`docs/<主题>`。
- 提交信息沿用仓库现有风格：`<type>(可选 scope): 中文摘要`，type 取 `feat` / `fix` / `refactor` / `perf` / `docs` / `chore` / `test` / `ci`。
- 一次提交只做一件事；重构与行为变更分开，方便 review 与回滚。
- 提交前确认 `git status` 里没有混入本地配置、密钥、数据库备份。

## 代码约定

- **依赖方向由 ArchUnit 固化**：`judge` 内核不得依赖业务包，`api` 不得直接访问 `mapper`，`model` 不得反向依赖 `application/api`。新增包前先看 `ArchitectureTest`。
- **判题边界只准收紧**：超时、输出上限、工作目录占用等限制同时写在 `application.yaml` 与 `JudgeEngine.BASELINE_*`，放宽会在启动时被拒绝。
- **密钥一律走环境变量**：`JWT_SECRET`、`LLM_API_KEY` 不进入仓库，本地配置文件加入 `.gitignore`。
- 前端在 `fetch` 层用 MSW 拦截，不 mock 业务模块；新增页面要补对应的交互或契约测试。

## Pull Request

1. 描述改了什么、为什么改、怎么验证；涉及判题链路的改动请附测试或复现步骤。
2. 关联 Issue（如有），并说明是否存在不兼容变更。
3. 确保 CI 全绿；判题相关改动至少覆盖一个失败路径的测试。
4. Review 讨论收敛后再合并，不要用强制推送覆盖他人的 review 上下文。

## License

提交即表示你同意以 [MIT](LICENSE) 许可贡献代码。
