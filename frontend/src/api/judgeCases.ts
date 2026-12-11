import { apiFetch } from './client';

export interface JudgeCaseInput {
  inputText: string;
  expectedOutput: string;
}

/** 用户投稿候选用例：POST /api/questions/{slug}/judge-cases（默认 pending） */
export async function addJudgeCase(
  slug: string,
  body: JudgeCaseInput,
): Promise<void> {
  await apiFetch<unknown>(
    `/questions/${encodeURIComponent(slug)}/judge-cases`,
    {
      method: 'POST',
      body: JSON.stringify(body),
    },
  );
}
