import { useCallback, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import {
  listCollectionItems,
  listCollections,
  removeCollectionItem,
} from '../api/lists';
import type { ListItem } from '../api/types';
import AsyncStateBlock from '../components/AsyncStateBlock';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

export default function ListDetailPage() {
  const { id } = useParams();
  const collectionId = Number(id);
  const { push } = useToast();

  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 路由参数非法时不发请求；沿用旧行为——空题单，而不是让页面永远停在「加载中…」。
   */
  const loadItems = useCallback(
    (signal: AbortSignal) =>
      Number.isFinite(collectionId)
        ? listCollectionItems(collectionId, signal)
        : Promise.resolve<ListItem[]>([]),
    [collectionId],
  );
  const itemsResource = useResource(loadItems);

  /**
   * 错误语义：**静默降级**（`fallback: []`）——刻意选择。
   *
   * 这里只用 `listCollections()` 找当前题单的名称与进度，属于次要信息：
   * 拿不到就退回标题「题单」，不值得因为它把整个题单页打成错误页。
   * 历史实现是 `.catch(() => setMeta(null))`，同一套语义，只是现在写明了。
   */
  const loadMeta = useCallback(
    (signal: AbortSignal) => listCollections(signal),
    [],
  );
  const metaResource = useResource(loadMeta, { fallback: [] });
  const meta =
    metaResource.data?.find((collection) => collection.id === collectionId) ??
    null;

  /** 移除后就地摘掉该行，不整页重拉（避免表格闪一次「加载中…」） */
  const [removedIds, setRemovedIds] = useState<number[]>([]);
  const items =
    itemsResource.state.status === 'ready'
      ? itemsResource.state.data.filter(
          (item) => !removedIds.includes(item.questionId),
        )
      : [];

  async function handleRemove(item: ListItem) {
    try {
      await removeCollectionItem(collectionId, item.questionId);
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
        <table className="p-list-4col" aria-label="题单内容">
          <thead>
            <tr className="p-head">
              <th scope="col">状态</th>
              <th scope="col">题目</th>
              <th scope="col">难度</th>
              <th scope="col">
                <span className="sr-only">操作</span>
              </th>
            </tr>
          </thead>
          {items.length > 0 && (
            <tbody>
              {items.map((item) => (
                <tr key={item.questionId} className="p-row">
                  <td>
                    <StatusBadge status={item.status} />
                  </td>
                  <td className="p-title">
                    <Link
                      className="p-title-link"
                      to={`/questions/${item.slug}`}
                    >
                      {item.title}
                    </Link>
                  </td>
                  <td>
                    <DifficultyBadge difficulty={item.difficulty} />
                  </td>
                  <td>
                    <span className="p-actions">
                      <button
                        type="button"
                        className="list-remove"
                        onClick={() => void handleRemove(item)}
                      >
                        移除
                      </button>
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          )}
        </table>

        {/* 状态块在 <table> 之外：放进 <table> 里会被 HTML 解析器「寄养」出去 */}
        <AsyncStateBlock
          state={itemsResource.state}
          errorLabel="题单内容加载失败"
          empty="题单里还没有题目"
          isEmpty={() => items.length === 0}
        />
      </div>
    </div>
  );
}
