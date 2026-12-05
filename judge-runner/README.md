# codedojo-judge-runner

CodeDojo 判题执行内核的独立实现。与 Java `ProcessExecutor` **语义等价**，但以独立二进制交付，通过一行 JSON 协议与 Java 侧解耦。

## 为什么是独立 runner，而不是就地替换 Java

- Java `judge/**` 是 `.surface-rules` 标记的高危面，改动需要单独一轮 full verify 与变异测试；独立目录不影响现有测试与契约守卫。
- runner 只在判题发生时启动，冷启动开销对「编译 + 运行」的判题链路可忽略；换来的是 release 二进制零 JVM 依赖、更小的内存占用。
- 语义边界仍然一样：**没有容器 / namespace / seccomp / cgroup / 网络隔离**。BUG-001 的边界不变——只在本机自用，不得公网暴露。

## 协议

stdin 写一行 JSON `ExecutionRequest`，stdout 读一行 JSON `ExecutionResult`。字段名与 Java bean 完全一致（Jackson 可直接反序列化）。

请求：

```json
{"workDir":"/tmp/codedojo/uuid","command":["javac","Main.java"],"stdin":"","timeoutMs":10000,"maxOutputBytes":1048576}
```

响应：

```json
{"exitCode":0,"timedOut":false,"stdout":"...","stderr":"","outputTruncated":false,"failureReason":null,"diskLimitExceeded":false}
```

`failureReason` 取 `PROCESS_START_FAILED` / `PROCESS_IO_FAILED` / `PROCESS_WAIT_FAILED` 或 `null`，与 Java `ExecutionFailureReason` 同名。

配置错误或请求非法时：stderr 写原因，进程以非 0 退出，不输出 JSON 行。Java 侧必须把「读不到一行」判为 `PROCESS_START_FAILED`，不能当成用户结果。

## 构建

```bash
cargo build --release     # 产物 target/release/codedojo-judge-runner
cargo test                # runner 自身单元测试
```

运行由 Java 侧拉起，二进制路径通过 `judge.runner-path` 配置。可选收紧的环境变量（只准收紧，超出上限启动即失败）：

| 变量 | 默认 | 上限 |
|---|---|---|
| `CODEDOJO_WORK_DIR_MAX_BYTES` | 536870912 | 536870912 |
| `CODEDOJO_WORK_DIR_MAX_ENTRIES` | 50000 | 50000 |

## 与 Java ProcessExecutor 语义对照

| 语义 | Java | Rust | 状态 |
|---|---|---|---|
| 命令可执行性预检 | `unresolvableCommand` → `PROCESS_START_FAILED` | 同名函数，相对路径按 workDir 解析 | 代码等价，未实测 |
| ulimit 包装 | `ulimit -t ceil(ms/1000)+5; ulimit -f 65536; exec "$@"` | 同 | 代码等价，未实测 |
| 环境清空 | 只留 PATH 与 HOME=workDir | 同 | 代码等价，未实测 |
| stdin 写入 | try-with-resources 关闭 | 独立线程写完后关闭 | 等价，顺序调整见下 |
| 输出截断 | 按字节、8192 chunk、`new String(bytes, UTF_8)` | 按字节、8192 chunk、`from_utf8_lossy` | 等价（非法字节均替换） |
| 墙钟超时 | `waitFor(timeoutMs)` | `try_wait` 轮询 + 10ms 间隔 | 判定等价，精度差 ≤10ms |
| 超时退出码 | -1 | -1 | 代码等价 |
| 后代回收 | `descendants().destroyForcibly()` + 自身 | `process_group(0)` + `kill(-pgid)` | 更强，见下 |
| 工作目录看门狗 | 250ms 采样 + 退出后同步采样 | 同 | 代码等价，未实测 |
| 目录大小口径 | 不跟随符号链接、字节与条目双上限 | `symlink_metadata`、双上限 | 代码等价，未实测 |
| DLE 优先于 IO 失败 | 是 | 是 | 代码等价 |
| TLE 优先于 DLE（上层 classify） | 是 | timedOut 字段原样保留 | 代码等价 |

三处有意与 Java 不同，均已写进代码注释：

1. **drain 先于 stdin 写入**。Java 先阻塞写 stdin 再挂 drain，子进程「先大量输出再读输入」会造成管道两头互等；Rust 侧避免该死锁，输出内容语义不变。
2. **进程组 kill 替代 descendants 快照**。Java `ProcessHandle.descendants()` 取的是瞬时快照，fork 后立刻退出的中间进程会漏掉；`process_group(0)` 后 `kill(-pgid, SIGKILL)` 覆盖整组。
3. **轮询 try_wait**。std 无 `waitFor(timeout)`，用 10ms 轮询；判定结果与 Java 一致，超时点可能晚 ≤10ms。

## 未验证项（重要）

本轮按你的要求**没有在本地编译、运行或测试**。因此上述「代码等价」仅是逐条对照源码的结论，不是实测结论。切换前至少需要：

1. `cargo test` 全绿；
2. 用同一批用例跑 Java `ProcessExecutor` 与 Rust runner 的 A/B：正常 AC、CE、RE、TLE、OLE、DLE（大文件快速写爆）、后台进程逃逸、输出不换行超大、命令不存在、空输入；
3. 变异验证：故意把 `ulimit -f` 改大、把进程组 kill 改成只 kill 主进程、把截断改按行读，确认 A/B 或守卫能翻红；
4. 只有这些做完，才把 java-adapter 里的示例拷进 `src/main/java` 并跑 `./mvnw -B -ntp verify`。
