import { useCallback } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { listAllSubmissions } from '../api/submissions';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { useResource } from '../hooks/useResource';
import { formatDateTime } from '../lib/format';
import { verdictLabel, verdictTone } from '../lib/verdict';

const PAGE_SIZE = 20;

/** 筛选下拉：与后端 SubmissionQueryRequest 的白名单逐项对应 */
const VERDICT_FILTERS: Array<{ value: string; label: string }> = [
  { value: '', label: '全部判定' },
  { value: 'AC', label: 'AC 通过' },
  { value: 'WA', label: 'WA 解答错误' },
  { value: 'TLE', label: 'TLE 超时' },
  { value: 'CE', label: 'CE 编译错误' },
  { value: 'RE', label: 'RE 运行错误' },
  { value: 'OLE', label: 'OLE 输出超限' },
  { value: 'DLE', label: 'DLE 写入超限' },
  { value: 'MLE', label: 'MLE 内存超限' },
];

function isVerdict(v: string): boolean {
  return VERDICT_FILTERS.some((f) => f.value === v);
}

export default function SubmissionsPage() {
  const [searchParams, setSearchParams] = useSearchParams();

  const verdictParam = searchParams.get('verdict') ?? '';
  const verdict = isVerdict(verdictParam) ? verdictParam : '';
  const page = Math.max(1, Number(searchParams.get('page') ?? '1'));

  /**
   * 错误语义：**致命**（不传 fallback）。
   *
   * 历史缺陷：四份手抄的 `fetch + cancelled + .catch(静默) + .finally` 之一，
   * 失败只弹个 toast，表格留空 → 渲染成「暂无提交记录，去题目页运行或提交代码吧」，
   * 把「加载失败」说成了「你没提交过」。
   */
  const loadSubmissions = useCallback(
    (signal: AbortSignal) =>
      listAllSubmissions({ verdict, page, size: PAGE_SIZE }, signal),
    [verdict, page],
  );
  const { state } = useResource(loadSubmissions);

  /** 筛选项变化时回到第一页，与题库页同一套 URL 语义 */
  function patch(next: Record<string, string | null>) {
    const params = new URLSearchParams(searchParams);
    for (const [key, value] of Object.entries(next)) {
      if (value == null || value === '') params.delete(key);
      else params.set(key, value);
    }
    params.delete('page');
    setSearchParams(params);
  }

  function goToPage(nextPage: number) {
    const params = new URLSearchParams(searchParams);
    params.set('page', String(nextPage));
    setSearchParams(params);
  }

  const data = state.status === 'ready' ? state.data : null;
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="simple-page">
      <h1>提交记录</h1>

      <div className="subs-actions">
        <select
          value={verdict}
          aria-label="按判定结果筛选"
          onChange={(e) => patch({ verdict: e.target.value })}
        >
          {VERDICT_FILTERS.map((f) => (
            <option key={f.value} value={f.value}>
              {f.label}
            </option>
          ))}
        </select>
        {total > 0 && <span className="subs-total">共 {total} 条记录</span>}
      </div>

      <AsyncStateBlock
        state={state}
        errorLabel="提交记录加载失败"
        empty="暂无提交记录，去题目页运行或提交代码吧"
        isEmpty={(page) => page.records.length === 0}
      >
        {(pageData) =>
          pageData.records.map((s) => (
            <div key={s.id} className="sub-row">
              {/* verdict 排队中为 null；verdictTone 会给它「未出结果」的中性色，而不是红色 */}
              <span
                className={`r-verdict ${verdictTone(s.verdict, s.status, s.failureReason)}`}
                style={{ minWidth: 64 }}
              >
                {verdictLabel(s.verdict, s.failureReason)}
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
              </span>
              <span className="r-meta" style={{ marginLeft: 'auto' }}>
                {formatDateTime(s.createdAt)}
              </span>
              {/* 详情入口：GET /api/submissions/{id} 早就能返回代码与逐用例结果，
                  此前没有任何界面消费它——历史提交对用户是黑盒 */}
              <Link className="sub-detail-link" to={`/submissions/${s.id}`}>
                详情
              </Link>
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
            ← 上一页
          </button>
          <span className="page-info">
            第 {page} / {totalPages} 页
          </span>
          <button
            type="button"
            disabled={page >= totalPages}
            onClick={() => goToPage(page + 1)}
          >
            下一页 →
          </button>
        </div>
      )}
    </div>
  );
}
