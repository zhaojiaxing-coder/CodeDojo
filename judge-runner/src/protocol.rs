//! 与 Java `judge.model.ExecutionRequest` / `ExecutionResult` 一一对应的线协议。
//!
//! 字段用 camelCase 序列化，与 Java bean 的属性名完全一致：Java 侧 Jackson
//! 可以直接 readValue/writeValueAsString，不需要任何字段映射表。

use serde::{Deserialize, Serialize};

/// 对应 `ExecutionFailureReason` 的三个枚举值；用字符串而非 Rust enum，
/// 让线协议与 Java `enum.name()` 直接对齐，避免两套枚举定义漂移。
pub const PROCESS_START_FAILED: &str = "PROCESS_START_FAILED";
pub const PROCESS_IO_FAILED: &str = "PROCESS_IO_FAILED";
pub const PROCESS_WAIT_FAILED: &str = "PROCESS_WAIT_FAILED";

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExecutionRequest {
    pub work_dir: String,
    pub command: Vec<String>,
    #[serde(default)]
    pub stdin: String,
    pub timeout_ms: u64,
    pub max_output_bytes: u64,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ExecutionResult {
    pub exit_code: i32,
    pub timed_out: bool,
    pub stdout: String,
    pub stderr: String,
    pub output_truncated: bool,
    pub failure_reason: Option<String>,
    /// 判题工作目录总占用超限，进程被看门狗终止。
    pub disk_limit_exceeded: bool,
}

impl ExecutionResult {
    /// 对应 Java `ExecutionResult.infrastructureFailure(reason, detail)`：
    /// exitCode=-1、stdout 为空、detail 进 stderr，不携带磁盘超限标记。
    pub fn infrastructure_failure(reason: &str, detail: &str) -> Self {
        Self {
            exit_code: -1,
            timed_out: false,
            stdout: String::new(),
            stderr: if detail.is_empty() {
                String::new()
            } else {
                detail.to_string()
            },
            output_truncated: false,
            failure_reason: Some(reason.to_string()),
            disk_limit_exceeded: false,
        }
    }

    pub fn is_infrastructure_failure(&self) -> bool {
        self.failure_reason.is_some()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn request_uses_java_bean_field_names() {
        let json = r#"{"workDir":"/tmp/j","command":["python3","main.py"],"stdin":"1 2","timeoutMs":2000,"maxOutputBytes":10485760}"#;
        let request: ExecutionRequest = serde_json::from_str(json).unwrap();
        assert_eq!(request.work_dir, "/tmp/j");
        assert_eq!(request.command, ["python3", "main.py"]);
        assert_eq!(request.stdin, "1 2");
        assert_eq!(request.timeout_ms, 2000);
        assert_eq!(request.max_output_bytes, 10485760);
    }

    #[test]
    fn result_serializes_to_java_bean_field_names() {
        let result = ExecutionResult {
            exit_code: 0,
            timed_out: false,
            stdout: "ok".to_string(),
            stderr: String::new(),
            output_truncated: false,
            failure_reason: None,
            disk_limit_exceeded: false,
        };
        let json = serde_json::to_value(&result).unwrap();
        assert_eq!(json["exitCode"], 0);
        assert_eq!(json["timedOut"], false);
        assert_eq!(json["failureReason"], serde_json::Value::Null);
        assert!(json.get("failure_reason").is_none());
    }

    #[test]
    fn infrastructure_failure_keeps_detail_in_stderr() {
        let result = ExecutionResult::infrastructure_failure(PROCESS_START_FAILED, "命令不存在");
        assert_eq!(result.exit_code, -1);
        assert_eq!(result.stderr, "命令不存在");
        assert!(result.is_infrastructure_failure());
    }
}
