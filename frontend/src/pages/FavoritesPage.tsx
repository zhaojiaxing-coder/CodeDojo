import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { listFavorites, toggleFavorite } from '../api/questions';
import type { FavoriteSummary } from '../api/types';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import StarButton from '../components/StarButton';
import { useToast } from '../components/Toast';

export default function FavoritesPage() {
  const { push } = useToast();
  const [rows, setRows] = useState<FavoriteSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    listFavorites()
      .then((res) => {
        if (!cancelled) setRows(res ?? []);
      })
      .catch((err: unknown) => {
        if (!cancelled) push(err instanceof Error ? err.message : '加载失败', 'error');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [push]);

  async function handleToggleFav(q: FavoriteSummary) {
    try {
      await toggleFavorite(q.questionId);
      setRows((prev) => prev.filter((x) => x.questionId !== q.questionId));
    } catch (err) {
      push(err instanceof Error ? err.message : '操作失败', 'error');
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
        {loading ? (
          <div className="p-empty">加载中…</div>
        ) : rows.length === 0 ? (
          <div className="p-empty">还没有收藏题目，去题库点 ⭐ 收藏吧</div>
        ) : (
          rows.map((q) => (
            <Link key={q.id} to={`/questions/${q.slug}`} className="p-row">
              <StatusBadge status={q.status} />
              <div className="p-title">
                <span className="p-id">{q.frontendId ? `${q.frontendId}.` : ''}</span> {q.title}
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
