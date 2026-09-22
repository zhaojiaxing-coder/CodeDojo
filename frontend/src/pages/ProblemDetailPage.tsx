import { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { listSubmissions } from '../api/submissions';
import CasePanel from '../components/CasePanel';
import MonacoEditor from '../components/MonacoEditor';
import ProblemStatement from '../components/ProblemStatement';
import ResultPanel from '../components/ResultPanel';
import { DRAFT_SAVE_LABEL, useCodeWorkspace } from '../hooks/useCodeWorkspace';
import { useDragResize } from '../hooks/useDragResize';
import { useFavorite } from '../hooks/useFavorite';
import { useJudge } from '../hooks/useJudge';
import { useProblemDetail } from '../hooks/useProblemDetail';
import { useResource } from '../hooks/useResource';
import { LANGUAGES, LANGUAGE_LABELS, monacoLang } from '../lib/languages';
import type { Language } from '../lib/languages';
import { useToast } from '../hooks/useToast';

/** 后端约定：只有 `convert_status = 'ok'` 的题目可以判题 */
const CONVERT_OK = 'ok';

/**
 * 题目详情页：只做布局与编排。
 *
 * 重构前它是 515 行、13 个 `useState` + 4 个 `useRef` + 8 个 `useEffect`，
 * 同时承担题面渲染、提交历史、相邻题、编辑器、草稿、判题、结果面板七件事，
 * 其中还夹着死代码（只写不读的 `modifiedRef`、在事件处理器里永不置 true 的
 * `cancelled` 守卫）和「用 state 当互斥锁」的竞态。
 *
 * 现在每一件事都有归属：
 * - 题目与相邻题 → `useProblemDetail`
 * - 列表类数据 → `useResource`
 * - 代码与草稿 → `useCodeWorkspace`
 * - 运行/提交/轮询 → `useJudge`
 * - 收藏 → `useFavorite`
 * - 面板高度 → `useDragResize`
 * - 渲染 → `ProblemStatement` / `MonacoEditor` / `ResultPanel` / `CasePanel`
 */
export default function ProblemDetailPage() {
  const { slug = '' } = useParams();
  const navigate = useNavigate();
  const { push } = useToast();
  const rightRef = useRef<HTMLDivElement>(null);
  const drag = useDragResize(rightRef);

  const { question, neighbors, loading, error, reload, setStatus } =
    useProblemDetail(slug);

  const workspace = useCodeWorkspace({
    slug,
    mainTemplate: question?.mainTemplate ?? '',
    enabled: question != null,
    onSaveError: (message) => push(message, 'error'),
  });

  const loadHistory = useCallback(
    (signal: AbortSignal) => listSubmissions(slug, signal),
    [slug],
  );
  // 提交历史是非关键信息：拉不到就不显示，不该打挂整页
  const history = useResource(loadHistory, { fallback: [] });
  /** 稳定别名：effect 依赖它可以精确表达「只在需要时重新拉历史」 */
  const reloadHistory = history.reload;

  const judge = useJudge(slug);
  const favorite = useFavorite(question?.id ?? 0, question?.favorite ?? false, {
    onError: (message) => push(message, 'error'),
  });

  /**
   * 测试用例输入：默认是该题第一个示例，用户改过就记在 `inputOverride` 里。
   * 完全派生（而不是「useEffect + ref 同步」）——原实现靠一个 ref 和一份 state
   * 互相追平，谁先谁后取决于 effect 时序，这正是「改没改过输入 → 走单输入还是官方模式」
   * 判断不稳定的根源。
   */
  const [inputOverride, setInputOverride] = useState<string | null>(null);
  const exampleInput = question?.examples?.[0]?.input ?? '';
  const input = inputOverride ?? exampleInput;
  /** 用户改过输入框 → 走单输入调试；否则跑官方示例 */
  const customInput = inputOverride != null && inputOverride !== exampleInput;

  // 提交出结果后同步做题状态（不再为了一个状态重新拉一次详情）
  const handledSubmissionRef = useRef<number | null>(null);

  /**
   * 换题：清掉只属于上一题的页面状态。`useJudge(slug)` 负责作废在途判题，这里管本页自己
   * 持有的部分——inputOverride 残留会让新题输入框装着上一题的数据，并且 customInput
   * 因此为真、「运行」悄悄从官方示例降级成单输入调试。
   */
  useEffect(() => {
    setInputOverride(null);
    handledSubmissionRef.current = null;
  }, [slug]);

  const { phase, result, submissionId } = judge.state;
  useEffect(() => {
    if (phase !== 'done' || result?.kind !== 'submit') return;
    if (submissionId != null && handledSubmissionRef.current === submissionId) {
      return;
    }
    handledSubmissionRef.current = submissionId;
    // 左栏的提交历史此前从不刷新：交完看不到这次记录，得刷新页面才出现
    reloadHistory();
    if (result.verdict === 'AC') {
      setStatus('solved');
    } else if (question?.status !== 'solved') {
      setStatus('tried');
    }
  }, [phase, result, submissionId, question?.status, setStatus, reloadHistory]);

  const runnable = question != null && question.convertStatus === CONVERT_OK;

  const handleRun = useCallback(() => {
    if (judge.busy) return;
    void judge.run({
      slug,
      code: workspace.code,
      language: workspace.language,
      mode: customInput ? 'single' : 'official',
      input,
    });
  }, [judge, slug, workspace.code, workspace.language, customInput, input]);

  const handleSubmit = useCallback(() => {
    if (judge.busy || !runnable) return;
    void judge.submit({
      slug,
      code: workspace.code,
      language: workspace.language,
    });
  }, [judge, runnable, slug, workspace.code, workspace.language]);

  // 快捷键 ⌘↵ 运行 / ⌘⇧↵ 提交。监听器只注册一次，用 ref 转发「最新一次渲染的 handler」；
  // 并发互斥由 useJudge 内部的 ref 锁保证，不再依赖 state（那正是原来漏掉的竞态）。
  const runRef = useRef(handleRun);
  const submitRef = useRef(handleSubmit);
  useEffect(() => {
    runRef.current = handleRun;
    submitRef.current = handleSubmit;
  });
  useEffect(() => {
    function onKeyDown(e: KeyboardEvent) {
      const isModifier = e.metaKey || e.ctrlKey;
      if (isModifier && e.key === 'Enter') {
        e.preventDefault();
        if (e.shiftKey) submitRef.current();
        else runRef.current();
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  if (loading && !question) {
    return <div className="loading">加载中…</div>;
  }

  if (!question) {
    return (
      <div className="loading">
        <p>{error ?? '题目加载失败'}</p>
        <button type="button" className="btn" onClick={reload}>
          重试
        </button>
      </div>
    );
  }

  const pending = phase === 'submitting' || phase === 'polling';

  return (
    <div className="wrap">
      <div className="left">
        <ProblemStatement
          question={question}
          status={question.status}
          favorite={favorite.favorite}
          onToggleFavorite={() => void favorite.toggle()}
          neighbors={neighbors}
          history={history.data ?? []}
          onNavigate={(next) => void navigate(`/questions/${next}`)}
          onFilterTag={(tag) =>
            void navigate(`/questions?tag=${encodeURIComponent(tag)}`)
          }
        />
      </div>

      <div className="right" ref={rightRef}>
        <div className="toolbar">
          <select
            className="lang-select"
            value={workspace.language}
            aria-label="编程语言"
            onChange={(e) =>
              void workspace.changeLanguage(e.target.value as Language)
            }
          >
            {LANGUAGES.map((l) => (
              <option key={l} value={l}>
                {LANGUAGE_LABELS[l]}
              </option>
            ))}
          </select>
          <span className="spacer" />
          <span
            className={`hint${workspace.saveState === 'error' ? ' hint-error' : ''}`}
            role={workspace.saveState === 'error' ? 'alert' : undefined}
          >
            {DRAFT_SAVE_LABEL[workspace.saveState]}
          </span>
        </div>

        <div className="editor-wrap">
          <div className="editor">
            <MonacoEditor
              value={workspace.code}
              onChange={workspace.setCode}
              language={monacoLang(workspace.language)}
            />
            <div className="editor-actions">
              <button
                type="button"
                className="btn btn-run"
                disabled={judge.busy}
                onClick={handleRun}
              >
                运行
              </button>
              <button
                type="button"
                className="btn btn-submit"
                disabled={judge.busy || !runnable}
                title={
                  runnable ? undefined : '该题目尚未通过转换校验，暂时无法判题'
                }
                onClick={handleSubmit}
              >
                {pending ? '判题中…' : '提交'}
              </button>
            </div>
          </div>

          {!runnable && (
            <div className="r-platform">
              该题目尚未通过转换校验，暂时无法提交判题；「运行」仍可用于调试。
            </div>
          )}

          {judge.state.abandonedSubmissionId != null && (
            <div className="r-meta">
              提交 #{judge.state.abandonedSubmissionId}{' '}
              仍在服务端判题，最终判定可在「提交记录」查看。
            </div>
          )}

          {result ? (
            <ResultPanel data={result} onClose={judge.dismissResult} />
          ) : pending ? (
            <div className="result">
              <div className="r-head">
                <span className="r-verdict pending">判题中…</span>
                <span className="r-meta">提交已排队，正在判题</span>
              </div>
            </div>
          ) : null}
        </div>

        <div
          className="splitter"
          role="separator"
          aria-orientation="horizontal"
          aria-label="调整测试用例面板高度"
          aria-valuenow={drag.height}
          aria-valuemin={0}
          aria-valuemax={drag.max}
          tabIndex={0}
          onMouseDown={drag.onSplitterMouseDown}
          onKeyDown={drag.onSplitterKeyDown}
          title="拖动调整高度（方向键微调，Enter 收起/展开）"
        />
        <CasePanel
          height={drag.height}
          collapsed={drag.collapsed}
          input={input}
          onInputChange={setInputOverride}
          onRestore={drag.toggle}
        />
      </div>
    </div>
  );
}
