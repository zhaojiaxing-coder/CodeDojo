import { useState } from 'react';
import {
  approveCase,
  listPendingCases,
  reAuditQuestion,
  rejectCase,
} from '../api/admin';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { errorMessage } from '../api/client';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';
import type { ReAuditVO } from '../api/types';

/** 管理端候选用例审核：默认只看 pending，审核动作即时从队列移除。 */
export default function AdminCasesPage() {
  const toast = useToast();
  const [slug, setSlug] = useState('');
  const [dryRun, setDryRun] = useState(true);
  const [auditing, setAuditing] = useState(false);
  const [report, setReport] = useState<ReAuditVO | null>(null);
  const [busyCase, setBusyCase] = useState<number | null>(null);

  // 致命错误语义：队列加载失败必须显式显示，不能伪装成「没有待审核用例」
  const { state, reload } = useResource((signal) => listPendingCases(signal));

  async function review(id: number, approve: boolean) {
    setBusyCase(id);
    try {
      if (approve) await approveCase(id);
      else await rejectCase(id);
      toast.push(approve ? '用例已通过，参与正式判题' : '用例已驳回');
      reload();
    } catch (err) {
      toast.push(errorMessage(err, '审核失败'), 'error');
    } finally {
      setBusyCase(null);
    }
  }

  async function runReAudit() {
    const target = slug.trim();
    if (!target) {
      toast.push('请填写题目 slug', 'error');
      return;
    }
    setAuditing(true);
    setReport(null);
    try {
      const result = await reAuditQuestion(target, dryRun);
      setReport(result);
      if (!dryRun) reload();
      toast.push(dryRun ? '预演完成，未落库' : '重审已落库');
    } catch (err) {
      toast.push(errorMessage(err, '重审失败'), 'error');
    } finally {
      setAuditing(false);
    }
  }

  return (
    <div className="simple-page">
      <h1>候选用例审核</h1>
      <p className="r-meta">
        用户投稿的用例默认 pending，不参与判题；通过后才启用。
      </p>

      <div className="subs-actions" style={{ flexWrap: 'wrap', gap: 8 }}>
        <input
          aria-label="题目 slug"
          placeholder="题目 slug，如 two-sum"
          value={slug}
          onChange={(e) => setSlug(e.target.value)}
        />
        <label className="r-meta">
          <input
            type="checkbox"
            checked={dryRun}
            onChange={(e) => setDryRun(e.target.checked)}
          />
          仅预演（不落库）
        </label>
        <button type="button" onClick={runReAudit} disabled={auditing}>
          {auditing ? '重审中…' : '重审题目用例'}
        </button>
      </div>

      {report && (
        <div className="sub-row" style={{ flexWrap: 'wrap', gap: 8 }}>
          <strong>{report.dryRun ? '预演结果' : '落地结果'}</strong>
          <span>
            转换状态：{report.currentConvertStatus} →{' '}
            {report.projectedConvertStatus}
          </span>
          <span>
            变更 {report.changes.length} 条（启用 {report.casesToEnable} / 停用{' '}
            {report.casesToDisable} / 改写输出 {report.expectedOutputRewrites}）
          </span>
          <span>
            共识 {report.consensusCount} / 可疑 {report.suspectCount}
          </span>
          {report.blockedReasons.length > 0 && (
            <span className="r-verdict bad">
              阻断：{report.blockedReasons.join('；')}
            </span>
          )}
        </div>
      )}

      <AsyncStateBlock
        state={state}
        errorLabel="候选用例加载失败"
        empty="暂无待审核用例"
        isEmpty={(page) => page.records.length === 0}
      >
        {(page) =>
          page.records.map((c) => (
            <div
              key={c.id}
              className="sub-row"
              style={{ flexWrap: 'wrap', gap: 8 }}
            >
              <span className="sub-title">
                {c.questionTitle}{' '}
                <span className="r-meta">({c.slug || `#${c.id}`})</span>
              </span>
              <span className="r-meta">用例 #{c.id}</span>
              <div style={{ width: '100%', display: 'grid', gap: 4 }}>
                <pre className="example" style={{ margin: 0 }}>
                  输入：{c.inputText}
                </pre>
                <pre className="example" style={{ margin: 0 }}>
                  输出：{c.expectedOutput}
                </pre>
              </div>
              <button
                type="button"
                disabled={busyCase === c.id}
                onClick={() => review(c.id, true)}
              >
                通过
              </button>
              <button
                type="button"
                disabled={busyCase === c.id}
                onClick={() => review(c.id, false)}
              >
                驳回
              </button>
            </div>
          ))
        }
      </AsyncStateBlock>
    </div>
  );
}
