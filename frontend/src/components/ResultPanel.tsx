import type { SubmissionResultVO } from '../api/types';
import type { ResultView } from '../lib/resultView';
import {
  caseSourceBadge,
  isRunAccepted,
  runVerdictLabel,
  verdictLabel,
  verdictTone,
} from '../lib/verdict';

/**
 * 判题结果面板。
 *
 * 输入是**判别联合** `ResultView`（见 `lib/resultView.ts`），不再是「一袋全可选字段」。
 * 原来的实现用「`cases` 是不是数组」当模式判别式，而 official 模式恒有 `cases`
 * （可能是空数组），于是编译错误时既走 CE 分支（需要 `compileError`，而 run 接口
 * 从不返回该字段）又把 stderr 区块关掉 —— 用户只看到一句没有信息量的红色「编译错误」。
 *
 * 提交（`submit`）的展示口径：
 *
 * - **通过**只给判定与耗时。全通过时 `results[]` 是完整的，渲染它等于让用户一次拿到
 *   全部用例的输入与期望；而全通过没有调试价值。
 * - **未通过**给通过率百分比 + **那一条**未通过用例的完整明细。判题遇到第一个非 AC 就
 *   返回，所以最多只有一条失败明细。
 * - 非官方用例（AI 补充 / 人工审核）的内容照常展示，只用一枚徽章标出来源：「隐藏用例」
 *   这个产品概念已经不存在了。
 * - 不再展示用例总览条与「N/M 用例通过」：它们唯一的用处是告诉用户平台准备了多少条用例。
 */

export interface ResultPanelProps {
  data: ResultView;
  onClose: () => void;
}

type SubmitView = Extract<ResultView, { kind: 'submit' }>;

/**
 * 通过率百分比；`null` 表示这一段不显示。
 *
 * 三种情况不给：
 * - 通过（AC）：全通过没有调试价值，「已通过 100%」只是一句废话，所以通过态只留判定与耗时；
 * - 编译失败（CE）：一条用例都没跑，`totalCount` 是题目用例总数（分母存在），算出来是 0%，
 *   等于凭空指责用户，说明在编译错误原文里；
 * - 分母为 0。
 */
function passPercent(data: SubmitView): number | null {
  if (data.verdict === 'AC' || data.verdict === 'CE') return null;
  if (data.totalCount <= 0) return null;
  return Math.round((data.passedCount / data.totalCount) * 100);
}

/**
 * 展开明细的那一条用例；都没有就返回 `null`（例如全通过）。
 *
 * `results[]` 里最多只有一条非 AC —— 判题遇到第一个非 AC 就返回，后面的用例根本没跑，
 * 所以「最多展开 8 条未通过用例」那套兜底连同它的提示一起删掉了。
 * `failedCase` 是列表接口形态的兼容回退（列表不返回 `results[]`）。
 */
function failingCase(
  data: SubmitView,
): { result: SubmissionResultVO; index: number | null } | null {
  const index = data.results.findIndex((r) => r.verdict !== 'AC');
  if (index >= 0) return { result: data.results[index], index };
  if (data.failedCase) return { result: data.failedCase, index: null };
  return null;
}

function CloseButton({ onClose }: { onClose: () => void }) {
  return (
    <button
      className="r-close"
      onClick={onClose}
      aria-label="关闭结果"
      title="关闭"
    >
      ×
    </button>
  );
}

function CaseGrid({
  input,
  expected,
  output,
}: {
  input?: string | null;
  expected?: string | null;
  output?: string;
}) {
  // null = 这条明细指向的用例已被删除，输入与期望都查不到了。它与空串不同（空串是这条
  // 用例本来就没有输入），因此要渲染成一个看得见的占位符，而不是留空白让人猜「平台没给」。
  const missing = '—';
  return (
    <div className="r-grid">
      <div className="kv">
        <label>输入</label>
        <code>{input ?? missing}</code>
      </div>
      <div className="kv">
        <label>期望</label>
        <code>{expected ?? missing}</code>
      </div>
      <div className="kv">
        <label>你的输出</label>
        <code>{output ?? ''}</code>
      </div>
    </div>
  );
}

function CompileError({ text }: { text: string }) {
  // 头部判定已经写着「编译错误」，明细里不再重复一遍同名标签——这里要给的就是原文。
  return (
    <div className="r-case fail" data-testid="compile-error">
      <div className="r-grid">
        <div className="kv">
          <code>{text}</code>
        </div>
      </div>
    </div>
  );
}

function timeMeta(timeMs: number): string {
  return timeMs > 0 ? `运行时间 ${timeMs} ms` : '';
}

export default function ResultPanel({ data, onClose }: ResultPanelProps) {
  if (data.kind === 'platform-error') {
    return (
      <div className="result" data-testid="result-panel">
        <div className="r-head">
          <span className="r-verdict sys">平台异常</span>
          <span className="r-meta">这不是你代码的问题</span>
          <CloseButton onClose={onClose} />
        </div>
        <div className="r-platform">{data.message}</div>
      </div>
    );
  }

  const tone =
    data.kind === 'run-single'
      ? isRunAccepted(data.verdict)
        ? 'ac'
        : 'wa'
      : verdictTone(data.verdict);
  const label =
    data.kind === 'run-single'
      ? runVerdictLabel(data.verdict)
      : verdictLabel(data.verdict);
  const percent = data.kind === 'submit' ? passPercent(data) : null;
  const meta =
    data.kind === 'submit'
      ? [
          percent != null ? `已通过 ${percent}% 的用例` : '',
          // 走同一个 >0 守卫：编译失败时一条用例都没跑，timeMs 落库是 0，
          // 直接渲染会印出「运行时间 0 ms」——那是个从没发生过的测量。
          data.timeMs != null ? timeMeta(data.timeMs) : '',
        ]
          .filter(Boolean)
          .join(' · ')
      : timeMeta(data.timeMs);

  const failed = data.kind === 'submit' ? failingCase(data) : null;
  const failBadge = failed ? caseSourceBadge(failed.result.source) : null;

  return (
    <div className="result" data-testid="result-panel">
      <div className="r-head">
        <span className={`r-verdict ${tone}`}>{label}</span>
        {meta && <span className="r-meta">{meta}</span>}
        <CloseButton onClose={onClose} />
      </div>

      {data.compileError && <CompileError text={data.compileError} />}

      {data.kind === 'run-official' && data.cases.length > 0 && (
        <div className="r-cases">
          {data.cases.map((c, i) => (
            <div
              key={i}
              className={`r-case ${c.verdict === 'AC' ? '' : 'fail'}`}
            >
              <span className={`s ${c.verdict === 'AC' ? 'ok' : 'bad'}`}>
                {c.verdict === 'AC' ? '✓' : '✗'}
              </span>{' '}
              用例 {i + 1}
              <CaseGrid
                input={c.input}
                expected={c.expected}
                output={c.actualOutput}
              />
            </div>
          ))}
        </div>
      )}

      {data.kind === 'run-single' && (
        <CaseGrid input={data.input} output={data.output} />
      )}

      {failed && (
        <div className="r-case fail">
          <span className="s bad">✗</span>{' '}
          {failed.index != null
            ? `用例 ${failed.index + 1} 未通过`
            : '用例未通过'}
          {failBadge && (
            <span className="src-badge" data-testid="case-source-badge">
              {failBadge}
            </span>
          )}
          <CaseGrid
            input={failed.result.input}
            expected={failed.result.expected}
            output={failed.result.actualOutput}
          />
        </div>
      )}

      {data.kind === 'run-single' && (
        <div className="r-console">
          <div className="ct">标准错误 stderr（调试打印）</div>
          <pre>{data.stderr}</pre>
        </div>
      )}
    </div>
  );
}
