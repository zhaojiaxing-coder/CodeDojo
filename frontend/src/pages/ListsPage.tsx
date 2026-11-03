import { useCallback, useState } from 'react';
import { Link } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import {
  createCollection,
  deleteCollection,
  listCollections,
} from '../api/lists';
import type { QuestionCollection } from '../api/types';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

export default function ListsPage() {
  const { push } = useToast();
  const [name, setName] = useState('');
  const [targetDays, setTargetDays] = useState('');
  const [creating, setCreating] = useState(false);

  /**
   * 错误语义：**致命**（不传 fallback）。
   * 失败时不再只是弹个 toast 然后渲染「还没有题单，新建一个开始规划吧」，
   * 而是进 error 态并给出重试入口。
   */
  const loadCollections = useCallback(
    (signal: AbortSignal) => listCollections(signal),
    [],
  );
  const { state, reload } = useResource(loadCollections);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim()) return;
    setCreating(true);
    try {
      await createCollection({
        name: name.trim(),
        targetDays: targetDays ? Number(targetDays) : undefined,
      });
      setName('');
      setTargetDays('');
      reload();
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '新建失败'), 'error');
    } finally {
      setCreating(false);
    }
  }

  async function handleDelete(collection: QuestionCollection) {
    if (!window.confirm(`删除题单「${collection.name}」？`)) return;
    try {
      await deleteCollection(collection.id);
      reload();
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '删除失败'), 'error');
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

      <AsyncStateBlock
        state={state}
        errorLabel="题单加载失败"
        empty="还没有题单，新建一个开始规划吧"
      >
        {(lists) => (
          <div className="list-grid">
            {lists.map((collection) => (
              // 删除按钮必须是 <Link> 的兄弟而不是子节点：<button> 嵌在 <a> 里是非法 HTML，
              // 点击/键盘行为都只能靠 preventDefault 兜（题库列表两轮前刚踩过同一个坑）。
              // 外层壳做相对定位，把按钮绝对定位回卡片右上角，整卡可点的行为保持不变。
              <div key={collection.id} className="list-card-wrap">
                <Link to={`/lists/${collection.id}`} className="list-card">
                  <div className="list-card-head">
                    <h3>{collection.name}</h3>
                  </div>
                  {collection.description && (
                    <p className="list-card-desc">{collection.description}</p>
                  )}
                  <div className="list-progress">
                    <div className="list-progress-bar">
                      <div
                        style={{
                          width: `${Math.min(100, collection.donePct ?? 0)}%`,
                        }}
                      />
                    </div>
                  </div>
                  <div className="list-meta">
                    <span>
                      已完成 {collection.solved}/{collection.total}
                    </span>
                    <span>剩余 {collection.daysRemaining} 天</span>
                  </div>
                </Link>
                <button
                  type="button"
                  className="list-delete"
                  onClick={() => void handleDelete(collection)}
                >
                  删除
                </button>
              </div>
            ))}
          </div>
        )}
      </AsyncStateBlock>
    </div>
  );
}
