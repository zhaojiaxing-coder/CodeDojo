import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import {
  getDraft,
  getQuestion,
  listQuestions,
  saveDraft,
  toggleFavorite,
} from '../api/questions';
import { listSubmissions, runQuestion, submitQuestion } from '../api/submissions';
import type {
  QuestionDetail,
  QuestionStatus,
  QuestionSummary,
  SubmissionSummary,
} from '../api/types';
import AddToListButton from '../components/AddToListButton';
import CasePanel from '../components/CasePanel';
import DifficultyBadge from '../components/DifficultyBadge';
import MonacoEditor from '../components/MonacoEditor';
import ResultPanel from '../components/ResultPanel';
import type { ResultPanelData } from '../components/ResultPanel';
import StarButton from '../components/StarButton';
import StatusBadge from '../components/StatusBadge';
import { useToast } from '../components/Toast';
import { useDragResize } from '../hooks/useDragResize';
import { useSubmit } from '../hooks/useSubmit';
import {
  LANGUAGES,
  LANGUAGE_LABELS,
  fetchLanguageTemplates,
  monacoLang,
  templateFor,
  type Language,
} from '../lib/languages';
import { verdictLabel } from '../lib/verdict';

interface Neighbors {
  prev?: QuestionSummary;
  next?: QuestionSummary;
}

export default function ProblemDetailPage() {
  const { slug = '' } = useParams();
  const navigate = useNavigate();
  const { push } = useToast();
  const rightRef = useRef<HTMLDivElement>(null);
  const { height, collapsed, onSplitterMouseDown } = useDragResize(rightRef);

  const [question, setQuestion] = useState<QuestionDetail | null>(null);
  const [code, setCode] = useState('');
  const [input, setInput] = useState('');
  const [result, setResult] = useState<ResultPanelData | null>(null);
  const [favorite, setFavorite] = useState(false);
  const [status, setStatus] = useState<QuestionStatus>('todo');
  const [running, setRunning] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [neighbors, setNeighbors] = useState<Neighbors>({});
  const [subHistory, setSubHistory] = useState<SubmissionSummary[]>([]);
  const [draftReady, setDraftReady] = useState(false);
  const [savingDraft, setSavingDraft] = useState(false);
  const [language, setLanguage] = useState<Language>('java');
  const [langTemplates, setLangTemplates] = useState<Record<string, string>>({});
  const lastSavedRef = useRef<string | null>(null);
  const modifiedRef = useRef(false);
  const defaultInputRef = useRef('');
  const { state: submitState, start: startPoll } = useSubmit();

  // 加载题目详情（含草稿回填）
  useEffect(() => {
    let cancelled = false;
    setResult(null);
    setSubmitting(false);
    setDraftReady(false);
    setLanguage('java');
    getQuestion(slug)
      .then(async (q) => {
        if (cancelled) return;
        let initialCode = q.mainTemplate ?? '';
        let hasDraft = false;
        try {
          const draft = await getDraft(slug, 'java');
          if (!cancelled && draft != null) {
            initialCode = draft;
            hasDraft = true;
          }
        } catch {
          /* 草稿读取失败则回退到模板 */
        }
        if (cancelled) return;
        setQuestion(q);
        setCode(initialCode);
        lastSavedRef.current = initialCode;
        modifiedRef.current = hasDraft;
        setDraftReady(true);
        setFavorite(q.favorite);
        setStatus(q.status);
        const defaultInput = q.examples?.[0]?.input ?? '';
        defaultInputRef.current = defaultInput;
        setInput(defaultInput);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        push(err instanceof Error ? err.message : '题目加载失败', 'error');
        navigate('/questions');
      });
    return () => {
      cancelled = true;
    };
  }, [slug, push, navigate]);

  // 语言模板从后端拉取（GET /api/languages，加语言只改后端）
  useEffect(() => {
    let cancelled = false;
    fetchLanguageTemplates()
      .then((t) => {
        if (!cancelled) setLangTemplates(t);
      })
      .catch(() => {
        /* 拉取失败则模板为空，不影响使用 */
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // 草稿自动保存（防抖 1.5s）
  useEffect(() => {
    if (!draftReady || !question) return;
    if (code === lastSavedRef.current) return;
    const timer = window.setTimeout(async () => {
      setSavingDraft(true);
      try {
        await saveDraft(slug, code, language);
        lastSavedRef.current = code;
      } catch {
        /* 自动保存失败静默，下次编辑时重试 */
      } finally {
        setSavingDraft(false);
      }
    }, 1500);
    return () => window.clearTimeout(timer);
  }, [code, draftReady, slug, question, language]);

  // 加载该题提交历史
  useEffect(() => {
    let cancelled = false;
    listSubmissions(slug)
      .then((res) => {
        if (!cancelled) setSubHistory(res ?? []);
      })
      .catch(() => {
        /* 非关键，静默失败 */
      });
    return () => {
      cancelled = true;
    };
  }, [slug]);

  // 加载有序题号列表，用于上一题/下一题
  useEffect(() => {
    let cancelled = false;
    listQuestions({ page: 1, size: 500, sort: 'frontendId' })
      .then((res) => {
        if (cancelled) return;
        const list = res.records ?? [];
        const idx = list.findIndex((q) => q.slug === slug);
        if (idx >= 0) {
          setNeighbors({
            prev: idx > 0 ? list[idx - 1] : undefined,
            next: idx < list.length - 1 ? list[idx + 1] : undefined,
          });
        }
      })
      .catch(() => {
        /* 上一题/下一题非关键，静默失败 */
      });
    return () => {
      cancelled = true;
    };
  }, [slug]);

  function handleCodeChange(value: string) {
    modifiedRef.current = true;
    setCode(value);
  }

  function handleLanguageChange(next: Language) {
    if (next === language) return;
    const mainTemplate = question?.mainTemplate ?? '';
    let cancelled = false;
    const nextTemplate = templateFor(next, mainTemplate, langTemplates);
    setLanguage(next);
    setCode(nextTemplate);
    lastSavedRef.current = nextTemplate;
    modifiedRef.current = false;
    void getDraft(slug, next).then((draft) => {
      if (!cancelled && draft != null) {
        setCode(draft);
        lastSavedRef.current = draft;
        modifiedRef.current = true;
      }
    }).catch(() => undefined);
  }

  async function handleRun() {
    if (running || submitting) return;
    setRunning(true);
    setResult(null);
    try {
      // 用户改过测试用例输入框 → 单输入调试；否则跑官方示例
      const customInput = input !== defaultInputRef.current;
      const r = await runQuestion(slug, {
        code,
        language,
        mode: customInput ? 'single' : 'official',
        input: customInput ? input : undefined,
      });
      if (customInput) {
        setResult({
          kind: 'run',
          verdict: r.verdict,
          timeMs: r.timeMs,
          input,
          output: r.stdout,
          stderr: r.stderr,
          compileError: r.compileError,
        });
      } else {
        setResult({
          kind: 'run',
          verdict: r.verdict,
          timeMs: r.timeMs,
          cases: r.cases ?? [],
          compileError: r.compileError,
        });
      }
    } catch (err) {
      push(err instanceof Error ? err.message : '运行失败', 'error');
    } finally {
      setRunning(false);
    }
  }

  async function handleSubmit() {
    if (running || submitting) return;
    setSubmitting(true);
    setResult(null);
    try {
      const id = await submitQuestion(slug, code, language);
      startPoll(id);
    } catch (err) {
      setSubmitting(false);
      push(err instanceof Error ? err.message : '提交失败', 'error');
    }
  }

  // 轮询结束后渲染结果并更新做题状态
  useEffect(() => {
    if (submitState.phase === 'done') {
      setSubmitting(false);
      const s = submitState.submission;
      setResult({
        kind: 'submit',
        verdict: s.verdict ?? 'SYSTEM_ERROR',
        timeMs: s.timeMs,
        memory: s.memory,
        passedCount: s.passedCount,
        totalCount: s.totalCount,
        failedCase: s.failedCase,
        stderr: s.stderr,
        compileError: s.compileError,
      });
      if (s.verdict === 'AC') {
        setStatus('solved');
      } else {
        setStatus((prev) => (prev === 'solved' ? 'solved' : 'tried'));
      }
    } else if (submitState.phase === 'error') {
      setSubmitting(false);
      push(submitState.message, 'error');
    }
  }, [submitState, push]);

  // 快捷键：⌘↵ 运行 / ⌘⇧↵ 提交（不显示在 UI）
  const runRef = useRef<() => void>(() => {});
  const submitRef = useRef<() => void>(() => {});
  useEffect(() => {
    runRef.current = handleRun;
    submitRef.current = handleSubmit;
  });
  useEffect(() => {
    function onKeyDown(e: KeyboardEvent) {
      const mod = e.metaKey || e.ctrlKey;
      if (mod && e.key === 'Enter') {
        e.preventDefault();
        if (e.shiftKey) submitRef.current();
        else runRef.current();
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  async function handleToggleFav() {
    if (!question) return;
    try {
      await toggleFavorite(question.id);
      setFavorite((f) => !f);
    } catch (err) {
      push(err instanceof Error ? err.message : '操作失败', 'error');
    }
  }

  if (!question) {
    return <div className="loading">加载中…</div>;
  }

  const pending = (submitting || submitState.phase === 'running') && !result;

  return (
    <div className="wrap">
      <div className="left">
        <div className="stmt">
          <div className="title-row">
            <h1>
              {question.frontendId ? `${question.frontendId}. ` : ''}{question.title}
            </h1>
            <div className="title-actions">
              <StarButton favorited={favorite} onToggle={handleToggleFav} />
              <AddToListButton variant="pill" questionId={question.id} />
            </div>
          </div>

          <div className="chips">
            <StatusBadge status={status} />
            <DifficultyBadge difficulty={question.difficulty} />
            <span className="freq">🔥 {question.frequency}</span>
            {question.tags.map((t) => (
              <span
                key={t}
                className="tag"
                onClick={() => navigate(`/questions?tag=${encodeURIComponent(t)}`)}
              >
                {t}
              </span>
            ))}
          </div>

          <div className="section">
            <h3>题目描述</h3>
            {question.contentHtml ? (
              <div
                className="problem-html"
                dangerouslySetInnerHTML={{ __html: question.contentHtml }}
              />
            ) : (
              <p>（暂无题目描述）</p>
            )}
          </div>

          {(question.inputFormat || question.outputFormat) && (
            <div className="section">
              {question.inputFormat && (
                <>
                  <h3>输入格式</h3>
                  <div
                    className="io"
                    dangerouslySetInnerHTML={{ __html: question.inputFormat }}
                  />
                </>
              )}
              {question.outputFormat && (
                <>
                  <h3>输出格式</h3>
                  <div
                    className="io"
                    dangerouslySetInnerHTML={{ __html: question.outputFormat }}
                  />
                </>
              )}
            </div>
          )}

          {question.examples && question.examples.length > 0 && (
            <div className="section">
              {question.examples.map((ex, i) => (
                <div key={i}>
                  <h3>示例 {i + 1}</h3>
                  <pre className="example">
                    {`输入：${ex.input}\n输出：${ex.output}${
                      ex.explanation ? `\n解释：${ex.explanation}` : ''
                    }`}
                  </pre>
                </div>
              ))}
            </div>
          )}

          {/* 力扣中文原题：蓝色超链接，放在示例下面 */}
          <div className="section">
            <a
              href={`https://leetcode.cn/problems/${question.slug}/`}
              target="_blank"
              rel="noopener noreferrer"
              style={{ color: '#0a84ff', textDecoration: 'underline', fontSize: '14px' }}
            >
              力扣中文原题
            </a>
          </div>

          {subHistory.length > 0 && (
            <div className="section">
              <h3>提交历史</h3>
              {subHistory.map((s) => (
                <div
                  key={s.id}
                  className={`sub-history-item ${s.verdict === 'AC' ? 'ok' : 'bad'}`}
                >
                  <span className="s">{verdictLabel(s.verdict)}</span>
                  <span className="r-meta">
                    {s.timeMs} ms · {s.memory} MB · {s.createdAt}
                  </span>
                </div>
              ))}
            </div>
          )}

          <div className="prevnext">
            <button
              disabled={!neighbors.prev}
              onClick={() => neighbors.prev && navigate(`/questions/${neighbors.prev.slug}`)}
            >
              ← 上一题
            </button>
            <button
              disabled={!neighbors.next}
              onClick={() => neighbors.next && navigate(`/questions/${neighbors.next.slug}`)}
            >
              下一题 →
            </button>
          </div>
        </div>
      </div>

      <div className="right" ref={rightRef}>
        <div className="toolbar">
          <select
            className="lang-select"
            value={language}
            aria-label="编程语言"
            onChange={(e) => handleLanguageChange(e.target.value as Language)}
          >
            {LANGUAGES.map((l) => (
              <option key={l} value={l}>
                {LANGUAGE_LABELS[l]}
              </option>
            ))}
          </select>
          <span className="spacer" />
          <span className="hint">{savingDraft ? '保存中…' : '已自动保存'}</span>
        </div>

        <div className="editor-wrap">
          <div className="editor">
            <MonacoEditor
              value={code}
              onChange={handleCodeChange}
              language={monacoLang(language)}
            />
            <div className="editor-actions">
              <button
                className="btn btn-run"
                disabled={running || submitting}
                onClick={handleRun}
              >
                运行
              </button>
              <button
                className="btn btn-submit"
                disabled={running || submitting}
                onClick={handleSubmit}
              >
                {submitting ? '判题中…' : '提交'}
              </button>
            </div>
          </div>

          {result ? (
            <ResultPanel data={result} onClose={() => setResult(null)} />
          ) : pending ? (
            <div className="result">
              <div className="r-head">
                <span className="r-verdict wa">判题中…</span>
                <span className="r-meta">提交已排队，正在判题</span>
              </div>
            </div>
          ) : null}
        </div>

        <div
          className="splitter"
          onMouseDown={onSplitterMouseDown}
          title="拖动调整高度"
        />
        <CasePanel
          height={height}
          collapsed={collapsed}
          input={input}
          onInputChange={setInput}
        />
      </div>
    </div>
  );
}
