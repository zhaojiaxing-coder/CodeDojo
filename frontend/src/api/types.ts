/**
 * 后端 wire 契约 —— 前端对后端 JSON 的**唯一**声明处。
 *
 * 每个类型都标注了对应的 Java DTO，改动规则：
 *
 * 1. 后端 DTO 变了，**先改这里**，再改调用方（`tsc -b` 会点出所有受影响的位置）；
 * 2. 同一个后端实体只允许有一份前端类型。历史问题：后端 `SubmissionVO`（列表/详情共用）
 *    曾被手抄成三份（`Submission` / `SubmissionSummary` / `GlobalSubmission`），
 *    可空性互相矛盾——排队中的提交 `verdict` 就是 `null`，而当时有两份声明说它非空；
 * 3. `tsc` 只能约束「前端以为自己收到什么」，约束不了「后端实际发了什么」。
 *    因此有控制流意义的字段（`status` / `verdict` / 判别字段）由 `./decode.ts` 做运行时校验，
 *    并由 `src/api/contract.test.ts` 用真实抓包 fixture 锁住。
 *
 * | 前端类型          | 后端                                                         |
 * | ----------------- | ------------------------------------------------------------ |
 * | `Page<T>`         | `com.codedojo.common.model.PageResult<T>`                     |
 * | `QuestionSummary` | `question.browse.model.dto.QuestionSummaryVO`                |
 * | `QuestionDetail`  | `question.browse.model.dto.QuestionDetailVO`                  |
 * | `RunResult`       | `question.submission.model.dto.RunResultVO`                   |
 * | `RunCase`         | `question.submission.model.dto.RunCaseVO`                     |
 * | `SubmissionVO`    | `question.submission.model.dto.SubmissionVO`                  |
 * | `SubmissionResultVO` | `question.submission.model.dto.SubmissionResultVO`          |
 */

/** 难度：1 简单 / 2 中等 / 3 困难 */
export type Difficulty = 1 | 2 | 3;

/** 做题状态：未做 / 尝试过 / 已解决 */
export type QuestionStatus = 'todo' | 'tried' | 'solved';

/**
 * 提交判定结果 —— 与后端 `com.codedojo.question.model.enums.Verdict` **逐项一一对应**。
 *
 * 后端枚举是这个联合类型的唯一真源：后端 `Verdict` 增删一项，这里必须同步，
 * 否则 UI 的判定分支（`lib/verdict.ts`）会漏项。
 */
export type Verdict = 'AC' | 'WA' | 'TLE' | 'CE' | 'RE' | 'MLE' | 'OLE' | 'DLE';

/** 平台侧没有产出用户代码判定的原因；与 Verdict 互斥。 */
export type FailureReason = 'NO_TEST_CASE' | 'CONVERT_BROKEN' | 'SYSTEM_ERROR';

/**
 * 「运行」判定结果。
 *
 * 与 `Verdict` 的区别在后端 `RunCodeService.run`：单输入调试模式跑通时
 * 返回的是字符串 `"OK"` 而不是 `"AC"`——因为单输入调试没有期望输出可比对，
 * 只能说明「跑通了」，语义上不是「答案正确」。
 *
 * 历史 bug：这里曾漏掉 `'OK'`，导致「改测试输入再运行」这条最常用的调试路径
 * 被渲染成**红色「OK」**。两个概念必须分开建模。
 */
export type RunVerdict = 'OK' | Verdict;

/** 运行时校验用：`Verdict` 的全部取值（顺序与后端枚举一致） */
export const VERDICT_VALUES = [
  'AC',
  'WA',
  'TLE',
  'CE',
  'RE',
  'MLE',
  'OLE',
  'DLE',
] as const satisfies readonly Verdict[];

export const FAILURE_REASON_VALUES = [
  'NO_TEST_CASE',
  'CONVERT_BROKEN',
  'SYSTEM_ERROR',
] as const satisfies readonly FailureReason[];

/** 运行时校验用：`RunVerdict` 的全部取值 */
export const RUN_VERDICT_VALUES = [
  'OK',
  ...VERDICT_VALUES,
] as const satisfies readonly RunVerdict[];

/** 提交生命周期 + 平台故障：与后端 `model.enums.SubmissionStatus` 一致 */
export type SubmissionPhase =
  | 'queued'
  | 'running'
  | 'done'
  /** 后端不可达 / 响应无法解析时前端自造的终态，用来把「平台故障」和「用户结果」分开 */
  | 'unavailable';

/** 运行时校验用：后端真正会发的 `status` 取值（不含前端自造的 unavailable） */
export const SUBMISSION_PHASES = [
  'queued',
  'running',
  'done',
] as const satisfies readonly SubmissionPhase[];

/** 分页返回体 */
export interface Page<T> {
  records: T[];
  total: number;
  page: number;
  size: number;
}

export interface QuestionSummary {
  id: number;
  frontendId: string;
  slug: string;
  title: string;
  difficulty: Difficulty;
  frequency: number;
  /** 题面转换校验状态；不等于 `ok` 时后端拒绝判题 */
  convertStatus: string;
  status: QuestionStatus;
  favorite: boolean;
  tags: string[];
}

export interface FavoriteSummary {
  id: number;
  questionId: number;
  frontendId?: string;
  slug: string;
  title: string;
  difficulty: Difficulty;
  frequency: number;
  status: QuestionStatus;
  favorite: boolean;
  tags: string[];
}

export interface Example {
  input: string;
  output: string;
  explanation?: string;
}

export interface QuestionDetail {
  id: number;
  frontendId: string;
  slug: string;
  title: string;
  contentHtml: string;
  difficulty: Difficulty;
  frequency: number;
  inputFormat: string;
  outputFormat: string;
  mainTemplate: string;
  /** 题面转换校验状态；不等于 `CONVERT_OK` 时后端拒绝判题 */
  convertStatus: string;
  tags: string[];
  status: QuestionStatus;
  favorite: boolean;
  examples: Example[];
}

/** `mode=official` 运行：单条官方示例用例的结果 */
export interface RunCase {
  input: string;
  expected: string;
  actualOutput: string;
  verdict: Verdict;
}

/**
 * 「运行」接口返回体。
 *
 * 后端将平台侧失败放在 `failureReason`，编译错误文本仍在 `stderr` 中；
 * 两者都不再伪装成用户代码的 Verdict。
 */
export interface RunResult {
  verdict: RunVerdict | null;
  /** 平台侧未完成运行时的原因；与 verdict 互斥 */
  failureReason: FailureReason | null;
  /** 单输入调试模式的 stdout */
  stdout: string | null;
  /** 编译错误 / System.err 调试输出都在这里 */
  stderr: string | null;
  timeMs: number;
  /** 官方用例模式的逐用例结果；单输入模式为空数组 */
  cases: RunCase[];
}

/** 单条用例的判题明细（既用于 `results[]`，也用于 `failedCase`） */
export interface SubmissionResultVO {
  judgeCaseId: number;
  /**
   * 用例来源，对应后端 `CaseSource`（`official` / `ai` / `manual`）。
   *
   * 只用来决定「要不要打一枚来源徽章」——非官方用例的内容照常下发，界面上不作隐藏。
   * 声明成 `string` 而不是联合类型是刻意的：后端将来新增来源值时，宁可退化成一句
   * 通用的「补充用例」徽章，也不要因为一个展示字段让整个提交详情解码失败。
   */
  source: string | null;
  /**
   * `null` = 这条明细指向的用例已被删除（来源与内容都查不到了）；
   * `''` = 这条用例的输入本来就是空。两者不能塌缩成一个值。
   */
  input: string | null;
  expected: string | null;
  verdict: Verdict;
  actualOutput: string;
  timeMs: number | null;
}

/**
 * 提交记录（列表接口与详情接口**共用同一个后端 VO**）。
 *
 * 这解释了为什么大部分字段是可空的：列表接口不返回 `code` / `results` /
 * `passedCount` / `totalCount` / `failedCase`，排队中的提交 `verdict` 为 `null`。
 * 用 `isSubmissionDetail()` 判别是否拿到了详情字段。
 */
export interface SubmissionVO {
  id: number;
  questionId: number;
  slug: string | null;
  questionTitle: string | null;
  /** 排队中/判题中为 null */
  verdict: Verdict | null;
  /** 平台侧没有产出判定时填写；与 verdict 互斥 */
  failureReason: FailureReason | null;
  status: SubmissionPhase;
  timeMs: number | null;
  createdAt: string | null;
  /** 仅详情接口返回 */
  code?: string | null;
  /** 仅详情接口返回；列表接口恒为空数组 */
  results?: SubmissionResultVO[] | null;
  /** 仅详情接口返回 */
  passedCount?: number | null;
  /** 仅详情接口返回 */
  totalCount?: number | null;
  compileError?: string | null;
  /** 仅详情接口返回：首个非 AC 用例 */
  failedCase?: SubmissionResultVO | null;
}

export interface AuthUser {
  token: string;
  username?: string;
  role?: string;
}

/** 管理端候选用例（后端 JudgeCaseController.pendingCases） */
export interface AdminCaseVO {
  id: number;
  slug: string;
  questionTitle: string;
  inputText: string;
  expectedOutput: string;
  source: string;
  confidence: string;
  enabled: number;
}

/** 重审结果（后端 ReAuditVO），字段与 wire 名一一对应 */
export interface ReAuditVO {
  dryRun: boolean;
  convertOk: boolean;
  currentConvertStatus: string;
  projectedConvertStatus: string;
  convertReason: string;
  anchoredReferences: number;
  consensusCount: number;
  suspectCount: number;
  casesToDisable: number;
  casesToEnable: number;
  expectedOutputRewrites: number;
  changes: Array<{
    caseId: number;
    fromEnabled: number | null;
    toEnabled: number;
    fromConfidence: string | null;
    toConfidence: string;
    toExpectedOutput: string;
    reason: string;
  }>;
  blockedReasons: string[];
}

export interface TagItem {
  id: number;
  name: string;
  slug: string;
  count?: number;
}

export interface DailyCount {
  date: string;
  count: number;
}

export interface Stats {
  totalQuestions: number;
  solved: number;
  tried: number;
  todo: number;
  totalSubmissions: number;
  /** 难度(int) → 已解决数量 */
  solvedByDifficulty: Record<string, number>;
  recent14Days: DailyCount[];
  streak: number;
}

export interface QuestionCollection {
  id: number;
  name: string;
  description?: string;
  targetDays?: number;
  createdAt: string;
  total: number;
  solved: number;
  daysElapsed: number;
  daysRemaining: number;
  donePct: number;
}

export interface ListItem {
  questionId: number;
  slug: string;
  title: string;
  difficulty: Difficulty;
  status: QuestionStatus;
}

/** 运行时校验用：`QuestionStatus` 的全部取值（顺序与后端枚举一致） */
export const QUESTION_STATUS_VALUES = [
  'todo',
  'tried',
  'solved',
] as const satisfies readonly QuestionStatus[];

/** 每日一题的历史条目，对应后端 `DailyHistoryItemVO` */
export interface DailyHistoryItem {
  /** yyyy-MM-dd */
  date: string;
  slug: string;
  title: string;
  difficulty: Difficulty;
  /** 当天在该题上是否有通过的提交 */
  solved: boolean;
  /** 当天的提交次数（含未通过） */
  attempts: number;
}

/** 每日一题，对应后端 `DailyChallengeVO` */
export interface DailyChallenge {
  /** yyyy-MM-dd，按应用时区切日 */
  date: string;
  /** 题库里没有可判题时为 null，页面按空态处理 */
  question: QuestionSummary | null;
  /** 该题的整体状态，不是「今天」的状态 */
  status: QuestionStatus;
  solvedToday: boolean;
  attemptsToday: number;
  /** 最近若干天（含今天），按日期升序 */
  recent: DailyHistoryItem[];
}

/** 题解摘要，对应后端 `SolutionSummaryVO` */
export interface SolutionSummary {
  id: number;
  questionId: number;
  questionSlug: string | null;
  questionTitle: string | null;
  title: string;
  language: string | null;
  likeCount: number;
  liked: boolean;
  /** false = 还没通过这道题，后端不下发正文 */
  unlocked: boolean;
  authorId: number;
  /** 作者已注销时为 null */
  authorName: string | null;
  createdAt: string;
  updatedAt: string;
}

/** 题解详情，对应后端 `SolutionVO` */
export interface SolutionDetail extends SolutionSummary {
  content: string;
  code: string | null;
}

/** 题解区入口状态，对应后端 `SolutionStateVO` */
export interface SolutionState {
  canWrite: boolean;
  unlocked: boolean;
  questionTitle: string;
  mine: SolutionSummary | null;
}

/** 发布/编辑题解的请求体 */
export interface SolutionSaveRequest {
  title: string;
  content: string;
  language: string | null;
  code: string | null;
}
