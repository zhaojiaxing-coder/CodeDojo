import { apiFetch } from './client';
import type {
  Page,
  SolutionDetail,
  SolutionSaveRequest,
  SolutionState,
  SolutionSummary,
} from './types';

export interface SolutionListParams {
  page?: number;
  size?: number;
  /** hot = 按点赞，new = 按发布时间 */
  sort?: 'hot' | 'new';
}

/** 题目下的题解列表：GET /api/questions/{slug}/solutions */
export function listSolutions(
  slug: string,
  params: SolutionListParams = {},
  signal?: AbortSignal,
): Promise<Page<SolutionSummary>> {
  const query = new URLSearchParams();
  if (params.page != null) query.set('page', String(params.page));
  if (params.size != null) query.set('size', String(params.size));
  if (params.sort) query.set('sort', params.sort);
  const suffix = query.toString();
  return apiFetch<Page<SolutionSummary>>(
    `/questions/${encodeURIComponent(slug)}/solutions${suffix ? `?${suffix}` : ''}`,
    { signal },
  );
}

/** 题解区状态：能不能写、正文解锁没有、我的是哪一篇 */
export function getSolutionState(
  slug: string,
  signal?: AbortSignal,
): Promise<SolutionState> {
  return apiFetch<SolutionState>(
    `/questions/${encodeURIComponent(slug)}/solutions/state`,
    { signal },
  );
}

/** 题解详情；未通过该题时后端回 40301 */
export function getSolution(
  id: number,
  signal?: AbortSignal,
): Promise<SolutionDetail> {
  return apiFetch<SolutionDetail>(`/solutions/${id}`, { signal });
}

export function createSolution(
  slug: string,
  body: SolutionSaveRequest,
): Promise<SolutionDetail> {
  return apiFetch<SolutionDetail>(
    `/questions/${encodeURIComponent(slug)}/solutions`,
    { method: 'POST', body: JSON.stringify(body) },
  );
}

export function updateSolution(
  id: number,
  body: SolutionSaveRequest,
): Promise<SolutionDetail> {
  return apiFetch<SolutionDetail>(`/solutions/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
}

export function deleteSolution(id: number): Promise<void> {
  return apiFetch<void>(`/solutions/${id}`, { method: 'DELETE' });
}

/** 点赞开关：true = 已赞，false = 已取消 */
export function toggleSolutionLike(id: number): Promise<boolean> {
  return apiFetch<boolean>(`/solutions/${id}/like`, { method: 'POST' });
}
