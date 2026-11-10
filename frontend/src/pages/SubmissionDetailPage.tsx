import { useCallback } from 'react';
import { Link, useParams } from 'react-router-dom';
import { getSubmission } from '../api/submissions';
import { isSubmissionDetail } from '../api/decode';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { useResource } from '../hooks/useResource';
import { formatDateTime } from '../lib/format';
import { verdictLabel, verdictTone } from '../lib/verdict';

/**
 * 提交详情页。
 *
 * <p>存在的理由：GET /api/submissions/{id} 一直返回完整代码与逐用例结果，
 * 但此前没有任何界面消费它——提交记录页只给一个判定徽标，用户想不起
 * 「当时那版错在哪」时没有任何入口。这是把已有契约补上界面，不是新契约。</p>
 */
export default function SubmissionDetailPage() {
  const { id } = useParams<{ id: string }>();
  const submissionId = Number(id);
  const valid = Number.isInteger(submissionId) && submissionId > 0;

  /**
   * 编号非法时在 load 里拒绝，而不是先发一次 `/submissions/NaN` 再报错：
   * 那个请求打到后端只会得到 400/404，用户看到的却是「加载失败」——
   * 把「链接本身错了」说成了「服务出了问题」。
   */
  const load = useCallback(
    (signal: AbortSignal) =>
      valid
        ? getSubmission(submissionId, signal)
        : Promise.reject(new Error('链接里的提交编号无效。')),
    [valid, submissionId],
  );
  const { state } = useResource(load);

  if (!valid) {
    return (
      <div className="simple-page">
        <Link className="subd-back" to="/submissions">
          ← 返回提交记录
        </Link>
        <p className="subd-invalid">链接里的提交编号无效。</p>
      </div>
    );
  }

  return (
    <div className="simple-page">
      <Link className="subd-back" to="/submissions">
        ← 返回提交记录
      </Link>
      <AsyncStateBlock
        state={state}
        errorLabel="提交详情加载失败"
        empty="提交不存在或已被清理"
      >
        {(s) => (
          <>
            <h1>提交 #{s.id}</h1>
            <div className="subd-meta">
              <span
                className={`r-verdict ${verdictTone(s.verdict, s.status, s.failureReason)}`}
              >
                {verdictLabel(s.verdict, s.failureReason)}
              </span>
              {s.slug ? (
                <Link className="subd-question" to={`/questions/${s.slug}`}>
                  {s.questionTitle}
                </Link>
              ) : (
                <span className="subd-question">{s.questionTitle}</span>
              )}
              {isSubmissionDetail(s) && (
                <span className="r-meta">
                  {s.passedCount} / {s.totalCount} 用例通过
                </span>
              )}
              <span className="r-meta">
                {s.timeMs != null ? `${s.timeMs} ms` : ''}
              </span>
              <span className="r-meta">{formatDateTime(s.createdAt)}</span>
            </div>

            {s.compileError && (
              <>
                <h2>编译错误</h2>
                <pre className="sub-code subd-ce">{s.compileError}</pre>
              </>
            )}

            <h2>代码</h2>
            {/* 只读展示用 <pre> 而不是 Monaco：这一页没有编辑意图，
                省掉一个编辑器实例，也让详情页在测试里不依赖 monaco 的 jsdom 适配 */}
            <pre className="sub-code">
              {s.code ?? '（这版提交没有保存代码）'}
            </pre>

            {isSubmissionDetail(s) && s.results.length > 0 && (
              <>
                <h2>判定明细</h2>
                {s.results.map((r) => (
                  <div
                    key={r.judgeCaseId}
                    className={`r-case ${r.verdict === 'AC' ? 'pass' : 'fail'}`}
                  >
                    <div className="r-grid">
                      <div className="kv">
                        <label>判定</label>
                        <code>{verdictLabel(r.verdict)}</code>
                      </div>
                      <div className="kv">
                        <label>输入</label>
                        {/* null = 用例已被删除，与空串（本来就没有输入）是两回事 */}
                        <code>{r.input ?? '—'}</code>
                      </div>
                      <div className="kv">
                        <label>期望</label>
                        <code>{r.expected ?? '—'}</code>
                      </div>
                      <div className="kv">
                        <label>你的输出</label>
                        <code>{r.actualOutput ?? ''}</code>
                      </div>
                    </div>
                  </div>
                ))}
              </>
            )}
          </>
        )}
      </AsyncStateBlock>
    </div>
  );
}
