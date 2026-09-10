import { useCallback, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import { listItems, listLists, removeListItem } from '../api/lists';
import type { ListItem } from '../api/types';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

export default function ListDetailPage() {
  const { id } = useParams();
  const listId = Number(id);
  const { push } = useToast();

  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 路由参数非法时不发请求；沿用旧行为——空题单，而不是让页面永远停在「加载中…」。
   */
  const loadItems = useCallback(
    (signal: AbortSignal) =>
      Number.isFinite(listId)
        ? listItems(listId, signal)
        : Promise.resolve<ListItem[]>([]),
    [listId],
  );
  const itemsResource = useResource(loadItems);

  /**
   * 错误语义：**静默降级**（`fallback: []`）——刻意选择。
   *
   * 这里只用 `listLists()` 找当前题单的名称与进度，属于次要信息：
   * 拿不到就退回标题「题单」，不值得因为它把整个题单页打成错误页。
   * 历史实现是 `.catch(() => setMeta(null))`，同一套语义，只是现在写明了。
   */
  const loadMeta = useCallback((signal: AbortSignal) => listLists(signal), []);
  const metaResource = useResource(loadMeta, { fallback: [] });
  const meta = metaResource.data?.find((l) => l.id === listId) ?? null;

  /** 移除后就地摘掉该行，不整页重拉（避免表格闪一次「加载中…」） */
  const [removedIds, setRemovedIds] = useState<number[]>([]);
  const items =
    itemsResource.state.status === 'ready'
      ? itemsResource.state.data.filter(
          (x) => !removedIds.includes(x.questionId),
        )
      : [];

  async function handleRemove(item: ListItem) {
    try {
      await removeListItem(listId, item.questionId);
      setRemovedIds((prev) => [...prev, item.questionId]);
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '移除失败'), 'error');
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
        {itemsResource.state.status === 'loading' ? (
          <div className="p-empty">加载中…</div>
        ) : itemsResource.state.status === 'error' ? (
          // 复用已有类名（index.css 不在本次改动范围）
          <div className="p-empty">
            题单内容加载失败：{itemsResource.state.message}
            <div className="pagination">
              <button type="button" onClick={itemsResource.state.retry}>
                重试
              </button>
            </div>
          </div>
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
              <span
                className="p-actions"
                style={{ justifyContent: 'flex-end' }}
              >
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
