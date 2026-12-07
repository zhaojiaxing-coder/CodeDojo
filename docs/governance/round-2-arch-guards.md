# Round 2 · 依赖守卫补强与特性切片环治理

日期：2026-12-07 · 基线：main@951425b · 结论：**新增 4 条守卫（全部变异验证），归一实体位置消灭 2 个真实存量环**

## 新增守卫（ArchitectureTest 6 → 10 条）

| 规则 | 内容 | 变异验证 |
|---|---|---|
| question_feature_slices_are_free_of_cycles | `slices().matching("com.codedojo.question.(*)..")`——特性切片间禁止成环 | ✅ daily↔progress 互指植入 → 翻红 |
| common_stands_above_all_business_packages | common 不得依赖 auth/config/judge/question/security | ✅ common 内植入 import browse → 翻红 |
| security_stays_below_features | security 只允许依赖 common，不得摸业务特性 | ✅ security 内植入 import browse → 翻红 |
| config_may_only_touch_question_support | config 对 question 只允许引用 support 常量（CacheConfig 读 QuestionCacheNames 的既有事实） | ✅ config 内植入 import browse → 翻红 |

植入验证：`Tests run: 10, Failures: 4`（原 6 条规则未被 5 个植入物误伤）；删除植入物后 `10/10` 回绿。

## 治理过程：无环规则立即抓到真实存量环

规则落地后首跑即翻红，暴露两个先前 grep 依赖矩阵漏掉的间接环：

1. `browse → judgecase → mapper → progress → browse`
2. `judgecase → mapper → submission → judgecase`（及经 support 的变体）

**根因不是特性服务真的互相依赖，而是实体放置不归一**：13 个实体中 11 个在共享根
`question/model/entity/`，但 `QuestionCollection(Item)` stray 在 `progress/model/entity/`、
`Submission(Result)` stray 在 `submission/model/entity/`——共享根的 Mapper 通过
`BaseMapper<实体>` 泛型签名把 mapper 切片指回特性切片，环是类型级伪环。

**修法（选总复杂度最低、且不放宽守卫）**：把 4 个 stray 实体迁到共享根，与 11 个既有实体归一。
涉及 23 个文件的包声明/导入行整行替换（main 13 + test 10），无逻辑改动。
验证：`ArchitectureTest 10/10 绿` + 全量后端 `Tests run: 172, Failures: 0`（168 旧 + 4 新架构规则）。

## 修复后特性依赖 DAG（最终形态，由无环规则机械锁定）

```
browse → judgecase
daily  → browse, judgecase, submission
progress → browse, submission
submission → judgecase
solution → （特性级零依赖）
```

共享根（mapper/model/support/enums）不回指任何特性：support 由既有规则 5 守护，
mapper 仅依赖根实体（实测 14 个 mapper 的 import 全部为根实体），model/enums 为纯数据。

## 备选方案与否决理由

- **按 `(*).application..` 二级切片**：会把 api/application 拆成独立 slice，引入特性内部
  （api↔application）误报敏感度；且放过"mapper 泛型指回特性"这类伪环背后的真实问题（实体归属不清）。否决。
- **放宽新规则容忍 mapper→feature 边**：违反"禁止放宽守护迁就违规"（AGENTS.md 硬约束 12）。
  伪环背后是实体放置的规范偏离，修放置才是治本。否决。
- **实体留在特性内 + 禁 judgecase→SubmissionMapper**：实体归属二义（submission 拥有行、
  judgecase 也读写判题结果），13 个实体两种放法本身就是熵。否决。
