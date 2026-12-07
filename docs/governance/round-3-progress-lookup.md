# Round 3 · 做题状态读取口径归一

日期：2026-12-07 · 基线：main@b837896 · 结论：**3 处同语义实现收敛为 UserProgressLookup 单一权威，172 用例全绿**

## 问题

"按用户读做题状态（缺省 TODO）"这一语义存在 3 张面孔：

| 位置 | 形态 | 与规范实现的差异 |
|---|---|---|
| browse/QuestionSummaryAssembler.statusByQuestion（私有） | 批量 map | 空列表会生成 `IN ()`（调用方恰好挡住了，属侥幸不炸） |
| progress/QuestionCollectionServiceImpl.statusByQuestion（私有） | 批量 map | 同上逻辑的复制粘贴变体（jscpd 11 行克隆） |
| browse/QuestionSummaryAssembler.statusOf | 单题 | 同语义的单行版，TODO 兜底规则第二份 |

改动状态兜底规则（如把 TODO 换成别的缺省）需要同步 3 处——Locality of Change 违例。

## 决策（方案对比见 TASKS.md T3）

新建 `question/support/UserProgressLookup`（@Service）：
- `statusByQuestion(List<Long>, Long)` 与 `statusOf(Long, Long)`，后者委托前者；
- 采用 progress 版的空列表短路（更安全），统一 `(first, ignored) -> first` 键冲突语义；
- 类注释明确写路径（submission/result/JudgeResultWriter）与聚合口径（progress/StatsServiceImpl）
  语义不同、不许合并进来，防止 support 变垃圾抽屉。

三个消费点全部改走 lookup，两份私有实现删除：
- QuestionSummaryAssembler：statusOf 变一行委托；statusByQuestion 私有方法删除；
  userQuestionProgressMapper 依赖随之移除（构造器从 4 参变 4 参，类型换掉）；
- QuestionCollectionServiceImpl：私有方法删除，调用点改 `userProgressLookup.statusByQuestion`；
  mapper 依赖保留（86 行另有语义不同的查询）；构造器加 lookup 参数；
  测试 2 处手工构造同步传入 `new UserProgressLookup(statusMapper)`（mock mapper 穿透真实 lookup，桩仍生效）。

## 为什么放 support 而不是 progress 特性

progress→browse 已存在（FavoriteServiceImpl 复用 QuestionSummaryAssembler），
browse→progress 会成环——且新守卫（Round 2 切片无环规则）会当场拦下。
support 是既有守卫明确允许依赖共享 mapper/实体的低层位，且与 QuestionLookupService
（slug 存在性查询）同模式。彻底的"progress 全权拥有 + 窄端口"方案需先解除
assembler 跨特性复用，属更大重构，记录为后续候选而非本轮强推。

## 验证

- `./mvnw -B -ntp test-compile` 编译过；
- 全量 `CODEDOJO_DB_NAME=codedojo_test ./mvnw -B -ntp test`：**Tests run: 172, Failures: 0**；
- ArchitectureTest 10 条含于其中全绿（lookup 在 support 依赖根 mapper/实体，合规）。

## 行为差异声明

- browse 批量路径：调用方已先挡空列表，短路逻辑不改变任何既有路径结果；
- 详情页单题状态：`selectOne` 变为 `IN (单 id)` 查询，结果等价；
- 未登录语义不变（空 map / TODO）。
