/** 难度：1 简单 / 2 中等 / 3 困难 */
export type Difficulty = 1 | 2 | 3;

/** 做题状态：未做 / 尝试过 / 已解决 */
export type QuestionStatus = 'todo' | 'tried' | 'solved';

/** 判定结果 */
export type Verdict =
  | 'AC'
  | 'WA'
  | 'TLE'
  | 'CE'
  | 'RE'
  | 'MLE'
  | 'SYSTEM_ERROR'
  | 'NO_TEST_CASE'
  | 'CONVERT_BROKEN';

/** 提交轮询阶段 */
export type SubmissionPhase = 'queued' | 'running' | 'done';

export interface QuestionSummary {
  id: number;
  frontendId: string;
  slug: string;
  title: string;
  difficulty: Difficulty;
  frequency: number;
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

export interface Page<T> {
  records: T[];
  total: number;
  page: number;
  size: number;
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
  tags: string[];
  status: QuestionStatus;
  favorite: boolean;
  examples: Example[];
}

/** 运行单个官方示例用例的结果（mode=official） */
export interface RunCase {
  input: string;
  expected: string;
  actualOutput: string;
  verdict: Verdict;
}

export interface RunResult {
  verdict: Verdict;
  timeMs?: number;
  memory?: number;
  /** mode=single：单个自定义输入的 stdout */
  stdout?: string;
  stderr?: string;
  compileError?: string;
  /** mode=official：官方示例用例逐条结果 */
  cases?: RunCase[];
}

export interface FailedCase {
  judgeCaseId: number;
  input: string;
  expected: string;
  actualOutput: string;
  verdict: Verdict;
}

export interface Submission {
  id: number;
  status: SubmissionPhase;
  verdict: Verdict | null;
  passedCount: number;
  totalCount: number;
  timeMs?: number;
  memory?: number;
  compileError?: string;
  stderr?: string;
  failedCase?: FailedCase;
}

export interface SubmissionSummary {
  id: number;
  verdict: Verdict;
  timeMs: number;
  memory: number;
  createdAt: string;
}

export interface GlobalSubmission {
  id: number;
  questionId: number;
  slug: string;
  questionTitle: string;
  verdict: Verdict;
  timeMs: number;
  memory: number;
  createdAt: string;
}

export interface AuthUser {
  token: string;
  username?: string;
}

export interface TagItem {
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

export interface ProblemList {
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
