# CodeDojo 前端

力扣（LeetCode）风格 ACM 在线判题平台的 Web 端：题库列表 / 题面详情 / Monaco 代码编辑器 /
运行与提交判题 / 题单 / 收藏 / 标签 / 提交记录 / 做题统计。

后端是同一仓库里的 Spring Boot 应用（`../src/main/java`），前端只通过 HTTP + JSON 与它通信。

---

## 技术栈

版本取自 `frontend/package.json`（下表为声明范围；实际安装版本见 `pnpm-lock.yaml`）。

| 分类 | 依赖 | 版本 | 说明 |
| --- | --- | --- | --- |
| 运行时 | `react` / `react-dom` | `^19.2.8` | React 19，`StrictMode` + `createRoot` |
| 路由 | `react-router-dom` | `^7.18.2` | 路由级 `lazy()` 代码分割，见 `src/router.tsx` |
| 编辑器 | `@monaco-editor/react` | `^4.7.0` | VS Code 同款编辑器，用于答题区 |
| 构建 | `vite` | `^8.2.2` | 需要 Node `^20.19.0 \|\| >=22.12.0` |
| 构建 | `@vitejs/plugin-react` | `^6.1.0` | 基于 Oxc 的 React 插件 |
| 构建 | `postcss` + `autoprefixer` | `^8.5.26` / `^10.5.4` | 仅做厂商前缀，见 `postcss.config.js` |
| 语言 | `typescript` | `~6.0.2` | 严格模式，Project References（`tsconfig.json` → app / node） |
| 测试 | `vitest` | `^4.1.11` | jsdom 环境，`globals: true` |
| 测试 | `msw` | `^2.15.0` | 在 `fetch` 层拦截请求，不 mock 业务模块 |
| 测试 | `@testing-library/react` | `^16.3.2` | 组件测试 |
| 测试 | `@testing-library/jest-dom` | `^7.0.1` | DOM 断言扩展 |
| 测试 | `@testing-library/user-event` | `^14.6.6` | 真实用户交互模拟 |
| 测试 | `jsdom` | `^30.0.1` | DOM 环境 |
| 测试 | `@vitest/coverage-v8` | `^4.1.11` | 覆盖率（版本需与 vitest 主次版本一致） |
| 静态分析 | `oxlint` | `^1.79.0` | 替代 ESLint 的 Rust linter |
| 静态分析 | `oxlint-tsgolint` | `^7.0.2001` | 类型感知规则所需的 TS 后端 |
| 格式化 | `prettier` | `^3.9.6` | 配置见 `.prettierrc.json` |

包管理器：**pnpm**（`pnpm-lock.yaml` 为 `lockfileVersion: '9.0'`，与 pnpm 9 / 10 兼容；
本项目在 pnpm 9.15.9 下验证）。不要用 `npm install` 或 `yarn`，会生成第二份锁文件。

> **Tailwind 已被刻意移除。** 本项目从未使用任何 Tailwind 工具类，样式全部是
> `src/index.css` 里的自定义语义类；而 `tailwind.config.js` 又把 `src/styles/tokens.css`
> 的调色板重抄了一遍，等于同一套设计令牌有两个真源。移除后：
> `@tailwind base` 由 `src/styles/reset.css` 显式取代，`tailwindcss` 依赖与
> `tailwind.config.js` 一并删除。

---

## 本地开发

### 1. 装依赖

```bash
pnpm install          # 在 frontend/ 目录下；CI 用 pnpm install --frozen-lockfile
```

### 2. 起后端

前端所有数据都来自后端（默认 `http://localhost:8080`），所以需要先把后端跑起来。

local profile 默认连**本机原生 MySQL**（`brew` 安装的 3306，账号 `root`、**空密码**）：

```bash
# 仓库根目录：先确保有这个库（表结构由后端启动时读 db/schema.sql 幂等创建）
mysql -uroot -e "CREATE DATABASE IF NOT EXISTS codedojo DEFAULT CHARACTER SET utf8mb4;"

./mvnw spring-boot:run                             # 起 Spring Boot，监听 8080
```

想用 Docker 里的 MySQL 也可以（compose 把它映射到宿主 **3307** 以避开本机 3306，
账号密码是 `root/root`，与原生安装不同），用环境变量把数据源指过去即可：

```bash
docker compose -f docker-compose.local.yml up -d
CODEDOJO_DB_PORT=3307 CODEDOJO_DB_PASSWORD=root ./mvnw spring-boot:run
```

数据源环境变量：`CODEDOJO_DB_HOST`（默认 `localhost`）/ `CODEDOJO_DB_PORT`（默认 `3306`）/
`CODEDOJO_DB_NAME`（默认 `codedojo`）/ `CODEDOJO_DB_USERNAME`（默认 `root`）/
`CODEDOJO_DB_PASSWORD`（**默认空**）——由 `src/main/resources/application-local.yaml` 读出，
CI 的 backend job 也靠这几个变量对齐容器账号。

接口文档：<http://localhost:8080/doc.html>。

### 3. 起前端

```bash
pnpm dev              # Vite dev server，默认 http://localhost:5173
```

跨域不用配：`vite.config.ts` 里把 `/api` 前缀**代理**到了后端：

```ts
server: {
  proxy: {
    '/api': { target: 'http://localhost:8080', changeOrigin: true },
  },
}
```

所以前端代码里一律走相对路径：`src/api/client.ts` 的 `BASE_URL` 默认就是 `'/api'`，
只在需要时用 `VITE_API_BASE_URL` 覆盖——**前端代码里不要写死后端域名**。
dev 下由 Vite 转发，生产环境由网关/Nginx 转发。

---

## 目录结构

```
frontend/
├── index.html              # Vite 入口 HTML（lang="zh-CN"，挂载点 #root）
├── vite.config.ts          # Vite + Vitest 配置：/api 代理、jsdom、MSW setupFiles
├── postcss.config.js       # 仅 autoprefixer
├── .oxlintrc.json          # oxlint 配置（react / typescript / oxc，typeAware）
├── .prettierrc.json        # 格式化配置（单引号、分号、尾逗号、80 列、LF）
├── .prettierignore         # dist / node_modules / pnpm-lock.yaml / *.md
├── public/                 # 不经打包直接拷贝的静态资源（favicon.svg、icons.svg）
└── src/
    ├── main.tsx            # 应用入口：挂载 <App/>，按 reset → tokens → index 的顺序引入样式
    ├── App.tsx             # BrowserRouter + ToastProvider 外壳
    ├── router.tsx          # 全部路由 + 登录守卫（RequireAuth）+ 页面级 lazy/Suspense
    ├── index.css           # 全部组件样式（自定义语义类，非工具类）
    ├── api/                # 后端契约层：client 封装、wire 类型、运行时解码、按域拆的接口函数
    ├── components/         # 可复用展示/交互组件（NavBar、MonacoEditor、ResultPanel、Toast…）
    ├── hooks/              # 自定义 hooks：请求生命周期、判题轮询、拖拽调整、401 重定向
    ├── lib/                # 纯逻辑（无 React）：判定文案与谓词、结果视图构建、语言枚举
    ├── pages/              # 路由页面，一个文件一个页面
    ├── styles/             # 设计令牌 tokens.css + 最小重置 reset.css
    └── test/               # 测试基础设施：MSW server、setup、契约 fixture
        └── fixtures/       # 从真实后端抓包得到的 JSON 断言样本（见下文）
```

约定：`pages/` 只做「取数 + 编排」，可复用的 UI 下沉到 `components/`，
可复用的状态逻辑下沉到 `hooks/`，**不依赖 React 的纯函数一律放 `lib/`**（好测、好复用）。

---

## npm scripts

在 `frontend/` 下执行（或从仓库根目录 `pnpm -C frontend <script>`）。

| 命令 | 作用 |
| --- | --- |
| `pnpm dev` | 启动 Vite dev server（HMR），`/api` 代理到 `localhost:8080` |
| `pnpm build` | `tsc -b && vite build`：先全量类型检查，再产出 `dist/` |
| `pnpm typecheck` | `tsc -b`：只做类型检查，不产出文件（Project References 增量） |
| `pnpm lint` | `oxlint`：静态分析，**警告不失败** |
| `pnpm lint:ci` | `oxlint --deny-warnings`：把警告当错误，用于卡口；见「已知状态」 |
| `pnpm format` | `prettier --write .`：按 `.prettierrc.json` 就地重排 |
| `pnpm format:check` | `prettier --check .`：只检查不修改，CI 用；见「已知状态」 |
| `pnpm preview` | 本地静态预览 `dist/`（用于验证构建产物） |
| `pnpm test` | `vitest run`：跑一次全部单测/契约测试 |
| `pnpm test:watch` | `vitest`：watch 模式 |
| `pnpm test:coverage` | `vitest run --coverage`：带 v8 覆盖率报告，产物落在 `coverage/` |
| `pnpm e2e` | `node e2e/main-flow.mjs`：真实浏览器端到端（**可选，不进 CI**，需本机 Chrome + 在跑的后端） |

---

## 设计令牌与样式体系

样式分三层，**职责不能混**：

1. **`src/styles/tokens.css` —— 唯一真源。**
   只有 `:root { --bg / --panel / --border / --text / --muted / --brand / --run /
   --easy / --medium / --hard / --accepted / --wrong / --code / --code-bg }` 这些
   CSS 变量，没有选择器、没有具体组件样式。改主题色只改这一个文件。
   另有一组**按角色命名**的变量（`--surface-*` 表面层级、`--text-soft`/`--muted-*`
   文本层级、`--brand-hover`/`--brand-disabled`、`--star*`），它们是从 `index.css`
   里重复出现的写死色值收口来的，**值保持原样**（收口不改视觉，已用计算样式快照对比验证）。
   `index.css` 仍剩约 32 处一次性色值，它们需要一次真正的配色设计（把几十个近似色
   有意收敛成色阶），不是机械替换，见评估报告第六节。

2. **`src/styles/reset.css` —— 最小重置。**
   它是**主动替代 Tailwind preflight** 的那一层：逐条写下项目真正依赖的重置
   （border 默认、标题不继承字号、表单控件继承字体、`img/svg` 块级化、
   `table { border-collapse: collapse }`…）。
   有一处**有意的差异**：不重置 `ul/ol` 的 `list-style`——preflight 的
   `list-style: none` 会把题面 HTML（后端下发的 `content_html`）里的列表序号点抹掉，
   而 `index.css` 的 `.problem-html ul, ol` 明确写了 `padding-left`，说明本来就要序号点。
   去掉这条重置等于顺手修掉一个既有显示缺陷。

3. **`src/index.css` —— 组件样式。**
   只写自定义语义类（`.nav`、`.plist-page`、`.r-verdict`…），颜色一律引用
   `tokens.css` 的变量（`var(--brand)`），**不写死色值**。

`src/main.tsx` 的引入顺序是有意义的（先重置、再令牌、最后组件样式）：

```ts
import './styles/reset.css';
import './styles/tokens.css';
import './index.css';
```

---

## API / 契约层约定

前端对后端的**唯一**声明处是 `src/api/types.ts`，规则写在它的文件头注释里，核心三条：

1. 后端 DTO 变了，**先改 `types.ts`**，再改调用方——`tsc -b` 会把所有受影响的位置点出来；
2. 同一个后端实体只允许有一份前端类型
   （历史事故：`SubmissionVO` 被手抄成 `Submission` / `SubmissionSummary` / `GlobalSubmission`
   三份，可空性互相矛盾——排队中的提交 `verdict` 本来就是 `null`）；
3. `tsc` 只能约束「前端以为自己收到了什么」，约束不了「后端实际发了什么」，
   所以有控制流意义的字段由运行时代码校验。

### 运行时解码：`src/api/decode.ts`

策略是**两类字段区别对待**：

- **有控制流意义的字段强制执行、不符即抛 `ContractError`**：
  `status`（决定轮询是否停止）、`verdict`（决定着色与分支）、判别字段；
- **展示型字段尽力兼容**（`questionTitle` / `timeMs` 猜错最多少显示一行，
  不值得让整页失败）。

之所以要这层，是因为历史上真实踩过的坑：

- 前端 `Verdict` 联合类型漏了 `'OK'`，而后端单输入调试跑通时返回的正是 `"OK"`
  → 最常用的调试路径被渲染成**红色「OK」**；
- 平台侧失败与用户代码 Verdict 混在一个字段里，导致用户把题目/服务故障当成自己的代码错误。

`decode.ts` 里的 `isSubmissionDetail()` 还有一个易错点：判据是
`passedCount` / `totalCount` 是否非空，**不能**用 `results` 是否数组——
列表分支会显式 `setResults(List.of())`，也是数组。

### 契约测试：`src/api/contract.test.ts`

这组用例专门锁死「前端对后端返回的理解」，fixture 全部来自**真跑后端的抓包**，
不是手写的。因此后端字段一改、前端类型没跟上，测试立刻变红。

fixture 位于 `src/test/fixtures/*.json`，由仓库根目录的
`tools/capture-frontend-contract.sh` 重新生成：

```bash
# 1. 先把后端跑在 :8080（脚本会自己注册/登录一个 contract_probe 账号）
./mvnw spring-boot:run
# 2. 再抓一轮，直接覆盖 frontend/src/test/fixtures/*.json
./tools/capture-frontend-contract.sh
```

脚本路径：脚本本体在仓库根目录的 `tools/`；相对 `frontend/src/test/fixtures/` 是
`../../../../tools/capture-frontend-contract.sh`。

抓取内容覆盖：题库列表、题目详情、上下题、草稿、标签、统计、收藏、题单、语言模板、
单输入运行（成功 `OK` / 编译错误）、官方用例运行（成功 / 编译错误）、提交轮询到终态、
以及 401 / 404 的错误形状。

> fixture 是生成产物，用 `python3 -m json.tool` 写出（4 空格缩进），与 Prettier 的
> `tabWidth: 2` 不一致——详见文末「已知状态」。

---

## 测试

- **入口配置**：`vite.config.ts` 的 `test` 段（`environment: 'jsdom'`、`globals: true`、
  `setupFiles: ['./src/test/setup.ts']`）。
- **HTTP 拦截：`src/test/server.ts`。** 用 MSW 的 `setupServer()` 在 **`fetch` 这一层**
  拦截请求，而不是把 `src/api/*.ts` 整个 mock 掉。这样测试跑的是
  「HTTP + JSON + 状态码」的真实形状，前端对后端返回的**理解**才会被覆盖——
  老写法只断言「我拼出了什么 URL / body」，与实现同构，上面那些契约错位一个都抓不到。
  默认不注册任何 handler：任何没被显式 mock 的请求都会直接报错，
  避免测试静默打到真后端。
- **`src/test/setup.ts`**：注册 `@testing-library/jest-dom/vitest`，
  用 `beforeAll/afterEach/afterAll` 管好 MSW 生命周期；另外安装了一份内存版
  `localStorage`——Node 22+ 的实验性全局 `localStorage`（未传 `--localstorage-file` 时
  为 `undefined`）会遮蔽 jsdom 的实现，必须覆盖掉。
- **测试分层**：`api/*.test.ts`（契约 + 请求语义）、`hooks/*.test.ts`（轮询/请求生命周期）、
  `components/*.test.tsx`（渲染与交互）、`App.test.tsx`（路由级行为）。

---

## 代码风格与静态检查

- **格式化**：Prettier，配置见 `.prettierrc.json`（`semi`、`singleQuote`、
  `trailingComma: all`、`printWidth: 80`、`tabWidth: 2`、`arrowParens: always`、`endOfLine: lf`）。
  仓库根目录的 `.editorconfig` 与它保持一致，避免「编辑器格式化 → Prettier 又报错」的抖动。
- **静态分析**：oxlint，配置见 `.oxlintrc.json`。启用了
  `options.typeAware: true`（依赖 `oxlint-tsgolint`），因此 `typescript/*` 的类型感知规则
  （如 `no-floating-promises`）也会参与检查。当前保留的项目级规则：
  `react/rules-of-hooks`（error）、`react/only-export-components`（warn）。

---

## CI 与 Git 钩子

- **CI**：`.github/workflows/ci.yml`。
  `frontend` job（Node 20 + pnpm 9）跑 install → 格式检查 → lint → typecheck → test → build；
  `backend` job（Java 17 + temurin）起一个 MySQL service 容器后跑 `./mvnw -B -ntp verify`——
  后端那 9 个 `@SpringBootTest` 类真的需要数据库，没有 MySQL 时会红
  （实测 25 个 ApplicationContext 加载失败），所以不能降级成 `-DskipTests`。
- **pre-commit**：仓库自带 `.githooks/pre-commit`（纯 bash、不依赖 husky）。
  暂存区里只要没有 `frontend/` 下的文件就立刻放行；有则依次跑
  `pnpm -C frontend typecheck` / `lint` / `test`，任一失败即中止提交。
  启用方式：

  ```bash
  git config core.hooksPath .githooks
  ```

  临时绕过：`git commit --no-verify`。

---

## 已知状态

以下是当前仓库的真实状态，不是「以后可能会遇到的问题」：

1. **`pnpm format:check`、`pnpm lint:ci`、`pnpm typecheck`、`pnpm test`、`pnpm build`
   全部通过**，CI 里这五步都是强制卡口（`.github/workflows/ci.yml`，没有 `continue-on-error`）。
   fixture 是生成产物，`tools/capture-frontend-contract.sh` 已改为输出 2 空格缩进，
   与 `.prettierrc.json` 的 `tabWidth: 2` 一致。
2. **`react/set-state-in-effect` 在 `.oxlintrc.json` 里被显式关闭。**
   该规则来自 React Compiler 的建议，而 `hooks/useResource.ts` 与
   `hooks/useCodeWorkspace.ts` 采用「effect 内切到 loading / pending 态」的写法是
   刻意的：请求的开始与结束本来就是由 effect 拥有的外部状态同步。
   其余规则（含类型感知的 `typescript/no-floating-promises`、`no-base-to-string`）
   保持开启，所以关闭的只是这一条，不是整个规则集。
3. **代码编辑器已改为随包发布，不再依赖 CDN。**
   `@monaco-editor/react` 原本默认从 `cdn.jsdelivr.net/npm/monaco-editor@0.55.1`
   拉取内核（打开题目页发出 11 个外部请求）；实测阻断该域名后编辑器永久停在
   `Loading...`，`.monaco-host` 里连 textarea 都没有，而「运行 / 提交」照常渲染——
   内网 / 离线部署下无法写代码。现在 `src/lib/monaco.ts` 用 `loader.config({ monaco })`
   + 本地 `editor.worker` 指向随包发布的 `monaco-editor`，`pnpm e2e` 里有专门的
   「阻断一切外部请求」用例守住这条。
   代价：`dist` 从约 0.3 MB 涨到约 14 MB（Monaco 本体 + 各语言 worker）。
   Monaco 落在 `ProblemDetailPage` 的懒加载 chunk 里，只有打开题目时才下载。
   其中 `ts.worker`（6.6 MB）等语言服务 worker 本项目用不到，属于可继续优化项。
