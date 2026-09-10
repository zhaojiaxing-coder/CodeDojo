import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import { listFavorites, toggleFavorite } from '../api/questions';
import type { FavoriteSummary } from '../api/types';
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
  const rows =
    state.status === 'ready'
      ? state.data.filter((r) => !removedIds.includes(r.questionId))
      : [];

  async function handleToggleFav(q: FavoriteSummary) {
    try {
      await toggleFavorite(q.questionId);
      setRemovedIds((prev) => [...prev, q.questionId]);
    } catch (err) {
      // 主动取消 / 超时的请求不打扰用户
      if (isAborted(err)) return;
      push(errorMessage(err, '操作失败'), 'error');
    }
  }

  return (
    <div className="plist-page">
      <h1 className="plist-title">收藏</h1>
      <p className="plist-sub">共 {rows.length} 道收藏题目</p>

      <div className="p-table">
        <div className="p-head">
          <span>状态</span>
          <span>题目</span>
          <span>难度</span>
          <span>频次</span>
          <span style={{ textAlign: 'right' }}>标签</span>
          <span />
        </div>
        {state.status === 'loading' ? (
          <div className="p-empty">加载中…</div>
        ) : state.status === 'error' ? (
          // 复用已有类名（index.css 不在本次改动范围）
          <div className="p-empty">
            收藏列表加载失败：{state.message}
            <div className="pagination">
              <button type="button" onClick={state.retry}>
                重试
              </button>
            </div>
          </div>
        ) : rows.length === 0 ? (
          <div className="p-empty">还没有收藏题目，去题库点 ⭐ 收藏吧</div>
        ) : (
          rows.map((q) => (
            <Link key={q.id} to={`/questions/${q.slug}`} className="p-row">
              <StatusBadge status={q.status} />
              <div className="p-title">
                <span className="p-id">
                  {q.frontendId ? `${q.frontendId}.` : ''}
                </span>{' '}
                {q.title}
              </div>
              <DifficultyBadge difficulty={q.difficulty} />
              <span className="freq">🔥 {q.frequency}</span>
              <span className="p-tags">
                {q.tags.slice(0, 3).map((t) => (
                  <span key={t} className="tag">
                    {t}
                  </span>
                ))}
              </span>
              <StarButton
                variant="icon"
                favorited
                onToggle={() => void handleToggleFav(q)}
              />
            </Link>
          ))
        )}
      </div>
    </div>
  );
}
