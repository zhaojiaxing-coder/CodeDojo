import { apiFetch } from './client';
import { decodeDailyChallenge } from './decode';
import type { DailyChallenge } from './types';

/** 后端允许的历史窗口上限，与 `DailyChallengeService.MAX_RECENT_DAYS` 保持一致 */
export const MAX_DAILY_WINDOW_DAYS = 30;

/**
 * 每日一题：GET /api/daily?days=N
 *
 * `days` 不传时由后端取默认值（7），这里不在前端重复默认值——
 * 两个地方各写一份「默认几天」，改了一处就变成两套口径。
 */
export async function getDailyChallenge(
  days?: number,
  signal?: AbortSignal,
): Promise<DailyChallenge> {
  const query = days == null ? '' : `?days=${days}`;
  const raw = await apiFetch<unknown>(`/daily${query}`, { signal });
  return decodeDailyChallenge(raw);
}
