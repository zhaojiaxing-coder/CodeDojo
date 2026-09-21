import { useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { listTags } from '../api/questions';
import AsyncStateBlock from '../components/AsyncStateBlock';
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
      <AsyncStateBlock state={state} errorLabel="标签加载失败" empty="暂无标签">
        {(tags) => (
          <div className="tag-grid">
            {tags.map((t) => (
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
      </AsyncStateBlock>
    </div>
  );
}
