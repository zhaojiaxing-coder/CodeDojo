import { useCallback } from 'react';
import { Link } from 'react-router-dom';
import { listAllSubmissions } from '../api/submissions';
import { useResource } from '../hooks/useResource';
import { isAccepted, verdictLabel } from '../lib/verdict';

export default function SubmissionsPage() {
  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 历史缺陷：四份手抄的 `fetch + cancelled + .catch(静默) + .finally` 之一，
   * 失败只弹个 toast，表格留空 → 渲染成「暂无提交记录，去题目页运行或提交代码吧」，
   * 把「加载失败」说成了「你没提交过」。
   */
  const loadSubmissions = useCallback(
    (signal: AbortSignal) => listAllSubmissions(signal),
    [],
  );
  const { state } = useResource(loadSubmissions);

  return (
    <div className="simple-page">
      <h1>提交记录</h1>
      {state.status === 'loading' ? (
        <div className="p-empty">加载中…</div>
      ) : state.status === 'error' ? (
        // 复用已有类名（index.css 不在本次改动范围）
        <div className="p-empty">
          提交记录加载失败：{state.message}
          <div className="pagination">
            <button type="button" onClick={state.retry}>
              重试
            </button>
          </div>
        </div>
      ) : state.data.length === 0 ? (
        <div className="p-empty">暂无提交记录，去题目页运行或提交代码吧</div>
      ) : (
        state.data.map((s) => (
          <div key={s.id} className="sub-row">
            {/* verdict 排队中为 null，verdictLabel 会渲染成「判题中」 */}
            <span
              className={`r-verdict ${
                s.verdict != null && isAccepted(s.verdict) ? 'ac' : 'wa'
              }`}
              style={{ minWidth: 64 }}
            >
              {verdictLabel(s.verdict)}
            </span>
            {/* 列表接口的 slug 可空：为空时不给死链（/questions/null），只显示标题 */}
            {s.slug ? (
              <Link className="sub-title" to={`/questions/${s.slug}`}>
                {s.questionTitle}
              </Link>
            ) : (
              <span className="sub-title">{s.questionTitle}</span>
            )}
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
