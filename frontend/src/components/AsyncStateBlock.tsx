import type { ReactNode } from 'react';
import type { AsyncState } from '../hooks/useResource';

/**
 * 「加载中 / 失败 / 空」三态的唯一实现。
 *
 * 原先这 12 行在 7 个页面各抄一份（约 100 行），多样性只体现在文案上，
 * 于是「三种状态必须分开说」这条规矩只能靠抄写纪律守着——而本仓库历史上最贵的 bug
 * 恰好是「把失败渲染成空态」。收成一处之后它是结构性保证，不是纪律。
 * 抄写已经漂移过一份：StatsPage 用的是 `.loading` 而不是 `.p-empty`。
 *
 * 约定：`errorLabel` 只写「什么失败了」（冒号与原因由这里补），
 * 空态文案由页面给（只有页面知道「空」意味着什么），
 * 数据非空时的内容放进 children。
 */
export interface AsyncStateBlockProps<T> {
  state: AsyncState<T>;
  /** 失败文案前缀，渲染成「xxx：原因」 */
  errorLabel: string;
  /** 请求成功但结果为空时的文案 */
  empty?: ReactNode;
  /**
   * 空判定，默认「空数组」。
   * 页面的空口径与 `state.data` 不等价时必须覆盖：收藏页的「空」是过滤掉刚摘掉的行之后为空，
   * 只看 `state.data` 会在摘掉最后一行后既不显示空态也不显示内容。
   */
  isEmpty?: (data: T) => boolean;
  /** 数据非空时的内容；表格页把表格放在外面，所以可以不传 */
  children?: (data: T) => ReactNode;
}

export default function AsyncStateBlock<T>({
  state,
  errorLabel,
  empty,
  isEmpty,
  children,
}: AsyncStateBlockProps<T>) {
  if (state.status === 'loading') {
    return <div className="p-empty">加载中…</div>;
  }
  if (state.status === 'error') {
    return (
      <div className="p-empty">
        {errorLabel}：{state.message}
        <div className="pagination">
          {/* .pagination 只是给「重试」一个居中、带边框的行内容器 */}
          <button type="button" onClick={state.retry}>
            重试
          </button>
        </div>
      </div>
    );
  }
  const isEmptyNow = isEmpty
    ? isEmpty(state.data)
    : Array.isArray(state.data) && state.data.length === 0;
  if (isEmptyNow) {
    return <div className="p-empty">{empty}</div>;
  }
  return <>{children ? children(state.data) : null}</>;
}
