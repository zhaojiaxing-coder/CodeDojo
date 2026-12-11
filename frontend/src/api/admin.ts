import { apiFetch } from './client';
import type { AdminCaseVO, Page, ReAuditVO } from './types';

/** 管理端待审核用例：GET /api/admin/judge-cases?page=&size= */
export function listPendingCases(
  signal?: AbortSignal,
  page = 1,
  size = 100,
): Promise<Page<AdminCaseVO>> {
  return apiFetch<Page<AdminCaseVO>>(
    `/admin/judge-cases?page=${page}&size=${size}`,
    { signal },
  );
}

/** 审核通过：POST /api/judge-cases/{id}/approve */
export async function approveCase(id: number): Promise<void> {
  await apiFetch<unknown>(`/judge-cases/${id}/approve`, { method: 'POST' });
}

/** 审核驳回：POST /api/judge-cases/{id}/reject */
export async function rejectCase(id: number): Promise<void> {
  await apiFetch<unknown>(`/judge-cases/${id}/reject`, { method: 'POST' });
}

/** 重审题目用例：POST /api/questions/{slug}/re-audit?dryRun= */
export function reAuditQuestion(
  slug: string,
  dryRun: boolean,
): Promise<ReAuditVO> {
  const query = dryRun ? '?dryRun=true' : '?dryRun=false';
  return apiFetch<ReAuditVO>(
    `/questions/${encodeURIComponent(slug)}/re-audit${query}`,
    { method: 'POST', timeoutMs: 60_000 },
  );
}

/** 管理端重判：POST /api/admin/submissions/{id}/rejudge */
export async function rejudgeSubmission(id: number): Promise<void> {
  await apiFetch<unknown>(`/admin/submissions/${id}/rejudge`, {
    method: 'POST',
    timeoutMs: 30_000,
  });
}
