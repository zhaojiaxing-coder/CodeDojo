//! 判题执行内核 —— 与 Java `ProcessExecutor` 语义等价的 Rust 实现。
//!
//! 这里跑的是用户提交的任意代码，改动这个文件的约束与改 `judge/**` 相同：
//! 出错不是 bug 是漏洞。每一处与 Java 不同的地方都写了「为什么」。

use std::fs;
use std::io::{Read, Write};
use std::os::unix::fs::PermissionsExt;
use std::os::unix::process::CommandExt;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{channel, Receiver, RecvTimeoutError};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

use crate::protocol::{
    ExecutionRequest, ExecutionResult, PROCESS_IO_FAILED, PROCESS_START_FAILED, PROCESS_WAIT_FAILED,
};
use crate::workdir::{inspect, limit_notice, require_within};

pub const MAX_SINGLE_FILE_BYTES: u64 = 64 * 1024 * 1024;
pub const MAX_WORK_DIR_BYTES: u64 = 512 * 1024 * 1024;
pub const MAX_WORK_DIR_ENTRIES: u64 = 50_000;
const WATCHDOG_INTERVAL_MS: u64 = 250;
const DRAIN_WAIT_SECONDS: u64 = 2;

#[derive(Debug, Clone)]
pub struct Limits {
    pub max_work_dir_bytes: u64,
    pub max_work_dir_entries: u64,
}

impl Limits {
    /// 从环境变量读取，只准收紧不准放宽；与 Java `@Value` 的默认值对齐。
    pub fn from_env() -> Result<Self, String> {
        Ok(Self {
            max_work_dir_bytes: require_within(
                "judge.work-dir-max-bytes",
                env_u64("CODEDOJO_WORK_DIR_MAX_BYTES", MAX_WORK_DIR_BYTES)?,
                MAX_WORK_DIR_BYTES,
            )?,
            max_work_dir_entries: require_within(
                "judge.work-dir-max-entries",
                env_u64("CODEDOJO_WORK_DIR_MAX_ENTRIES", MAX_WORK_DIR_ENTRIES)?,
                MAX_WORK_DIR_ENTRIES,
            )?,
        })
    }
}

fn env_u64(key: &str, default: u64) -> Result<u64, String> {
    match std::env::var(key) {
        Ok(raw) => raw
            .parse::<u64>()
            .map_err(|error| format!("{key} 不是合法无符号整数：{error}")),
        Err(std::env::VarError::NotPresent) => Ok(default),
        Err(std::env::VarError::NotUnicode(_)) => Err(format!("{key} 不是合法 UTF-8")),
    }
}

#[derive(Debug)]
struct Drain {
    text: String,
    truncated: bool,
    error: Option<String>,
}

/// 按字节流读取并在上限处立即停止。不能按行读：一段不换行的超大输出会先
/// 把整行读进内存（撑爆 runner），截断时还会丢掉已经收到的全部内容。
fn drain<R: Read + Send + 'static>(mut reader: R, max: u64) -> Receiver<Drain> {
    let (sender, receiver) = channel();
    thread::spawn(move || {
        let mut buffer: Vec<u8> = Vec::new();
        let mut chunk = [0u8; 8192];
        let mut truncated = false;
        let mut error = None;
        loop {
            match reader.read(&mut chunk) {
                Ok(0) => break,
                Ok(count) => {
                    let remaining = max.saturating_sub(buffer.len() as u64);
                    if remaining == 0 {
                        truncated = true;
                        break;
                    }
                    let keep = std::cmp::min(count as u64, remaining) as usize;
                    buffer.extend_from_slice(&chunk[..keep]);
                    if keep < count {
                        truncated = true;
                        break;
                    }
                }
                Err(cause) => {
                    error = Some(cause.to_string());
                    break;
                }
            }
        }
        let _ = sender.send(Drain {
            text: String::from_utf8_lossy(&buffer).into_owned(),
            truncated,
            error,
        });
    });
    receiver
}

fn collect(receiver: Receiver<Drain>, label: &str) -> Result<Drain, String> {
    match receiver.recv_timeout(Duration::from_secs(DRAIN_WAIT_SECONDS)) {
        Ok(drain) => Ok(drain),
        Err(RecvTimeoutError::Timeout) => Err(format!("{label} 读取超时")),
        Err(RecvTimeoutError::Disconnected) => Err(format!("{label} 读取线程异常退出")),
    }
}

/// 负 pid = 整个进程组。进程已退出时 kill 返回 ESRCH，忽略即可。
fn kill_process_group(process_group_id: u32) {
    unsafe {
        libc::kill(-(process_group_id as i32), libc::SIGKILL);
    }
}

fn is_runnable(path: &Path) -> bool {
    match fs::metadata(path) {
        Ok(metadata) => metadata.is_file() && metadata.permissions().mode() & 0o111 != 0,
        Err(_) => false,
    }
}

/// 命令首段能否找到并执行。找不到必须在 spawn 之前按「启动失败」返回，
/// 不能让 127 混进用户程序的退出码空间（用户程序自己 exit 127 是合法的）。
fn unresolvable_command(command: &[String], work_dir: &Path, path: &str) -> Option<String> {
    let binary = command.first().map(String::as_str).unwrap_or("");
    if binary.trim().is_empty() {
        return Some(String::new());
    }
    if binary.contains('/') {
        let candidate = Path::new(binary);
        let candidate = if candidate.is_absolute() {
            candidate.to_path_buf()
        } else {
            work_dir.join(candidate)
        };
        return if is_runnable(&candidate) {
            None
        } else {
            Some(binary.to_string())
        };
    }
    for directory in path.split(':') {
        if directory.is_empty() {
            continue;
        }
        if is_runnable(&Path::new(directory).join(binary)) {
            return None;
        }
    }
    Some(binary.to_string())
}

/// 用 sh 包一层 ulimit 再 exec：`-t` CPU 秒只当兜底，真正的墙钟超时在主线程。
fn limited_command(command: &[String], timeout_ms: u64) -> Vec<String> {
    let cpu_seconds = (timeout_ms + 999) / 1000 + 5;
    let file_blocks = MAX_SINGLE_FILE_BYTES / 1024;
    let script = format!("ulimit -t {}; ulimit -f {}; exec \"$@\"", cpu_seconds, file_blocks);
    let mut wrapped = Vec::with_capacity(command.len() + 4);
    wrapped.push("/bin/sh".to_string());
    wrapped.push("-c".to_string());
    wrapped.push(script);
    wrapped.push("codedojo-judge".to_string()); // $0，仅用于 sh 的报错前缀
    wrapped.extend_from_slice(command);
    wrapped
}

pub fn execute(request: &ExecutionRequest, limits: &Limits) -> ExecutionResult {
    let work_dir = PathBuf::from(&request.work_dir);
    let path = std::env::var("PATH").unwrap_or_else(|_| "/usr/bin:/bin".to_string());

    if let Some(unresolvable) = unresolvable_command(&request.command, &work_dir, &path) {
        return ExecutionResult::infrastructure_failure(
            PROCESS_START_FAILED,
            &format!("命令不存在或不可执行：{unresolvable}"),
        );
    }

    let wrapped = limited_command(&request.command, request.timeout_ms);
    let mut child = match Command::new(&wrapped[0])
        .args(&wrapped[1..])
        .current_dir(&work_dir)
        // 环境必须清空，否则 `env` 一条就把数据库口令和 JWT 密钥交出去。
        // 只留 PATH（工具链定位）与 HOME（指向判题目录，避免编译缓存跨提交共享）。
        .env_clear()
        .env("PATH", &path)
        .env("HOME", &request.work_dir)
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        // 独立进程组：退出后 kill(-pgid) 一次回收整棵树。
        // 相对 Java 的 descendants() 快照，fork 后瞬间退出的中间进程不会被漏掉。
        .process_group(0)
        .spawn()
    {
        Ok(child) => child,
        Err(cause) => {
            return ExecutionResult::infrastructure_failure(PROCESS_START_FAILED, &cause.to_string());
        }
    };

    let process_group_id = child.id();

    // 与 Java 的一处有意差异：先挂 drain 再写 stdin。Java 先阻塞写 stdin，
    // 子进程「先大量输出再读输入」时管道两头互等；这里避免该死锁，输出语义不变。
    let stdout_receiver = child.stdout.take().map(|out| drain(out, request.max_output_bytes));
    let stderr_receiver = child.stderr.take().map(|err| drain(err, request.max_output_bytes));

    let stdin_receiver = child.stdin.take().map(|mut stdin| {
        let payload = request.stdin.as_bytes().to_vec();
        let (sender, receiver) = channel::<Option<String>>();
        thread::spawn(move || {
            let failure = stdin.write_all(&payload).err().map(|cause| cause.to_string());
            let _ = sender.send(failure);
        });
        receiver
    });

    let disk_limit: Arc<Mutex<Option<String>>> = Arc::new(Mutex::new(None));
    let stop = Arc::new(AtomicBool::new(false));
    let watchdog = {
        let disk_limit = Arc::clone(&disk_limit);
        let stop = Arc::clone(&stop);
        let root = work_dir.clone();
        let limits = limits.clone();
        thread::spawn(move || loop {
            if stop.load(Ordering::Relaxed) {
                break;
            }
            thread::sleep(Duration::from_millis(WATCHDOG_INTERVAL_MS));
            if stop.load(Ordering::Relaxed) {
                break;
            }
            // 编译阶段同样管着：go build 的 GOCACHE 落在 HOME=判题目录。
            if let Some(hit) = inspect(&root, limits.max_work_dir_bytes, limits.max_work_dir_entries) {
                let notice = limit_notice(hit, limits.max_work_dir_bytes, limits.max_work_dir_entries);
                let mut slot = disk_limit.lock().unwrap();
                if slot.is_none() {
                    *slot = Some(notice);
                }
                drop(slot);
                kill_process_group(process_group_id);
                break;
            }
        })
    };

    let deadline = Instant::now() + Duration::from_millis(request.timeout_ms);
    let mut timed_out = false;
    let mut exit_code = -1;
    let mut wait_error = None;
    loop {
        match child.try_wait() {
            Ok(Some(status)) => {
                exit_code = status.code().unwrap_or(-1);
                break;
            }
            Ok(None) => {
                if Instant::now() >= deadline {
                    timed_out = true;
                    break;
                }
                thread::sleep(Duration::from_millis(10));
            }
            Err(cause) => {
                wait_error = Some(cause.to_string());
                break;
            }
        }
    }

    // 无条件回收，不能只在超时时做：`sleep 8 & echo done` 这类后台写法很常见，
    // 后台进程攥着管道写端会让 drain 永远读不到 EOF，把 AC 判成平台故障。
    kill_process_group(process_group_id);

    // 收尾再同步采一次：250ms 定时采样会漏掉「快速写爆再退出」（实测 Java
    // 程序 214ms 就能写完 4MiB），进程退出后目录一定被检查过。
    {
        let mut slot = disk_limit.lock().unwrap();
        if slot.is_none() {
            if let Some(hit) = inspect(&work_dir, limits.max_work_dir_bytes, limits.max_work_dir_entries) {
                *slot = Some(limit_notice(hit, limits.max_work_dir_bytes, limits.max_work_dir_entries));
            }
        }
    }

    stop.store(true, Ordering::Relaxed);
    let _ = watchdog.join();

    let stdout = stdout_receiver.map(|receiver| collect(receiver, "stdout"));
    let stderr = stderr_receiver.map(|receiver| collect(receiver, "stderr"));
    let stdin_error = stdin_receiver.and_then(|receiver| receiver.recv().ok().flatten());

    // 磁盘超限优先于通用 IO 错误返回：被 SIGKILL 后管道异常关闭是结果不是原因，
    // 否则一次资源滥用会被当成平台故障重投。timedOut 字段原样保留，让上层 TLE 优先。
    let notice = disk_limit.lock().unwrap().clone();
    if let Some(notice) = notice {
        let stdout_text = stdout
            .as_ref()
            .and_then(|result| result.as_ref().ok())
            .map(|drain| drain.text.clone())
            .unwrap_or_default();
        let truncated = stdout
            .as_ref()
            .and_then(|result| result.as_ref().ok())
            .map(|drain| drain.truncated)
            .unwrap_or(false)
            || stderr
                .as_ref()
                .and_then(|result| result.as_ref().ok())
                .map(|drain| drain.truncated)
                .unwrap_or(false);
        let stderr_text = match &stderr {
            Some(Ok(drain)) if !drain.text.trim().is_empty() => format!("{}\n{}", notice, drain.text),
            _ => notice,
        };
        return ExecutionResult {
            exit_code: -1,
            timed_out,
            stdout: stdout_text,
            stderr: stderr_text,
            output_truncated: truncated,
            failure_reason: None,
            disk_limit_exceeded: true,
        };
    }

    let io_error = stdin_error
        .or_else(|| stdout.as_ref().and_then(|result| result.as_ref().err().cloned()))
        .or_else(|| stderr.as_ref().and_then(|result| result.as_ref().err().cloned()))
        .or_else(|| {
            stdout
                .as_ref()
                .and_then(|result| result.as_ref().ok())
                .and_then(|drain| drain.error.clone())
        })
        .or_else(|| {
            stderr
                .as_ref()
                .and_then(|result| result.as_ref().ok())
                .and_then(|drain| drain.error.clone())
        });
    if let Some(detail) = io_error {
        return ExecutionResult::infrastructure_failure(PROCESS_IO_FAILED, &detail);
    }
    if let Some(detail) = wait_error {
        return ExecutionResult::infrastructure_failure(PROCESS_WAIT_FAILED, &detail);
    }

    let stdout = stdout
        .and_then(|result| result.ok())
        .unwrap_or(Drain { text: String::new(), truncated: false, error: None });
    let stderr = stderr
        .and_then(|result| result.ok())
        .unwrap_or(Drain { text: String::new(), truncated: false, error: None });
    ExecutionResult {
        exit_code: if timed_out { -1 } else { exit_code },
        timed_out,
        stdout: stdout.text,
        stderr: stderr.text,
        output_truncated: stdout.truncated || stderr.truncated,
        failure_reason: None,
        disk_limit_exceeded: false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn limited_command_uses_ceil_plus_grace() {
        let wrapped = limited_command(&["python3".to_string(), "main.py".to_string()], 2000);
        assert_eq!(wrapped[0], "/bin/sh");
        assert_eq!(wrapped[1], "-c");
        assert_eq!(wrapped[2], "ulimit -t 7; ulimit -f 65536; exec \"$@\"");
        assert_eq!(wrapped[3], "codedojo-judge");
        assert_eq!(&wrapped[4..], &["python3", "main.py"]);
    }

    #[test]
    fn empty_command_is_unresolvable() {
        let work_dir = Path::new("/tmp");
        assert_eq!(unresolvable_command(&[], work_dir, "/usr/bin:/bin"), Some(String::new()));
    }

    #[test]
    fn relative_path_command_resolves_against_work_dir() {
        let work_dir = std::env::temp_dir();
        assert!(unresolvable_command(&["./definitely-missing".to_string()], &work_dir, "/usr/bin:/bin").is_some());
    }
}
