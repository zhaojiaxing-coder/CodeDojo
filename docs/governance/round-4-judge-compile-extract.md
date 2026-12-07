# Round 4 · JudgeEngine 编译段克隆抽取

日期：2026-12-07 · 基线：main@bbbeceb · 结论：**高危面内 10 行克隆收敛为 compileWorkspace 单一实现，全量 verify 绿**

## 问题

`judge/engine/JudgeEngine` 的 doJudge（多用例判题）与 run（单输入运行）各自内联同一段：
建工作目录 → 写源码 → 编译 → ensureExecutionSucceeded → DLE/CE 判定（jscpd 10 行克隆）。
"编译阶段的语义"（超时上限、输出冻结 1MB、DLE 优先于 CE 的判定顺序、看门狗注释）
存在两份，改编译行为需要同步两处——这是 .surface-rules 高危面内的 Locality of Change 违例。

## 决策

- 抽取私有 `compileWorkspace(lang, code, workDir) → CompiledWorkspace(workDir, compileVerdict, compileStderr)`；
  `compileVerdict == null` 表示编译通过。
- 两个调用方保留各自的 try/finally（工作目录清理）与异常处理形态：
  doJudge 让 JudgeInfrastructureException 上抛、IOException 转「判题工作目录不可用」；
  run 把两者落成 RunReport.failure——异常语义逐分支保留。
- DLE 优先于 CE 的"为什么"注释随实现移动，不丢失。

## 行为等价性核对

- DLE/CE 路径的返回值（含 `List.of()` 用例列表、stderr、耗时 0）逐字段一致；
- IOException 抛出点（createDirectories/writeString）仍在调用方 try 块内（经 compileWorkspace
  声明抛出传播），catch/finally 行为不变；
- 编译通过后的运行阶段逻辑（case 循环、单输入运行）零改动。

## 验证

`CODEDOJO_DB_NAME=codedojo_test ./mvnw -B -ntp verify`：
JudgeEngineTest 11/11 · ArchitectureTest 10/10 · 总计 **Tests run: 172, Failures: 0** · BUILD SUCCESS（含打包）。
