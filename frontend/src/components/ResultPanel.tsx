import type { FailedCase, RunCase, Verdict } from '../api/types';
import { isAccepted, verdictLabel } from '../lib/verdict';

export interface ResultPanelData {
  kind: 'run' | 'submit';
  verdict: Verdict;
  timeMs?: number;
  memory?: number;
  input?: string;
  expected?: string;
  output?: string;
  passedCount?: number;
  totalCount?: number;
  failedCase?: FailedCase;
  stderr?: string;
  compileError?: string;
  /** mode=official 运行：逐用例结果（存在即表示 official 模式，含空数组） */
  cases?: RunCase[];
}

export interface ResultPanelProps {
  data: ResultPanelData;
  onClose: () => void;
}

function CaseGrid({
  input,
  expected,
  output,
}: {
  input?: string;
  expected?: string;
  output?: string;
}) {
  return (
    <div className="r-grid">
      <div className="kv">
        <label>输入</label>
        <code>{input ?? ''}</code>
      </div>
      <div className="kv">
        <label>期望</label>
        <code>{expected ?? ''}</code>
      </div>
      <div className="kv">
        <label>你的输出</label>
        <code>{output ?? ''}</code>
      </div>
    </div>
  );
}

function buildMeta(data: ResultPanelData): string {
  const parts: string[] = [];
  if (data.kind === 'submit' && data.passedCount != null && data.totalCount != null) {
    parts.push(`${data.passedCount}/${data.totalCount} 用例通过`);
  }
  if (data.timeMs != null) parts.push(`运行时间 ${data.timeMs} ms`);
  if (data.memory != null) parts.push(`内存 ${data.memory} MB`);
  return parts.join(' · ');
}

export default function ResultPanel({ data, onClose }: ResultPanelProps) {
  const ac = isAccepted(data.verdict);
  const meta = buildMeta(data);
  const hasCases = Array.isArray(data.cases);
  const showGrid =
    !hasCases &&
    data.failedCase == null &&
    (data.input != null || data.expected != null || data.output != null);

  return (
    <div className="result" data-testid="result-panel">
      <div className="r-head">
        <span className={`r-verdict ${ac ? 'ac' : 'wa'}`}>
          {verdictLabel(data.verdict)}
        </span>
        {meta && <span className="r-meta">{meta}</span>}
        <button
          className="r-close"
          onClick={onClose}
          aria-label="关闭结果"
          title="关闭"
        >
          ×
        </button>
      </div>

      {data.verdict === 'CE' && data.compileError ? (
        <div className="r-case fail">
          <div className="r-grid">
            <div className="kv">
              <label>编译错误</label>
              <code>{data.compileError}</code>
            </div>
          </div>
        </div>
      ) : null}

      {hasCases ? (
        <div className="r-cases">
          {data.cases!.map((c, i) => (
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
      ) : data.failedCase ? (
        <div className="r-case fail">
          <span className="s bad">✗</span> 用例未通过
          <CaseGrid
            input={data.failedCase.input}
            expected={data.failedCase.expected}
            output={data.failedCase.actualOutput}
          />
        </div>
      ) : showGrid ? (
        <CaseGrid
          input={data.input}
          expected={data.expected}
          output={data.output}
        />
      ) : null}

      {data.kind === 'submit' &&
      data.passedCount != null &&
      data.totalCount != null &&
      !data.failedCase ? (
        <div className="r-case">
          <span className="s ok">✓</span> {data.passedCount}/{data.totalCount}{' '}
          用例通过
        </div>
      ) : null}

      {!hasCases && (
        <div className="r-console">
          <div className="ct">标准错误 stderr（调试打印）</div>
          <pre>{data.stderr ?? ''}</pre>
        </div>
      )}
    </div>
  );
}
