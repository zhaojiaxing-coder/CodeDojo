import type { SubmissionResultVO } from '../api/types';
import type { ResultView } from '../lib/resultView';
import {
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
 */

export interface ResultPanelProps {
  data: ResultView;
  onClose: () => void;
}

/** 一次判题最多内联展开多少个未通过用例的明细，避免 50 个用例把面板刷屏 */
const MAX_INLINE_CASES = 8;

/**
 * 选出要展开明细的用例：只要未通过的，最多 `MAX_INLINE_CASES` 个。
 *
 * 全通过时返回空数组（面板上方的总览条已经说明了结果）。
 */
function shownCases(
  results: SubmissionResultVO[],
): Array<{ result: SubmissionResultVO; index: number }> {
  return results
    .map((result, index) => ({ result, index }))
    .filter(({ result }) => result.verdict !== 'AC')
    .slice(0, MAX_INLINE_CASES);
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
  // null = 后端刻意不下发（隐藏用例）；空串 = 这条用例的输入本来就是空。两者不能都渲染成空白。
  const hidden = '（隐藏用例，不提供输入与期望输出）';
  return (
    <div className="r-grid">
      <div className="kv">
        <label>输入</label>
        <code>{input ?? hidden}</code>
      </div>
      <div className="kv">
        <label>期望</label>
        <code>{expected ?? hidden}</code>
      </div>
      <div className="kv">
        <label>你的输出</label>
        <code>{output ?? ''}</code>
      </div>
    </div>
  );
}

function CompileError({ text }: { text: string }) {
  return (
    <div className="r-case fail" data-testid="compile-error">
      <div className="r-grid">
        <div className="kv">
          <label>编译错误</label>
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
  const meta =
    data.kind === 'submit'
      ? [
          data.totalCount > 0
            ? `${data.passedCount}/${data.totalCount} 用例通过`
            : '',
          data.timeMs != null ? `运行时间 ${data.timeMs} ms` : '',
        ]
          .filter(Boolean)
          .join(' · ')
      : timeMeta(data.timeMs);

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

      {data.kind === 'submit' && data.results.length > 0 && (
        <>
          {/* 全部用例的通过/失败总览：后端本来就返回 results[]，原来只用到了第一个失败用例 */}
          <div className="r-case-strip" data-testid="case-strip">
            {data.results.map((r, i) => (
              <span
                key={r.judgeCaseId ?? i}
                className={`case-chip ${r.verdict === 'AC' ? 'ok' : 'bad'}`}
                title={`用例 ${i + 1}：${verdictLabel(r.verdict)}`}
              >
                {i + 1} {r.verdict === 'AC' ? '✓' : '✗'}
              </span>
            ))}
          </div>

          <div className="r-cases">
            {shownCases(data.results).map(({ result, index }) => (
              <div key={result.judgeCaseId ?? index} className="r-case fail">
                <span className="s bad">✗</span> 用例 {index + 1} 未通过
                <CaseGrid
                  input={result.input}
                  expected={result.expected}
                  output={result.actualOutput}
                />
              </div>
            ))}
          </div>

          {data.results.length > MAX_INLINE_CASES &&
            data.results.some((r) => r.verdict !== 'AC') && (
              <div className="r-meta">
                共 {data.results.length} 个用例，只展开前 {MAX_INLINE_CASES}{' '}
                个未通过的明细
              </div>
            )}
        </>
      )}

      {/* 兼容 results 为空的形态（列表接口 / 旧数据）：退回只展示首个失败用例 */}
      {data.kind === 'submit' &&
        data.results.length === 0 &&
        data.failedCase && (
          <div className="r-case fail">
            <span className="s bad">✗</span> 用例未通过
            <CaseGrid
              input={data.failedCase.input}
              expected={data.failedCase.expected}
              output={data.failedCase.actualOutput}
            />
          </div>
        )}

      {data.kind === 'submit' && !data.failedCase && data.totalCount > 0 && (
        <div className="r-case">
          <span className={`s ${tone === 'ac' ? 'ok' : 'bad'}`}>
            {tone === 'ac' ? '✓' : '✗'}
          </span>{' '}
          {data.passedCount}/{data.totalCount} 用例通过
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
