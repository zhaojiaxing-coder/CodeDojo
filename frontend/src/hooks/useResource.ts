import { useCallback, useEffect, useRef, useState } from 'react';
import { errorMessage, isAborted } from '../api/client';

/**
 * 统一的数据层：所有「进页面拉一次、失败要有交代」的请求都走这里。
 *
 * 解决的历史问题：
 * - `FavoritesPage` / `SubmissionsPage` / `StatsPage` / `QuestionCatalogPage` 各自抄了一遍
 *   `fetch → let cancelled = false → .then(setData) → .catch(静默) → .finally(setLoading(false))`，
 *   四份拷贝，错误语义四份不一样；
 * - 取消靠手写 `cancelled` 布尔量，只在 effect cleanup 里置位，事件处理器里复制的守卫永远为 false；
 * - 全仓库没有 `AbortController`，卸载后在途请求仍会写状态。
 *
 * 这里用**世代（epoch）+ AbortController** 替代手写 cancelled：
 * 每次请求领一个自增世代号，响应回来先比对世代，过期直接丢弃；
 * 组件卸载 / 依赖变化时 abort 掉在途请求。
 *
 * 错误语义由调用方**显式声明**，不再靠猜：
 * - 默认（致命）：失败进入 `error` 态，页面负责展示与重试；
 * - `fallback`（静默降级）：失败就用 `fallback` 当数据，用于题面侧栏这类非关键信息，
 *   避免一个次要请求打挂整页——但降级是**写明**的，不是偷偷 catch 掉。
 */

export type AsyncState<T> =
  | { status: 'loading' }
  | { status: 'ready'; data: T }
  | {
      status: 'error';
      /** 原始错误对象，供调用方按 kind/status 分流（如 404 跳走、网络错误就地重试） */
      error: unknown;
      message: string;
      retry: () => void;
    };

export interface UseResourceOptions<T> {
  /** 传了就进入静默模式：失败时用该值兜底，不产生 error 态 */
  fallback?: T;
  /** false 时先不请求（依赖尚未就绪） */
  enabled?: boolean;
}

export interface UseResourceResult<T> {
  state: AsyncState<T>;
  data: T | undefined;
  loading: boolean;
  error: string | null;
  reload: () => void;
}

export function useResource<T>(
  load: (signal: AbortSignal) => Promise<T>,
  options: UseResourceOptions<T> = {},
): UseResourceResult<T> {
  const { fallback, enabled = true } = options;

  const [state, setState] = useState<AsyncState<T>>({ status: 'loading' });
  const [nonce, setNonce] = useState(0);
  const epochRef = useRef(0);

  // fallback 的引用在每次渲染里都可能不同（调用方常写 `fallback: []`），
  // 因此放进 ref 而不是依赖数组，避免无限重取。
  const fallbackRef = useRef(fallback);
  useEffect(() => {
    fallbackRef.current = fallback;
  });

  const reload = useCallback(() => setNonce((n) => n + 1), []);

  useEffect(() => {
    if (!enabled) return;

    // 世代号：本次请求的唯一身份，响应回来时用来判断是否已被更新的请求取代
    const epoch = ++epochRef.current;
    const controller = new AbortController();
    // 已经是 loading 就复用原对象，省掉一次无意义的重渲染
    setState((prev) =>
      prev.status === 'loading' ? prev : { status: 'loading' },
    );

    load(controller.signal)
      .then((data) => {
        if (epoch !== epochRef.current) return;
        setState({ status: 'ready', data });
      })
      .catch((err: unknown) => {
        // 被取代的请求、或调用方主动取消/超时的请求：一律静默丢弃
        if (epoch !== epochRef.current || isAborted(err)) return;
        const fallbackValue = fallbackRef.current;
        if (fallbackValue !== undefined) {
          setState({ status: 'ready', data: fallbackValue });
          return;
        }
        setState({
          status: 'error',
          error: err,
          message: errorMessage(err, '加载失败'),
          retry: reload,
        });
      });

    return () => controller.abort();
  }, [load, enabled, nonce, reload]);

  const data = state.status === 'ready' ? state.data : undefined;

  return {
    state,
    data,
    loading: state.status === 'loading',
    error: state.status === 'error' ? state.message : null,
    reload,
  };
}
