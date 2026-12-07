# Round 1 · ArchUnit 守卫变异审计报告

日期：2026-12-07 · 基线：main@68908e5 · 结论：**6 条规则全部有效，未发现假绿**

## 为什么做

ArchitectureTest 的 6 条规则从未证明过"违规真的会被抓到"。绿灯只能证明当前代码合规，不能证明守卫本身有效——规则写错（包匹配漏掉目标、断言写反）同样全绿。本次按"植入假违规 → 必须翻红"的变异测试纪律逐条验证。

## 方法

在 `src/main/java` 各目标包植入 6 个最小假违规类（ArchUnit 以 `ImportOption.DoNotIncludeTests` 只扫主代码），一次性触发全部规则；随后删除植入物验证回绿。全程仅跑 `./mvnw -B -ntp test -Dtest=ArchitectureTest`（纯字节码分析，不需要数据库）。

## 植入物与实测结果

| 规则 | 植入物（包.类） | 植入方式 | 实测 |
|---|---|---|---|
| dto_packages_use_request_or_vo_suffix | browse.model.dto.Fake | 类名无 Request/VO 后缀 | ✅ 翻红（1 violation） |
| api_does_not_access_mappers | browse.api.FakeApiUsesMapper | 构造器+字段持有 QuestionMapper | ✅ 翻红（2 violations） |
| models_do_not_depend_on_application_or_api | browse.model.dto.FakeModelUsesApplicationVO | record 字段引用 QuestionBrowseService（类名带 VO 后缀，隔离规则 1） | ✅ 翻红（3 violations） |
| judge_core_does_not_depend_on_business_features | judge.engine.FakeJudgeUsesBrowse | 方法签名引用 browse.model.dto.QuestionSummaryVO | ✅ 翻红（2 violations） |
| question_support_stays_a_lower_level_package | question.support.FakeSupportUsesProgress | 方法返回 progress.model.entity.QuestionCollection | ✅ 翻红（1 violation） |
| judgecase_does_not_depend_on_sibling_features | judgecase.domain.FakeJudgecaseUsesProgress | record 字段引用 progress.model.entity.QuestionCollection | ✅ 翻红（3 violations） |

汇总行：`Tests run: 6, Failures: 6, Errors: 0`——6 条规则各自独立报告了且仅报告了对应植入物。

## 还原验证

`git clean` 式删除 6 个植入物后重跑：`Tests run: 6, Failures: 0, Errors: 0`，BUILD SUCCESS。

## 已知覆盖缺口（转入 Round 2）

本次审计只证明"已有规则能抓到已有类型的违规"，不证明"违规类型全被覆盖"。当前缺：

1. 特性切片间**无环**规则（现仅 judgecase 单向列举，browse↔progress 理论双向无守卫）；
2. `common..` 独立性（公共层依赖业务包无守卫）；
3. config/ 对业务的依赖范围（现仅靠约定：只允许依赖 question.support 常量）。

见 `TASKS.md` T2。
