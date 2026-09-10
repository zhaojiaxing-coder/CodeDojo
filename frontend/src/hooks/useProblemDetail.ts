import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { isNotFound } from '../api/client';
import {
  getNeighbors,
  getQuestion,
  type QuestionNeighbors,
} from '../api/questions';
import type { QuestionDetail, QuestionStatus } from '../api/types';
import { useResource } from './useResource';
import { useToast } from '../hooks/useToast';

/**
 * 题目详情页的数据编排：题目本体 + 相邻题。
 *
 * 相比原来的实现：
 * - **只有在题目真的不存在时才跳走**。原来 `.catch` 里对所有错误一视同仁地
 *   `navigate('/questions')`，于是后端短暂抖动 / 断网会把用户直接踢回列表，
 *   既看不到错误原因，也回不到原来的位置；
 * - 相邻题改用后端 `GET /api/questions/{slug}/neighbors`，不再拉 500 条题库自己算
 *   （原来题库超过 500 题，「下一题」就会静默错位）。
 */

export interface ProblemDetailResult {
  question: QuestionDetail | null;
  neighbors: QuestionNeighbors;
  loading: boolean;
  error: string | null;
  reload: () => void;
  /** 提交后本地同步做题状态，避免为了一个状态再拉一次详情 */
  setStatus: (status: QuestionStatus) => void;
}

export function useProblemDetail(slug: string): ProblemDetailResult {
  const navigate = useNavigate();
  const { push } = useToast();
  /**
   * 提交后本地同步的做题状态，按 slug 归属：只在该 slug 与当前题目一致时生效。
   * 这样翻题时天然失效，不需要「换题就重置」的 effect。
   */
  const [statusEntry, setStatusEntry] = useState<{
    slug: string;
    status: QuestionStatus;
  } | null>(null);

  const load = useCallback(
    (signal: AbortSignal) => getQuestion(slug, signal),
    [slug],
  );
  const loadNeighbors = useCallback(
    (signal: AbortSignal) => getNeighbors(slug, signal),
    [slug],
  );

  const resource = useResource(load);
  // 相邻题是非关键信息：拉不到就不显示上一题/下一题，不该打挂整页
  const neighborsResource = useResource(loadNeighbors, {
    fallback: { prev: null, next: null } satisfies QuestionNeighbors,
  });

  const resourceError =
    resource.state.status === 'error' ? resource.state.error : null;

  useEffect(() => {
    if (resourceError == null) return;
    if (isNotFound(resourceError)) {
      push('题目不存在或已被删除', 'error');
      void navigate('/questions', { replace: true });
    }
    // 其它错误保留在页面上展示 + 重试，不把用户踢走
  }, [resourceError, navigate, push]);

  const question = resource.data ?? null;

  return {
    question: question
      ? {
          ...question,
          status:
            statusEntry?.slug === slug ? statusEntry.status : question.status,
        }
      : null,
    neighbors: neighborsResource.data ?? { prev: null, next: null },
    loading: resource.loading,
    error: resource.error,
    reload: resource.reload,
    setStatus: (next) => setStatusEntry({ slug, status: next }),
  };
}
