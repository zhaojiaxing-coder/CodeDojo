import { useCallback, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import { listFavorites, toggleFavorite } from '../api/questions';
import type { FavoriteSummary } from '../api/types';
import AsyncStateBlock from '../components/AsyncStateBlock';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import StarButton from '../components/StarButton';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

export default function FavoritesPage() {
  const { push } = useToast();

  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 历史缺陷：四份手抄的 `fetch + cancelled + .catch(静默) + .finally` 之一，
   * 失败后 `rows` 停在 `[]`，页面渲染「还没有收藏题目，去题库点 ⭐ 收藏吧」，
   * 把接口故障伪装成「你没有收藏」。
   */
  const loadFavorites = useCallback(
    (signal: AbortSignal) => listFavorites(signal),
    [],
  );
  const { state } = useResource(loadFavorites);

  /**
   * 取消收藏后**就地**摘掉该行（乐观更新），而不是 `reload()`：
   * 重新拉整页会把整张表闪回「加载中…」，比原来更差。
   */
  const [removedIds, setRemovedIds] = useState<number[]>([]);

  /**
   * 在途守卫 + 按钮禁用。原来这里既没有守卫也没给 `StarButton` 传 `disabled`：
   * 双击会发两次幂等 POST（净状态不变），而本地已经把行摘掉了——刷新一看题又回来了。
   * 用 ref 而不是 state 判断在途：同一帧内的第二次点击读到的 state 还是旧值。
   */
  const inFlightRef = useRef<Set<number>>(new Set());
  const [pendingIds, setPendingIds] = useState<number[]>([]);

  const rows =
    state.status === 'ready'
      ? state.data.filter((r) => !removedIds.includes(r.questionId))
      : [];

  async function handleToggleFav(q: FavoriteSummary) {
    if (inFlightRef.current.has(q.questionId)) return;
    inFlightRef.current.add(q.questionId);
    setPendingIds((prev) => [...prev, q.questionId]);
    try {
      await toggleFavorite(q.questionId);
      setRemovedIds((prev) => [...prev, q.questionId]);
    } catch (err) {
      // 主动取消 / 超时的请求不打扰用户
      if (isAborted(err)) return;
      push(errorMessage(err, '操作失败'), 'error');
    } finally {
      inFlightRef.current.delete(q.questionId);
      setPendingIds((prev) => prev.filter((id) => id !== q.questionId));
    }
  }

  return (
    <div className="plist-page">
      <h1 className="plist-title">收藏</h1>
      <p className="plist-sub">共 {rows.length} 道收藏题目</p>

      <div className="p-table">
        <table className="p-list-6col" aria-label="收藏的题目">
          <thead>
            <tr className="p-head">
              <th scope="col">状态</th>
              <th scope="col">题目</th>
              <th scope="col">难度</th>
              <th scope="col">频次</th>
              <th scope="col" className="p-th-right">
                标签
              </th>
              <th scope="col">
                <span className="sr-only">操作</span>
              </th>
            </tr>
          </thead>
          {rows.length > 0 && (
            <tbody>
              {rows.map((q) => (
                // 行的根不再是 <Link>：整行当 <a> 会把 <StarButton> 这个 <button>
                // 嵌进去（非法 HTML），点收藏还会被外层链接抢走导航。
                // 改成表格后导航只能落在标题上，与题库页一致。
                <tr key={q.id} className="p-row">
                  <td>
                    <StatusBadge status={q.status} />
                  </td>
                  <td className="p-title">
                    <Link className="p-title-link" to={`/questions/${q.slug}`}>
                      <span className="p-id">
                        {q.frontendId ? `${q.frontendId}.` : ''}
                      </span>{' '}
                      {q.title}
                    </Link>
                  </td>
                  <td>
                    <DifficultyBadge difficulty={q.difficulty} />
                  </td>
                  <td>
                    <span className="freq">🔥 {q.frequency}</span>
                  </td>
                  <td>
                    <span className="p-tags">
                      {q.tags.slice(0, 3).map((t) => (
                        <span key={t} className="tag">
                          {t}
                        </span>
                      ))}
                    </span>
                  </td>
                  <td>
                    <span className="p-actions">
                      <StarButton
                        variant="icon"
                        favorited
                        disabled={pendingIds.includes(q.questionId)}
                        onToggle={() => void handleToggleFav(q)}
                      />
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          )}
        </table>

        {/* 状态块是 <table> 的兄弟：放进 <table> 里会被 HTML 解析器「寄养」出去。
            空判定必须看 `rows`（摘掉刚取消收藏的行之后）而不是 `state.data`。 */}
        <AsyncStateBlock
          state={state}
          errorLabel="收藏列表加载失败"
          empty="还没有收藏题目，去题库点 ⭐ 收藏吧"
          isEmpty={() => rows.length === 0}
        />
      </div>
    </div>
  );
}
