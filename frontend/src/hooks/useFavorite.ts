import { useCallback, useEffect, useRef, useState } from 'react';
import { errorMessage, isAborted } from '../api/client';
import { toggleFavorite } from '../api/questions';

/**
 * 收藏切换（乐观更新 + 以服务端返回为准）。
 *
 * 原实现把这段逻辑在三个页面各抄了一遍（题目详情、题库列表、收藏列表），
 * 三份乐观状态互不知晓：在详情页取消收藏后返回列表，列表还显示已收藏。
 * 现在收敛成一处，页面之间只需各自把新值同步到自己的行数据。
 */
export interface UseFavoriteResult {
  favorite: boolean;
  pending: boolean;
  toggle: () => Promise<void>;
}

export function useFavorite(
  questionId: number,
  initial: boolean,
  options: { onError?: (message: string) => void } = {},
): UseFavoriteResult {
  const [favorite, setFavorite] = useState(initial);
  const [pending, setPending] = useState(false);
  const pendingRef = useRef(false);
  const onErrorRef = useRef(options.onError);

  useEffect(() => {
    onErrorRef.current = options.onError;
  });

  /**
   * 换题时以新的题目状态为准。
   * 用 React 官方推荐的「渲染期调整 state」而不是 effect：effect 会先渲染一帧
   * 上一题的收藏状态，再纠正，视觉上会闪一下。
   */
  const [prevQuestionId, setPrevQuestionId] = useState(questionId);
  if (prevQuestionId !== questionId) {
    setPrevQuestionId(questionId);
    setFavorite(initial);
  }

  const toggle = useCallback(async () => {
    if (pendingRef.current) return;
    pendingRef.current = true;
    setPending(true);

    const optimistic = !favorite;
    setFavorite(optimistic); // 乐观更新：点击立刻有反馈
    try {
      // 后端返回切换后的真实状态；以它为准，避免乐观值与服务端不一致
      const serverValue = await toggleFavorite(questionId);
      setFavorite(serverValue);
    } catch (err) {
      setFavorite(!optimistic); // 回滚
      // 主动取消（组件卸载 / 被取代的请求）不是「失败」，不该弹 toast
      if (!isAborted(err)) {
        onErrorRef.current?.(errorMessage(err, '操作失败'));
      }
    } finally {
      pendingRef.current = false;
      setPending(false);
    }
  }, [favorite, questionId]);

  return { favorite, pending, toggle };
}
