/**
 * wire → 领域对象 的解码层（`api/decode.ts`）
 *
 * 存在的理由：`tsc` 只能保证「前端内部对类型的用法自洽」，保证不了
 * 「后端实际发的 JSON 符合前端声明」。历史上正是这个缺口造成了几个真实缺陷：
 *
 * - 前端 `Verdict` 联合类型缺 `'OK'`，而后端单输入运行跑通时返回 `"OK"`
 *   → 最常用的调试路径渲染成红色「OK」；
 * - 平台侧失败与用户代码 Verdict 混在一个字段里，导致用户把题目/服务故障当成自己的代码错误。
 *
 * 策略：**在有控制流意义的字段上强制校验、失败即抛**，其余展示型字段尽力兼容。
 *
 * 为什么要区分这两类：
 * - `status` 决定轮询是否停止。猜错的代价是永久轮询或过早停止；
 * - `verdict` 决定着色与分支。猜错的代价就是一个红色「OK」；
 * - `questionTitle` / `timeMs` 猜错了最多是少显示一行，不值得让整页失败。
 */

import {
  FAILURE_REASON_VALUES,
  QUESTION_STATUS_VALUES,
  RUN_VERDICT_VALUES,
  SUBMISSION_PHASES,
  VERDICT_VALUES,
  type DailyChallenge,
  type DailyHistoryItem,
  type Difficulty,
  type QuestionSummary,
  type RunCase,
  type FailureReason,
  type RunResult,
  type RunVerdict,
  type SubmissionPhase,
  type SubmissionResultVO,
  type SubmissionVO,
  type Verdict,
} from './types';

/** 响应能解析、但字段不符合契约 */
export class ContractError extends Error {
  readonly path: string;

  constructor(path: string, detail: string) {
    super(`后端契约不符：${path} ${detail}`);
    this.name = 'ContractError';
    this.path = path;
  }
}

function fail(path: string, detail: string): never {
  throw new ContractError(path, detail);
}

function isRecord(raw: unknown): raw is Record<string, unknown> {
  return typeof raw === 'object' && raw != null && !Array.isArray(raw);
}

function requireRecord(raw: unknown, path: string): Record<string, unknown> {
  if (!isRecord(raw)) fail(path, `应为对象，实际收到 ${describe(raw)}`);
  return raw;
}

function requireNumber(raw: unknown, path: string): number {
  if (typeof raw !== 'number' || !Number.isFinite(raw)) {
    fail(path, `应为数字，实际收到 ${describe(raw)}`);
  }
  return raw;
}

function optionalNumber(raw: unknown, path: string): number | null {
  if (raw == null) return null;
  if (typeof raw !== 'number' || !Number.isFinite(raw)) {
    fail(path, `应为数字或 null，实际收到 ${describe(raw)}`);
  }
  return raw;
}

function optionalString(raw: unknown): string | null {
  return typeof raw === 'string' ? raw : null;
}

function describe(raw: unknown): string {
  if (raw === null) return 'null';
  if (raw === undefined) return 'undefined';
  if (Array.isArray(raw)) return `数组(${raw.length})`;
  if (typeof raw === 'string') return `字符串 ${JSON.stringify(raw)}`;
  if (typeof raw === 'object') {
    try {
      return JSON.stringify(raw) ?? '对象';
    } catch {
      return '对象（无法序列化）';
    }
  }
  switch (typeof raw) {
    case 'number':
    case 'boolean':
    case 'bigint':
      return `${raw}`;
    default:
      return typeof raw;
  }
}

function oneOf<T extends string>(
  values: readonly T[],
  raw: unknown,
  path: string,
): T {
  if (typeof raw === 'string' && (values as readonly string[]).includes(raw)) {
    return raw as T;
  }
  fail(path, `应为 ${values.join(' | ')} 之一，实际收到 ${describe(raw)}`);
}

/**
 * 提交判定结果。
 * `null` 是合法值——排队中的提交 `verdict` 就是 `null`，这不代表契约损坏。
 */
export function decodeVerdict(raw: unknown, path = 'verdict'): Verdict | null {
  if (raw == null) return null;
  return oneOf(VERDICT_VALUES, raw, path);
}

export function decodeFailureReason(
  raw: unknown,
  path = 'failureReason',
): FailureReason | null {
  if (raw == null) return null;
  return oneOf(FAILURE_REASON_VALUES, raw, path);
}

function requireVerdict(raw: unknown, path: string): Verdict {
  const verdict = decodeVerdict(raw, path);
  if (verdict == null) fail(path, '不能为 null');
  return verdict;
}

/** 「运行」判定结果：比 `Verdict` 多一个 `'OK'`（详见 types.ts 说明） */
export function decodeRunVerdict(raw: unknown, path = 'verdict'): RunVerdict {
  return oneOf(RUN_VERDICT_VALUES, raw, path);
}

/** 提交生命周期状态 */
export function decodeStatus(raw: unknown, path = 'status'): SubmissionPhase {
  return oneOf(SUBMISSION_PHASES, raw, path);
}

export function decodeSubmissionResult(
  raw: unknown,
  path = 'result',
): SubmissionResultVO {
  const record = requireRecord(raw, path);
  return {
    judgeCaseId: requireNumber(record.judgeCaseId, `${path}.judgeCaseId`),
    // 展示型字段：它只决定徽章文案，不是判别式的输入。按 `optionalString` 解码，
    // 后端漏发或换了取值最多让徽章退化成「补充用例」，不会让整页提交详情解码失败。
    source: optionalString(record.source),
    input: optionalString(record.input) ?? null,
    expected: optionalString(record.expected) ?? null,
    verdict: requireVerdict(record.verdict, `${path}.verdict`),
    actualOutput: optionalString(record.actualOutput) ?? '',
    timeMs: optionalNumber(record.timeMs, `${path}.timeMs`),
  };
}

/**
 * 提交记录（列表接口与详情接口共用）。
 *
 * 列表接口不返回 `code` / `results` / `passedCount` / `totalCount` / `failedCase`，
 * 因此这些字段解码为 `null`，由 UI 自行判别「是否拿到了详情」。
 */
export function decodeSubmission(raw: unknown): SubmissionVO {
  const record = requireRecord(raw, 'submission');
  const results = Array.isArray(record.results)
    ? record.results.map((result, i) =>
        decodeSubmissionResult(result, `submission.results[${i}]`),
      )
    : null;
  const verdict = decodeVerdict(record.verdict, 'submission.verdict');
  const failureReason = decodeFailureReason(
    record.failureReason,
    'submission.failureReason',
  );
  const status = decodeStatus(record.status, 'submission.status');
  if (verdict != null && failureReason != null) {
    fail('submission', 'verdict 与 failureReason 不能同时存在');
  }
  if (status === 'done' && verdict == null && failureReason == null) {
    fail('submission', 'done 状态必须包含 verdict 或 failureReason');
  }
  return {
    id: requireNumber(record.id, 'submission.id'),
    questionId: requireNumber(record.questionId, 'submission.questionId'),
    slug: optionalString(record.slug),
    questionTitle: optionalString(record.questionTitle),
    verdict,
    failureReason,
    status,
    timeMs: optionalNumber(record.timeMs, 'submission.timeMs'),
    createdAt: optionalString(record.createdAt),
    code: optionalString(record.code),
    results,
    passedCount: optionalNumber(record.passedCount, 'submission.passedCount'),
    totalCount: optionalNumber(record.totalCount, 'submission.totalCount'),
    compileError: optionalString(record.compileError),
    failedCase: isRecord(record.failedCase)
      ? decodeSubmissionResult(record.failedCase, 'submission.failedCase')
      : null,
  };
}

function decodeRunCase(raw: unknown, path: string): RunCase {
  const record = requireRecord(raw, path);
  return {
    input: optionalString(record.input) ?? '',
    expected: optionalString(record.expected) ?? '',
    actualOutput: optionalString(record.actualOutput) ?? '',
    verdict: requireVerdict(record.verdict, `${path}.verdict`),
  };
}

export function decodeRunResult(raw: unknown): RunResult {
  const record = requireRecord(raw, 'runResult');
  const verdict =
    record.verdict == null
      ? null
      : decodeRunVerdict(record.verdict, 'runResult.verdict');
  const failureReason = decodeFailureReason(
    record.failureReason,
    'runResult.failureReason',
  );
  if ((verdict == null) === (failureReason == null)) {
    fail('runResult', 'verdict 与 failureReason 必须恰好有一个非空');
  }
  return {
    verdict,
    failureReason,
    stdout: optionalString(record.stdout),
    stderr: optionalString(record.stderr),
    timeMs: optionalNumber(record.timeMs, 'runResult.timeMs') ?? 0,
    cases: Array.isArray(record.cases)
      ? record.cases.map((c, i) => decodeRunCase(c, `runResult.cases[${i}]`))
      : [],
  };
}

/**
 * 提交详情判别。
 *
 * 判据是 `passedCount` / `totalCount`：后端**列表**分支既不 set 这两个字段，
 * 也不返回 `code` / `failedCase`；**详情**分支一定 set。
 *
 * 不能用 `results` 是否数组来判别——列表分支显式 `setResults(List.of())`，
 * 也是数组（空数组），按它判别会把每个列表项都误判成详情。
 */
export function isSubmissionDetail(s: SubmissionVO): s is SubmissionVO & {
  passedCount: number;
  totalCount: number;
  results: SubmissionResultVO[];
} {
  return s.passedCount != null && s.totalCount != null;
}

/**
 * 每日一题。
 *
 * `date` / `status` / `attemptsToday` 决定页面渲染分支（今天是否有题、按钮文案、
 * 「还没做」还是「做了没对」），属于控制流字段，缺失即抛——否则页面会安静地
 * 显示「今天还没做」，与「后端根本没返回今天的数据」无法区分。
 *
 * `recent` 是纯展示的历史列表：某一项缺字段退化成空串/0，但不让整页失败。
 */
export function decodeDailyChallenge(raw: unknown): DailyChallenge {
  const record = requireRecord(raw, 'daily');
  const question =
    record.question == null
      ? null
      : decodeQuestionSummary(record.question, 'daily.question');
  return {
    date: requireString(record.date, 'daily.date'),
    question,
    status: oneOf(QUESTION_STATUS_VALUES, record.status, 'daily.status'),
    solvedToday: record.solvedToday === true,
    attemptsToday: requireNumber(record.attemptsToday, 'daily.attemptsToday'),
    recent: Array.isArray(record.recent)
      ? record.recent.map((item, index) =>
          decodeDailyHistory(item, `daily.recent[${index}]`),
        )
      : [],
  };
}

function decodeQuestionSummary(raw: unknown, path: string): QuestionSummary {
  const record = requireRecord(raw, path);
  return {
    id: requireNumber(record.id, `${path}.id`),
    frontendId: optionalString(record.frontendId) ?? '',
    slug: requireString(record.slug, `${path}.slug`),
    title: requireString(record.title, `${path}.title`),
    difficulty: decodeDifficulty(record.difficulty, `${path}.difficulty`),
    frequency: optionalNumber(record.frequency, `${path}.frequency`) ?? 0,
    convertStatus: optionalString(record.convertStatus) ?? '',
    status: oneOf(QUESTION_STATUS_VALUES, record.status, `${path}.status`),
    favorite: record.favorite === true,
    tags: Array.isArray(record.tags)
      ? record.tags.filter((tag): tag is string => typeof tag === 'string')
      : [],
  };
}

function decodeDailyHistory(raw: unknown, path: string): DailyHistoryItem {
  const record = requireRecord(raw, path);
  return {
    date: requireString(record.date, `${path}.date`),
    slug: requireString(record.slug, `${path}.slug`),
    title: requireString(record.title, `${path}.title`),
    difficulty: decodeDifficulty(record.difficulty, `${path}.difficulty`),
    solved: record.solved === true,
    attempts: optionalNumber(record.attempts, `${path}.attempts`) ?? 0,
  };
}

function requireString(raw: unknown, path: string): string {
  if (typeof raw !== 'string' || raw.length === 0) {
    fail(path, `应为非空字符串，实际收到 ${describe(raw)}`);
  }
  return raw;
}

/**
 * 难度：数据库里 `question.difficulty` 允许为空，历史数据确实存在 null。
 * 空值不值得让整页失败，按「中等」渲染（与 `DifficultyBadge` 的兜底同一口径），
 * 但不编造 1/2/3 以外的值。
 */
function decodeDifficulty(raw: unknown, path: string): Difficulty {
  const value = optionalNumber(raw, path);
  return value === 1 || value === 2 || value === 3 ? value : 2;
}
