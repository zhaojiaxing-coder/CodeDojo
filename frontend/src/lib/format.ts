/** 展示层格式化：把后端原始值转成人能读的字符串 */

/** `2026-09-10T13:36:50` → `2026-09-10 13:36`；无法解析时原样返回 */
export function formatDateTime(value: string | null | undefined): string {
  if (!value) return '—';
  const m = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(value);
  return m ? `${m[1]} ${m[2]}` : value;
}

/** 耗时；后端没给（null）时不要显示成 "null ms" */
export function formatTimeMs(value: number | null | undefined): string | null {
  return value == null ? null : `${value} ms`;
}

/**
 * 内存；后端 `submission.memory` 列目前从不写入，恒为 null。
 * 与其显示 "null MB"，不如如实不显示。
 */
export function formatMemory(value: number | null | undefined): string | null {
  return value == null ? null : `${value} MB`;
}

/** 把若干可空片段拼成 `a · b · c`，自动丢掉空片段 */
export function joinMeta(
  parts: Array<string | null | undefined>,
  separator = ' · ',
): string {
  return parts.filter((p): p is string => Boolean(p)).join(separator);
}
