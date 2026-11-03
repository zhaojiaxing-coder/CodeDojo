import { apiFetch } from './client';
import type { ListItem, QuestionCollection } from './types';

export interface CreateListPayload {
  name: string;
  description?: string;
  targetDays?: number;
}

/** 新建题单：POST /api/lists */
export function createList(
  payload: CreateListPayload,
  signal?: AbortSignal,
): Promise<QuestionCollection> {
  return apiFetch<QuestionCollection>('/lists', {
    method: 'POST',
    body: JSON.stringify(payload),
    signal,
  });
}

/** 我的题单：GET /api/lists */
export function listLists(signal?: AbortSignal): Promise<QuestionCollection[]> {
  return apiFetch<QuestionCollection[]>('/lists', { signal });
}

/** 题单逐题：GET /api/lists/{id}/items */
export function listItems(
  listId: number,
  signal?: AbortSignal,
): Promise<ListItem[]> {
  return apiFetch<ListItem[]>(`/lists/${listId}/items`, { signal });
}

/** 加入题单：POST /api/lists/{id}/items body { questionId } */
export async function addListItem(
  listId: number,
  questionId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}/items`, {
    method: 'POST',
    body: JSON.stringify({ questionId }),
    signal,
  });
}

/** 移除题：DELETE /api/lists/{id}/items/{questionId} */
export async function removeListItem(
  listId: number,
  questionId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}/items/${questionId}`, {
    method: 'DELETE',
    signal,
  });
}

/** 删除题单：DELETE /api/lists/{id} */
export async function deleteList(
  listId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}`, { method: 'DELETE', signal });
}
