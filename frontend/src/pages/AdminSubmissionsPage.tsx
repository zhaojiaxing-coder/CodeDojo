import { useCallback, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { rejudgeSubmission } from '../api/admin';
import { errorMessage } from '../api/client';
import { listAllSubmissions } from '../api/submissions';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';
import { formatDateTime } from '../lib/format';
import { verdictLabel, verdictTone } from '../lib/verdict';

const PAGE_SIZE = 20;

/** 管理端提交运维：已完成的提交可按最新题库用例重判。 */
export default function AdminSubmissionsPage() {
  const toast = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [busyId, setBusyId] = useState<number | null>(null);
  const page = Math.max(1, Number(searchParams.get('page') ?? '1'));
  const load = useCallback(
    (signal: AbortSignal) =>
      listAllSubmissions({ page, size: PAGE_SIZE }, signal),
    [page],
  );
  const { state, reload } = useResource(load);

  async function rejudge(id: number) {
    setBusyId(id);
    try {
      await rejudgeSubmission(id);
      toast.push('已重新入队，稍后刷新看新判定');
      reload();
    } catch (err) {
      toast.push(errorMessage(err, '重判失败'), 'error');
    } finally {
      setBusyId(null);
    }
  }

  function goToPage(next: number) {
    const params = new URLSearchParams(searchParams);
    params.set('page', String(next));
    setSearchParams(params);
  }

  const data = state.status === 'ready' ? state.data : null;
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="simple-page">
      <h1>提交运维</h1>
      <p className="r-meta">
        重判会把已完成提交重新投递判题队列，旧结果先清空。
      </p>

      <AsyncStateBlock
        state={state}
        errorLabel="提交列表加载失败"
        empty="暂无提交记录"
        isEmpty={(pageData) => pageData.records.length === 0}
      >
        {(pageData) =>
          pageData.records.map((s) => (
            <div key={s.id} className="sub-row">
              <span className="r-meta" style={{ minWidth: 48 }}>
                #{s.id}
              </span>
              <span
                className={`r-verdict ${verdictTone(s.verdict, s.status, s.failureReason)}`}
                style={{ minWidth: 64 }}
              >
                {verdictLabel(s.verdict, s.failureReason)}
              </span>
              {s.slug ? (
                <Link className="sub-title" to={`/questions/${s.slug}`}>
                  {s.questionTitle}
                </Link>
              ) : (
                <span className="sub-title">{s.questionTitle}</span>
              )}
              <span className="r-meta">{formatDateTime(s.createdAt)}</span>
              <Link className="sub-detail-link" to={`/submissions/${s.id}`}>
                详情
              </Link>
              <button
                type="button"
                style={{ marginLeft: 'auto' }}
                disabled={busyId === s.id || s.status !== 'done'}
                onClick={() => rejudge(s.id)}
              >
                {busyId === s.id ? '投递中…' : '重判'}
              </button>
            </div>
          ))
        }
      </AsyncStateBlock>

      {total > 0 && (
        <div className="pagination">
          <button
            type="button"
            disabled={page <= 1}
            onClick={() => goToPage(page - 1)}
          >
            上一页
          </button>
          <span>
            第 {page} / {totalPages} 页
          </span>
          <button
            type="button"
            disabled={page >= totalPages}
            onClick={() => goToPage(page + 1)}
          >
            下一页
          </button>
        </div>
      )}
    </div>
  );
}
