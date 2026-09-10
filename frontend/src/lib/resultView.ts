import type {
  RunCase,
  RunResult,
  RunVerdict,
  SubmissionResultVO,
  SubmissionVO,
  Verdict,
} from '../api/types';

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
  return {
    kind: 'run-official',
    // official 模式的判定来自后端 Verdict 枚举，正常情况下不会出现 'OK'（'OK' 只属于
    // 单输入调试）。真出现了说明契约变了：不静默当成通过，落到「系统错误」并留下痕迹。
    verdict: officialVerdict(result.verdict),
    timeMs: result.timeMs,
    cases: result.cases,
    compileError: result.verdict === 'CE' ? result.stderr : null,
  };
}

function officialVerdict(verdict: RunVerdict): Verdict {
  if (verdict === 'OK') {
    console.warn(
      'official 模式收到了单输入调试专用判定 "OK"，后端 RunResult 契约可能已变更',
    );
    return 'SYSTEM_ERROR';
  }
  return verdict;
}

/** 提交结果 → 视图模型；非终态（仍在排队/判题）返回 `null` */
export function buildSubmitResultView(s: SubmissionVO): ResultView | null {
  if (s.status !== 'done' && s.verdict == null) return null;
  return {
    kind: 'submit',
    // 终态提交的 verdict 一定存在；后端若给不出结果，按平台故障展示而不是假装判题中
    verdict: s.verdict ?? 'SYSTEM_ERROR',
    timeMs: s.timeMs,
    passedCount: s.passedCount ?? 0,
    totalCount: s.totalCount ?? 0,
    failedCase: s.failedCase ?? null,
    results: s.results ?? [],
    stderr: null,
    compileError: s.compileError ?? null,
  };
}
