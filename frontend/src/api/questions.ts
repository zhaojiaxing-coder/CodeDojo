import { apiFetch } from './client';
import type {
  Page,
  FavoriteSummary,
  QuestionDetail,
  QuestionStatus,
  QuestionSummary,
  Stats,
  TagItem,
} from './types';

export interface QuestionListParams {
  page?: number;
  size?: number;
  difficulty?: number | null;
  tag?: string | null;
  search?: string | null;
  status?: QuestionStatus | null;
  /** 排序字段：frequency（频次）/ frontendId（题号，默认） */
  sort?: 'frequency' | 'frontendId' | null;
}

/** 题库列表：GET /api/questions */
export function listQuestions(
  params: QuestionListParams = {},
): Promise<Page<QuestionSummary>> {
  const qs = new URLSearchParams();
  if (params.page != null) qs.set('page', String(params.page));
  if (params.size != null) qs.set('size', String(params.size));
  if (params.difficulty != null)
    qs.set('difficulty', String(params.difficulty));
  if (params.tag) qs.set('tag', params.tag);
  if (params.search) qs.set('search', params.search);
  if (params.status) qs.set('status', params.status);
  if (params.sort) qs.set('sort', params.sort);
  const query = qs.toString();
  return apiFetch<Page<QuestionSummary>>(
    `/questions${query ? `?${query}` : ''}`,
  );
}

/** 题目详情：GET /api/questions/{slug} */
export function getQuestion(slug: string): Promise<QuestionDetail> {
  return apiFetch<QuestionDetail>(`/questions/${encodeURIComponent(slug)}`);
}

export interface RandomQuestionParams {
  difficulty?: number | null;
  tag?: string | null;
  status?: QuestionStatus | null;
}

/** 随机一题：GET /api/questions/random */
export function getRandomQuestion(
  params: RandomQuestionParams = {},
): Promise<QuestionDetail> {
  const qs = new URLSearchParams();
  if (params.difficulty != null) qs.set('difficulty', String(params.difficulty));
  if (params.tag) qs.set('tag', params.tag);
  if (params.status) qs.set('status', params.status);
  const query = qs.toString();
  return apiFetch<QuestionDetail>(`/questions/random${query ? `?${query}` : ''}`);
}

/** 统计：GET /api/stats */
export function getStats(): Promise<Stats> {
  return apiFetch<Stats>('/stats');
}

/** 草稿：GET /api/questions/{slug}/draft（返回 code 字符串或 null） */
export function getDraft(slug: string, language = 'java'): Promise<string | null> {
  return apiFetch<string | null>(
    `/questions/${encodeURIComponent(slug)}/draft?language=${encodeURIComponent(language)}`,
  );
}

/** 草稿：PUT /api/questions/{slug}/draft body { code } */
export async function saveDraft(slug: string, code: string, language = 'java'): Promise<void> {
  await apiFetch<unknown>(`/questions/${encodeURIComponent(slug)}/draft`, {
    method: 'PUT',
    body: JSON.stringify({ code, language }),
  });
}

/** 标签列表：GET /api/tags */
export function listTags(): Promise<TagItem[]> {
  return apiFetch<TagItem[]>('/tags');
}

/** 收藏/取消收藏（幂等切换）：POST /api/favorites/{questionId} */
export function toggleFavorite(
  questionId: number,
): Promise<boolean> {
  return apiFetch<boolean>(`/favorites/${questionId}`, {
    method: 'POST',
  });
}

/** 收藏列表：GET /api/favorites */
export function listFavorites(): Promise<FavoriteSummary[]> {
  return apiFetch<FavoriteSummary[]>('/favorites');
}
