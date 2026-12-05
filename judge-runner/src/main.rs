//! CodeDojo 判题执行器 runner。
//!
//! 协议：stdin 读一行 JSON ExecutionRequest，stdout 写一行 JSON ExecutionResult。
//! 选择行协议而不是常驻 HTTP 服务，是为了让「一次执行 = 一次进程」与 Java
//! ProcessExecutor 的调用边界完全一致，Java 侧接入不需要改 JudgeEngine 的
//! 生命周期，也不需要处理连接池与僵尸请求。配置错误写 stderr 后以非 0 退出，
//! 以免把平台故障伪装成一条用户结果。

mod executor;
mod protocol;
mod workdir;

use std::io::{self, BufRead, Write};

use executor::{execute, Limits};
use protocol::{ExecutionRequest, ExecutionResult, PROCESS_START_FAILED};

fn main() {
    let limits = match Limits::from_env() {
        Ok(limits) => limits,
        Err(detail) => {
            eprintln!("runner 配置错误：{detail}");
            std::process::exit(2);
        }
    };

    let mut line = String::new();
    if let Err(error) = io::stdin().lock().read_line(&mut line) {
        eprintln!("读取请求失败：{error}");
        std::process::exit(2);
    }
    if line.trim().is_empty() {
        eprintln!("请求为空");
        std::process::exit(2);
    }

    let request: ExecutionRequest = match serde_json::from_str(line.trim()) {
        Ok(request) => request,
        Err(error) => {
            eprintln!("请求 JSON 解析失败：{error}");
            std::process::exit(2);
        }
    };

    let result: ExecutionResult = execute(&request, &limits);
    let output = match serde_json::to_string(&result) {
        Ok(output) => output,
        Err(error) => {
            eprintln!("响应序列化失败：{error}");
            std::process::exit(2);
        }
    };
    let mut stdout = io::stdout().lock();
    if let Err(error) = writeln!(stdout, "{output}") {
        eprintln!("写响应失败：{error}");
        std::process::exit(2);
    }
}
