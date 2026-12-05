//! 判题工作目录占用采样 —— 对应 Java `ProcessExecutor.Occupancy` + `inspectWorkDir`。
//!
//! 目的不是精确记账，而是拦住「用户代码在编译/运行阶段写爆判题机磁盘」：
//! 总量按字节与条目数双上限，任一超限即终止。

use std::fs;
use std::path::Path;

/// 采样命中哪一种上限。保留种类是为了原样带出「为什么超限」，与 Java 的
/// `AtomicReference<String>` 同义，只是把原因编码进类型而不是字符串。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LimitHit {
    Bytes,
    Entries,
}

/// 遍历目录树累加占用。不跟随符号链接：`symlink_metadata` 取链接自身属性，
/// 所以 `ln -s / f` 不会把宿主根目录算进判题占用（与 Java walkFileTree 默认行为一致）。
pub fn inspect(root: &Path, max_bytes: u64, max_entries: u64) -> Option<LimitHit> {
    // 用显式栈而非递归：用户代码可以构造深层目录，递归有爆栈风险。
    let mut pending = vec![root.to_path_buf()];
    let mut bytes: u64 = 0;
    let mut entries: u64 = 0;

    while let Some(path) = pending.pop() {
        let metadata = match fs::symlink_metadata(&path) {
            Ok(metadata) => metadata,
            // 单个条目读不了（权限不足、刚被删）就跳过继续数别的，
            // 但仍计一个条目 —— 对应 Java visitFileFailed。
            Err(_) => {
                entries += 1;
                if entries > max_entries {
                    return Some(LimitHit::Entries);
                }
                continue;
            }
        };

        entries += 1;
        if metadata.is_dir() {
            if let Ok(children) = fs::read_dir(&path) {
                for child in children.flatten() {
                    pending.push(child.path());
                }
            }
        } else {
            bytes += metadata.len();
        }

        // 与 Java `Occupancy.next()` 顺序一致：先看字节再看条目，超限即停。
        if bytes > max_bytes {
            return Some(LimitHit::Bytes);
        }
        if entries > max_entries {
            return Some(LimitHit::Entries);
        }
    }
    None
}

pub fn limit_notice(hit: LimitHit, max_bytes: u64, max_entries: u64) -> String {
    let detail = match hit {
        LimitHit::Bytes => format!("判题工作目录写入超过上限 {}", human_bytes(max_bytes)),
        LimitHit::Entries => format!("判题工作目录文件数超过上限 {} 个", max_entries),
    };
    format!("{}，执行已终止", detail)
}

pub fn human_bytes(bytes: u64) -> String {
    if bytes % (1024 * 1024) == 0 {
        format!("{} MiB", bytes / (1024 * 1024))
    } else if bytes % 1024 == 0 {
        format!("{} KiB", bytes / 1024)
    } else {
        format!("{} B", bytes)
    }
}

/// 上限只准收紧：放宽会直接变成「单个提交能吃掉多少判题机磁盘」。
pub fn require_within(key: &str, value: u64, ceiling: u64) -> Result<u64, String> {
    if value == 0 || value > ceiling {
        Err(format!(
            "{key} 必须在 (0, {ceiling}] 内，实际 {value}（判题沙箱的执行限制只准收紧，不准放宽）"
        ))
    } else {
        Ok(value)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn human_bytes_matches_java_format() {
        assert_eq!(human_bytes(512 * 1024 * 1024), "512 MiB");
        assert_eq!(human_bytes(64 * 1024), "64 KiB");
        assert_eq!(human_bytes(1234), "1234 B");
    }

    #[test]
    fn limit_only_allows_tightening() {
        assert!(require_within("judge.work-dir-max-bytes", 0, 512 * 1024 * 1024).is_err());
        assert!(require_within("judge.work-dir-max-bytes", 512 * 1024 * 1024 + 1, 512 * 1024 * 1024).is_err());
        assert_eq!(
            require_within("judge.work-dir-max-bytes", 1024, 512 * 1024 * 1024).unwrap(),
            1024
        );
    }
}
