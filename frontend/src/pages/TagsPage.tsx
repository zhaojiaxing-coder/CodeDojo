import { useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { listTags } from '../api/questions';
import { useResource } from '../hooks/useResource';

export default function TagsPage() {
  const navigate = useNavigate();

  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 历史缺陷：这里没有加载态、也没有错误态，`tags` 初值是 `[]`，
   * 于是「请求还在飞」和「请求挂了」都渲染成同一句「暂无标签」——
   * 后端没启动时用户看到的是「这个站没有标签」，而不是「加载失败」。
   */
  const loadTags = useCallback((signal: AbortSignal) => listTags(signal), []);
  const { state } = useResource(loadTags);

  return (
    <div className="simple-page">
      <h1>标签</h1>
      {state.status === 'loading' ? (
        <div className="p-empty">加载中…</div>
      ) : state.status === 'error' ? (
        // 复用已有类名（index.css 不在本次改动范围）：.pagination 只是给「重试」按钮
        // 提供一个居中、带边框的行内容器
        <div className="p-empty">
          标签加载失败：{state.message}
          <div className="pagination">
            <button type="button" onClick={state.retry}>
              重试
            </button>
          </div>
        </div>
      ) : state.data.length === 0 ? (
        // 只有请求**成功**且结果为空才是「暂无标签」
        <div className="p-empty">暂无标签</div>
      ) : (
        <div className="tag-grid">
          {state.data.map((t) => (
            <button
              key={t.slug}
              type="button"
              className="tag-chip"
              onClick={() =>
                navigate(`/questions?tag=${encodeURIComponent(t.slug)}`)
              }
            >
              {t.name}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
