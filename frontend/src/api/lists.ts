import { apiFetch } from './client';
import type { ListItem, ProblemList } from './types';

export interface CreateListPayload {
  name: string;
  description?: string;
  targetDays?: number;
}

/** 新建题单：POST /api/lists */
export function createList(payload: CreateListPayload): Promise<ProblemList> {
  return apiFetch<ProblemList>('/lists', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

/** 我的题单：GET /api/lists */
export function listLists(): Promise<ProblemList[]> {
  return apiFetch<ProblemList[]>('/lists');
}

/** 题单逐题：GET /api/lists/{id}/items */
export function listItems(listId: number): Promise<ListItem[]> {
  return apiFetch<ListItem[]>(`/lists/${listId}/items`);
}

/** 加入题单：POST /api/lists/{id}/items body { questionId } */
export async function addListItem(
  listId: number,
  questionId: number,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}/items`, {
    method: 'POST',
    body: JSON.stringify({ questionId }),
  });
}

/** 移除题：DELETE /api/lists/{id}/items/{questionId} */
export async function removeListItem(
  listId: number,
  questionId: number,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}/items/${questionId}`, {
    method: 'DELETE',
  });
}

/** 删除题单：DELETE /api/lists/{id} */
export async function deleteList(listId: number): Promise<void> {
  await apiFetch<unknown>(`/lists/${listId}`, { method: 'DELETE' });
}
