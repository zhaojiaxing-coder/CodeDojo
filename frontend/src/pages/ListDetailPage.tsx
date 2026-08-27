import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { listItems, listLists, removeListItem } from '../api/lists';
import type { ListItem, ProblemList } from '../api/types';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import { useToast } from '../components/Toast';

export default function ListDetailPage() {
  const { id } = useParams();
  const listId = Number(id);
  const { push } = useToast();
  const [items, setItems] = useState<ListItem[]>([]);
  const [meta, setMeta] = useState<ProblemList | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(() => {
    if (!Number.isFinite(listId)) {
      setLoading(false);
      return;
    }
    listItems(listId)
      .then((res) => setItems(res ?? []))
      .catch((err: unknown) => {
        push(err instanceof Error ? err.message : '加载失败', 'error');
      })
      .finally(() => setLoading(false));
  }, [listId, push]);

  useEffect(() => {
    load();
    listLists()
      .then((res) => setMeta(res.find((l) => l.id === listId) ?? null))
      .catch(() => setMeta(null));
  }, [load, listId]);

  async function handleRemove(item: ListItem) {
    try {
      await removeListItem(listId, item.questionId);
      setItems((prev) => prev.filter((x) => x.questionId !== item.questionId));
    } catch (err) {
      push(err instanceof Error ? err.message : '移除失败', 'error');
    }
  }

  return (
    <div className="simple-page">
      <h1>{meta ? meta.name : '题单'}</h1>
      {meta && (
        <p className="plist-sub">
          已完成 {meta.solved}/{meta.total} · 剩余 {meta.daysRemaining} 天
        </p>
      )}

      <div className="p-table">
        <div className="p-head">
          <span>状态</span>
          <span>题目</span>
          <span>难度</span>
          <span />
        </div>
        {loading ? (
          <div className="p-empty">加载中…</div>
        ) : items.length === 0 ? (
          <div className="p-empty">题单里还没有题目</div>
        ) : (
          items.map((item) => (
            <div key={item.questionId} className="p-row list-item-row">
              <StatusBadge status={item.status} />
              <Link className="p-title" to={`/questions/${item.slug}`}>
                {item.title}
              </Link>
              <DifficultyBadge difficulty={item.difficulty} />
              <span className="p-actions" style={{ justifyContent: 'flex-end' }}>
                <button
                  type="button"
                  className="list-remove"
                  onClick={() => void handleRemove(item)}
                >
                  移除
                </button>
              </span>
            </div>
          ))
        )}
      </div>
    </div>
  );
}
