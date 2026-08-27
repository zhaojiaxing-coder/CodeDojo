import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { listTags } from '../api/questions';
import type { TagItem } from '../api/types';
import { useToast } from '../components/Toast';

export default function TagsPage() {
  const navigate = useNavigate();
  const { push } = useToast();
  const [tags, setTags] = useState<TagItem[]>([]);

  useEffect(() => {
    listTags()
      .then((res) => setTags(res ?? []))
      .catch((err: unknown) => {
        push(err instanceof Error ? err.message : '加载失败', 'error');
      });
  }, [push]);

  return (
    <div className="simple-page">
      <h1>标签</h1>
      {tags.length === 0 ? (
        <div className="p-empty">暂无标签</div>
      ) : (
        <div className="tag-grid">
          {tags.map((t) => (
            <button
              key={t.slug}
              type="button"
              className="tag-chip"
              onClick={() => navigate(`/questions?tag=${encodeURIComponent(t.slug)}`)}
            >
              {t.name}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
