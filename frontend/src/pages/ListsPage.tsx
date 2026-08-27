import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { createList, deleteList, listLists } from '../api/lists';
import type { ProblemList } from '../api/types';
import { useToast } from '../components/Toast';

export default function ListsPage() {
  const { push } = useToast();
  const [lists, setLists] = useState<ProblemList[]>([]);
  const [loading, setLoading] = useState(true);
  const [name, setName] = useState('');
  const [targetDays, setTargetDays] = useState('');
  const [creating, setCreating] = useState(false);

  const load = useCallback(() => {
    listLists()
      .then((res) => setLists(res ?? []))
      .catch((err: unknown) => {
        push(err instanceof Error ? err.message : '加载失败', 'error');
      })
      .finally(() => setLoading(false));
  }, [push]);

  useEffect(() => {
    load();
  }, [load]);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim()) return;
    setCreating(true);
    try {
      await createList({
        name: name.trim(),
        targetDays: targetDays ? Number(targetDays) : undefined,
      });
      setName('');
      setTargetDays('');
      load();
    } catch (err) {
      push(err instanceof Error ? err.message : '新建失败', 'error');
    } finally {
      setCreating(false);
    }
  }

  async function handleDelete(l: ProblemList) {
    if (!window.confirm(`删除题单「${l.name}」？`)) return;
    try {
      await deleteList(l.id);
      load();
    } catch (err) {
      push(err instanceof Error ? err.message : '删除失败', 'error');
    }
  }

  return (
    <div className="simple-page">
      <h1>题单</h1>

      <form className="list-form" onSubmit={handleCreate}>
        <input
          placeholder="题单名称"
          value={name}
          onChange={(e) => setName(e.target.value)}
          required
        />
        <input
          type="number"
          min={1}
          placeholder="计划天数（可选）"
          value={targetDays}
          onChange={(e) => setTargetDays(e.target.value)}
        />
        <button type="submit" disabled={creating}>
          {creating ? '创建中…' : '新建题单'}
        </button>
      </form>

      {loading ? (
        <div className="p-empty">加载中…</div>
      ) : lists.length === 0 ? (
        <div className="p-empty">还没有题单，新建一个开始规划吧</div>
      ) : (
        <div className="list-grid">
          {lists.map((l) => (
            <Link key={l.id} to={`/lists/${l.id}`} className="list-card">
              <div className="list-card-head">
                <h3>{l.name}</h3>
                <button
                  type="button"
                  className="list-delete"
                  onClick={(e) => {
                    e.preventDefault();
                    e.stopPropagation();
                    void handleDelete(l);
                  }}
                >
                  删除
                </button>
              </div>
              {l.description && <p className="list-card-desc">{l.description}</p>}
              <div className="list-progress">
                <div className="list-progress-bar">
                  <div style={{ width: `${Math.min(100, l.donePct ?? 0)}%` }} />
                </div>
              </div>
              <div className="list-meta">
                <span>
                  已完成 {l.solved}/{l.total}
                </span>
                <span>剩余 {l.daysRemaining} 天</span>
              </div>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
