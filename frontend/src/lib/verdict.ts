import type {
  FailureReason,
  RunVerdict,
  SubmissionPhase,
  Verdict,
} from '../api/types';

/**
 * 判定结果的展示与谓词。
 *
 * 这里必须同时处理两个不同的判定类型（详见 `api/types.ts`）：
 * - `Verdict`：提交/官方用例判题的判定（AC/WA/TLE/...）；
 * - `RunVerdict`：单输入调试运行多一个 `'OK'`。
 *
 * 历史 bug：只有一份 `VERDICT_LABEL` 且不含 `'OK'`，`isAccepted('OK')` 又是 `false`，
 * 于是「改测试输入再运行」——最常用的一条调试路径——被渲染成**红色「OK」**。
 */

export const VERDICT_LABEL: Record<Verdict, string> = {
  AC: '通过',
  WA: '解答错误',
  TLE: '超时',
  CE: '编译错误',
  RE: '运行错误',
  MLE: '内存超限',
  OLE: '输出超限',
  DLE: '磁盘超限',
};

export const FAILURE_REASON_LABEL: Record<FailureReason, string> = {
  SYSTEM_ERROR: '系统错误',
  NO_TEST_CASE: '暂无测试用例',
  CONVERT_BROKEN: '题目转换异常',
};

/**
 * 「运行」判定文案。
 *
 * `OK` 描述的是「程序跑通了」，不是「答案正确」——单输入调试没有期望输出可比对，
 * 所以文案刻意与 `AC` 的「通过」区分开，避免用户误以为答案被验证过。
 */
export const RUN_VERDICT_LABEL: Record<RunVerdict, string> = {
  OK: '运行成功',
  ...VERDICT_LABEL,
};

/** 提交/判题是否通过 */
export function isAccepted(v: Verdict): boolean {
  return v === 'AC';
}

/**
 * 「运行」是否算成功。
 *
 * 单输入调试的成功是 `OK`；official 模式逐用例比对通过才是 `AC`。
 * 两者都必须显示为成功色。
 */
export function isRunAccepted(v: RunVerdict): boolean {
  return v === 'AC' || v === 'OK';
}

/** 该判定表达的是平台/题目侧问题，而不是用户代码的问题 */
export function isPlatformFailure(
  v: FailureReason | null | undefined,
): v is FailureReason {
  return v != null;
}

/**
 * 判定色调 —— 让「谁的问题」在视觉上可区分。
 *
 * 原来的实现只有「AC 绿、其它一律红」，于是：
 * - 排队中（`verdict` 为 `null`）的提交被渲染成**红色**，看起来像失败；
 * - `SYSTEM_ERROR` / `NO_TEST_CASE` / `CONVERT_BROKEN` 是单独的 failureReason，
 *   不应和用户代码 Verdict 共用同一色彩分支。
 */
export type VerdictTone =
  /** 通过 */
  | 'ac'
  /** 用户代码没过（WA/TLE/CE/RE/MLE/OLE/DLE） */
  | 'wa'
  /** 平台 / 题目侧问题 */
  | 'sys'
  /** 还没有结果（排队中/判题中） */
  | 'pending';

export function verdictTone(
  verdict: Verdict | null | undefined,
  phase?: SubmissionPhase,
  failureReason?: FailureReason | null,
): VerdictTone {
  if (phase != null && phase !== 'done') return 'pending';
  if (failureReason != null) return 'sys';
  if (verdict == null) return 'pending';
  if (verdict === 'AC') return 'ac';
  return 'wa';
}

/** 提交判定文案 */
export function verdictLabel(
  v: Verdict | null | undefined,
  failureReason?: FailureReason | null,
): string {
  if (failureReason != null) return FAILURE_REASON_LABEL[failureReason];
  if (!v) return '判题中';
  return VERDICT_LABEL[v] ?? v;
}

export function failureReasonLabel(v: FailureReason): string {
  return FAILURE_REASON_LABEL[v];
}

/** 「运行」判定文案 */
export function runVerdictLabel(v: RunVerdict | null | undefined): string {
  if (!v) return '运行中';
  return RUN_VERDICT_LABEL[v] ?? v;
}

/**
 * 用例来源徽章的文案；`null` 表示「不打徽章」。
 *
 * 只有题目自带的官方示例不打徽章——它是用户在做题页就能看到的材料，不需要再标一次。
 * 其余来源（AI 补充、人工审核）都打：用户有权知道这条用例不是题目自带的示例。
 *
 * 不认识的来源退化成通用的「补充用例」而不是不打徽章：前者说的是「它不是示例」（为真），
 * 后者会被读成「它是示例」（可能为假）。
 */
export function caseSourceBadge(source: string | null): string | null {
  if (source == null || source === 'official') return null;
  if (source === 'ai') return 'AI 补充用例';
  return '补充用例';
}
