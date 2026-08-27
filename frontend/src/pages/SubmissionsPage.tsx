import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { listAllSubmissions } from '../api/submissions';
import type { GlobalSubmission } from '../api/types';
import { verdictLabel } from '../lib/verdict';
import { useToast } from '../components/Toast';

export default function SubmissionsPage() {
  const { push } = useToast();
  const [rows, setRows] = useState<GlobalSubmission[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    listAllSubmissions()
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

  return (
    <div className="simple-page">
      <h1>提交记录</h1>
      {loading ? (
        <div className="p-empty">加载中…</div>
      ) : rows.length === 0 ? (
        <div className="p-empty">暂无提交记录，去题目页运行或提交代码吧</div>
      ) : (
        rows.map((s) => (
          <div key={s.id} className="sub-row">
            <span
              className={`r-verdict ${
                s.verdict === 'AC' ? 'ac' : 'wa'
              }`}
              style={{ minWidth: 64 }}
            >
              {verdictLabel(s.verdict)}
            </span>
            <Link className="sub-title" to={`/questions/${s.slug}`}>
              {s.questionTitle}
            </Link>
            <span className="r-meta">
              {s.timeMs != null ? `${s.timeMs} ms` : ''}
              {s.memory != null ? ` · ${s.memory} MB` : ''}
            </span>
            <span className="r-meta" style={{ marginLeft: 'auto' }}>
              {s.createdAt}
            </span>
          </div>
        ))
      )}
    </div>
  );
}
