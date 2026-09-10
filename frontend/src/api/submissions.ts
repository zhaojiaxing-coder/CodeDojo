import { apiFetch } from './client';
import { decodeRunResult, decodeSubmission } from './decode';
import type { RunResult, SubmissionVO } from './types';

export type RunMode = 'official' | 'single';

export interface RunPayload {
  code: string;
  input?: string;
  language?: string;
  mode?: RunMode;
}

/**
 * 运行：POST /api/questions/{slug}/run（body: {code, input?, language?, mode?}）
 *
 * 后端对 AC 返回字符串 `"OK"`（单输入调试没有期望输出可比对），见 `types.ts` 的 `RunVerdict`。
 */
export function runQuestion(
  slug: string,
  payload: RunPayload,
  signal?: AbortSignal,
): Promise<RunResult> {
  return apiFetch<unknown>(`/questions/${encodeURIComponent(slug)}/run`, {
    method: 'POST',
    body: JSON.stringify(payload),
    signal,
    // 编译上限 10s + 运行上限 5s，30s 足够且能兜住挂死
    timeoutMs: 30_000,
  }).then(decodeRunResult);
}

/** 提交：POST /api/questions/{slug}/submit（body: {code, language?}）→ 返回提交 id */
export function submitQuestion(
  slug: string,
  code: string,
  language?: string,
  signal?: AbortSignal,
): Promise<number> {
  return apiFetch<number>(`/questions/${encodeURIComponent(slug)}/submit`, {
    method: 'POST',
    body: JSON.stringify({ code, language }),
    signal,
    timeoutMs: 30_000,
  });
}

/** 轮询提交结果：GET /api/submissions/{id} */
export function getSubmission(
  id: number,
  signal?: AbortSignal,
): Promise<SubmissionVO> {
  return apiFetch<unknown>(`/submissions/${id}`, { signal }).then(
    decodeSubmission,
  );
}

/** 该题提交历史：GET /api/questions/{slug}/submissions */
export function listSubmissions(
  slug: string,
  signal?: AbortSignal,
): Promise<SubmissionVO[]> {
  return apiFetch<unknown[]>(
    `/questions/${encodeURIComponent(slug)}/submissions`,
    { signal },
  ).then((list) => (list ?? []).map(decodeSubmission));
}

/** 全局提交记录：GET /api/submissions（当前用户最近提交） */
export function listAllSubmissions(
  signal?: AbortSignal,
): Promise<SubmissionVO[]> {
  return apiFetch<unknown[]>('/submissions', { signal }).then((list) =>
    (list ?? []).map(decodeSubmission),
  );
}
