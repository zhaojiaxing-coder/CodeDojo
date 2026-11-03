import { apiFetch } from './client';
import type { ListItem, QuestionCollection } from './types';

export interface CreateCollectionPayload {
  name: string;
  description?: string;
  targetDays?: number;
}

/** 新建题单：POST /api/lists */
export function createCollection(
  payload: CreateCollectionPayload,
  signal?: AbortSignal,
): Promise<QuestionCollection> {
  return apiFetch<QuestionCollection>('/lists', {
    method: 'POST',
    body: JSON.stringify(payload),
    signal,
  });
}

/** 我的题单：GET /api/lists */
export function listCollections(
  signal?: AbortSignal,
): Promise<QuestionCollection[]> {
  return apiFetch<QuestionCollection[]>('/lists', { signal });
}

/** 题单逐题：GET /api/lists/{id}/items */
export function listCollectionItems(
  collectionId: number,
  signal?: AbortSignal,
): Promise<ListItem[]> {
  return apiFetch<ListItem[]>(`/lists/${collectionId}/items`, { signal });
}

/** 加入题单：POST /api/lists/{id}/items body { questionId } */
export async function addCollectionItem(
  collectionId: number,
  questionId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${collectionId}/items`, {
    method: 'POST',
    body: JSON.stringify({ questionId }),
    signal,
  });
}

/** 移除题：DELETE /api/lists/{id}/items/{questionId} */
export async function removeCollectionItem(
  collectionId: number,
  questionId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${collectionId}/items/${questionId}`, {
    method: 'DELETE',
    signal,
  });
}

/** 删除题单：DELETE /api/lists/{id} */
export async function deleteCollection(
  collectionId: number,
  signal?: AbortSignal,
): Promise<void> {
  await apiFetch<unknown>(`/lists/${collectionId}`, {
    method: 'DELETE',
    signal,
  });
}
