import { apiFetch } from './client';
import type {
  GlobalSubmission,
  RunResult,
  Submission,
  SubmissionSummary,
} from './types';

/** 运行：POST /api/questions/{slug}/run（body: code + input） */
export function runQuestion(
  slug: string,
  code: string,
  input: string,
): Promise<RunResult> {
  return apiFetch<RunResult>(`/questions/${encodeURIComponent(slug)}/run`, {
    method: 'POST',
    body: JSON.stringify({ code, input }),
  });
}

/** 提交：POST /api/questions/{slug}/submit（body: code）→ 返回提交 id */
export function submitQuestion(
  slug: string,
  code: string,
): Promise<{ id: number }> {
  return apiFetch<{ id: number }>(
    `/questions/${encodeURIComponent(slug)}/submit`,
    {
      method: 'POST',
      body: JSON.stringify({ code }),
    },
  );
}

/** 轮询提交结果：GET /api/submissions/{id} */
export function getSubmission(id: number): Promise<Submission> {
  return apiFetch<Submission>(`/submissions/${id}`);
}

/** 该题提交历史：GET /api/questions/{slug}/submissions */
export function listSubmissions(slug: string): Promise<SubmissionSummary[]> {
  return apiFetch<SubmissionSummary[]>(
    `/questions/${encodeURIComponent(slug)}/submissions`,
  );
}

/** 全局提交记录：GET /api/submissions（当前用户最近提交） */
export function listAllSubmissions(): Promise<GlobalSubmission[]> {
  return apiFetch<GlobalSubmission[]>('/submissions');
}
