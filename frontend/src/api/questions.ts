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
  signal?: AbortSignal,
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
    { signal },
  );
}

export interface QuestionNeighbors {
  prev: QuestionSummary | null;
  next: QuestionSummary | null;
}

/**
 * 相邻题：GET /api/questions/{slug}/neighbors
 *
 * 历史做法是拉 `listQuestions({ page: 1, size: 500 })` 下来在客户端找相邻项，
 * 而后端 `size` 上限正好是 500 —— 题库超过 500 题后「下一题」会静默错位。
 */
export function getNeighbors(
  slug: string,
  signal?: AbortSignal,
): Promise<QuestionNeighbors> {
  return apiFetch<QuestionNeighbors>(
    `/questions/${encodeURIComponent(slug)}/neighbors`,
    { signal },
  );
}

/** 题目详情：GET /api/questions/{slug} */
export function getQuestion(
  slug: string,
  signal?: AbortSignal,
): Promise<QuestionDetail> {
  return apiFetch<QuestionDetail>(`/questions/${encodeURIComponent(slug)}`, {
    signal,
  });
}

export interface RandomQuestionParams {
  difficulty?: number | null;
  tag?: string | null;
  status?: QuestionStatus | null;
}

/**
 * 随机一题：GET /api/questions/random
 *
 * `null` 表示「当前筛选条件下没有候选题」——后端 tag 未命中与筛完无题两条路径都返回
 * `data: null`，那是正常结果不是错误。声明成非空会让调用方直接 `q.slug` 抛 TypeError，
 * 再被 catch 原样吐成英文提示。
 */
export function getRandomQuestion(
  params: RandomQuestionParams = {},
  signal?: AbortSignal,
): Promise<QuestionDetail | null> {
  const qs = new URLSearchParams();
  if (params.difficulty != null)
    qs.set('difficulty', String(params.difficulty));
  if (params.tag) qs.set('tag', params.tag);
  if (params.status) qs.set('status', params.status);
  const query = qs.toString();
  return apiFetch<QuestionDetail | null>(
    `/questions/random${query ? `?${query}` : ''}`,
    { signal },
  );
}

/** 统计：GET /api/stats */
export function getStats(signal?: AbortSignal): Promise<Stats> {
  return apiFetch<Stats>('/stats', { signal });
}

/** 草稿：GET /api/questions/{slug}/draft（返回 code 字符串或 null） */
export function getDraft(
  slug: string,
  language = 'java',
  signal?: AbortSignal,
): Promise<string | null> {
  return apiFetch<string | null>(
    `/questions/${encodeURIComponent(slug)}/draft?language=${encodeURIComponent(language)}`,
    { signal },
  );
}

export interface SaveDraftOptions {
  signal?: AbortSignal;
  /**
   * 页面即将卸载（pagehide）时用 keepalive，让最后一次保存继续发出去。
   * 此时不设超时——请求已经在浏览器手里，超时只会让它更早被放弃。
   */
  keepalive?: boolean;
}

/** 草稿：PUT /api/questions/{slug}/draft body { code, language } */
export async function saveDraft(
  slug: string,
  code: string,
  language = 'java',
  opts: SaveDraftOptions = {},
): Promise<void> {
  const keepalive = opts.keepalive ?? false;
  await apiFetch<unknown>(`/questions/${encodeURIComponent(slug)}/draft`, {
    method: 'PUT',
    body: JSON.stringify({ code, language }),
    signal: opts.signal,
    keepalive,
    timeoutMs: keepalive ? 0 : undefined,
  });
}

/** 标签列表：GET /api/tags */
export function listTags(signal?: AbortSignal): Promise<TagItem[]> {
  return apiFetch<TagItem[]>('/tags', { signal });
}

/** 收藏/取消收藏（幂等切换）：POST /api/favorites/{questionId} */
export function toggleFavorite(
  questionId: number,
  signal?: AbortSignal,
): Promise<boolean> {
  return apiFetch<boolean>(`/favorites/${questionId}`, {
    method: 'POST',
    signal,
  });
}

/** 收藏列表：GET /api/favorites */
export function listFavorites(
  signal?: AbortSignal,
): Promise<FavoriteSummary[]> {
  return apiFetch<FavoriteSummary[]>('/favorites', { signal });
}
