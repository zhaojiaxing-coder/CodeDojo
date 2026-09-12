import type {
  FailureReason,
  RunCase,
  RunResult,
  RunVerdict,
  SubmissionResultVO,
  SubmissionVO,
  Verdict,
} from '../api/types';
import { failureReasonLabel } from './verdict';

/**
 * 结果视图模型（wire → view 的唯一转换处）。
 *
 * 解决的历史问题：结果面板原来是一袋**全可选字段**，靠「字段在不在」当判别式：
 * `cases` 是不是数组决定走 official 还是 single 分支，而 official 恒有 `cases`（可能是空数组），
 * 于是 CE 时既走 CE 分支（需要 `compileError`，而 run 接口从来不返回该字段）
 * 又关掉 stderr 区块（因为 `cases` 存在）——用户只看到一句没有信息量的红色「编译错误」。
 *
 * 现在用**判别联合**：`kind` 一确定，该模式下必然有什么、必然没有什么就由类型固定下来，
 * 编译器会挡住「在 single 模式里读 cases」这类错误。
 */
export type ResultView =
  | {
      kind: 'run-single';
      verdict: RunVerdict;
      timeMs: number;
      input: string;
      output: string;
      stderr: string;
      /** 编译错误文本（后端把它放在 `stderr` 里） */
      compileError: string | null;
    }
  | {
      kind: 'run-official';
      verdict: Verdict;
      timeMs: number;
      cases: RunCase[];
      compileError: string | null;
    }
  | {
      kind: 'submit';
      verdict: Verdict;
      timeMs: number | null;
      passedCount: number;
      totalCount: number;
      failedCase: SubmissionResultVO | null;
      results: SubmissionResultVO[];
      stderr: string | null;
      compileError: string | null;
    }
  /** 平台侧失败：与「用户代码没过」必须分开，否则用户会朝错误方向优化代码 */
  | { kind: 'platform-error'; message: string };

/**
 * 「运行」结果 → 视图模型。
 *
 * `mode` 由调用方传入而不是从响应里猜：后端 `RunResult` 没有 mode 字段，
 * 只有「cases 是否为空」可以反推，而那是不可靠的判别式（official 也可能产生空 cases）。
 */
export function buildRunResultView(
  result: RunResult,
  mode: 'single' | 'official',
  ctx: { input: string },
): ResultView {
  if (result.failureReason != null) {
    return {
      kind: 'platform-error',
      message: failureReasonMessage(result.failureReason, result.stderr),
    };
  }
  if (result.verdict == null) {
    return { kind: 'platform-error', message: '运行结果缺少判定' };
  }
  if (mode === 'single') {
    return {
      kind: 'run-single',
      verdict: result.verdict,
      timeMs: result.timeMs,
      input: ctx.input,
      output: result.stdout ?? '',
      stderr: result.stderr ?? '',
      compileError: result.verdict === 'CE' ? result.stderr : null,
    };
  }
  if (result.verdict === 'OK') {
    return {
      kind: 'platform-error',
      message: 'official 模式收到了无效的运行判定 OK',
    };
  }
  return {
    kind: 'run-official',
    verdict: result.verdict,
    timeMs: result.timeMs,
    cases: result.cases,
    compileError: result.verdict === 'CE' ? result.stderr : null,
  };
}

function failureReasonMessage(
  reason: FailureReason,
  detail: string | null,
): string {
  const label = failureReasonLabel(reason);
  return detail ? `${label}：${detail}` : label;
}

/** 提交结果 → 视图模型；非终态（仍在排队/判题）返回 `null` */
export function buildSubmitResultView(s: SubmissionVO): ResultView | null {
  if (s.status !== 'done') return null;
  if (s.failureReason != null) {
    return {
      kind: 'platform-error',
      message: failureReasonMessage(s.failureReason, null),
    };
  }
  if (s.verdict == null) {
    return { kind: 'platform-error', message: '提交结果缺少判定' };
  }
  return {
    kind: 'submit',
    verdict: s.verdict,
    timeMs: s.timeMs,
    passedCount: s.passedCount ?? 0,
    totalCount: s.totalCount ?? 0,
    failedCase: s.failedCase ?? null,
    results: s.results ?? [],
    stderr: null,
    compileError: s.compileError ?? null,
  };
}
