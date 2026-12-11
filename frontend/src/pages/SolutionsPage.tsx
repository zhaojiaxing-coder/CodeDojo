import { useCallback, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { errorMessage, isAborted } from '../api/client';
import {
  createSolution,
  deleteSolution,
  getSolution,
  getSolutionState,
  listSolutions,
  toggleSolutionLike,
  updateSolution,
} from '../api/solutions';
import type {
  SolutionDetail,
  SolutionSaveRequest,
  SolutionSummary,
} from '../api/types';
import AsyncStateBlock from '../components/AsyncStateBlock';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';
import { formatDateTime } from '../lib/format';

const LANGUAGES = ['Java', 'Python', 'Go', 'JavaScript'] as const;

interface EditorState {
  /** null = 新建 */
  id: number | null;
  title: string;
  content: string;
  language: string;
  code: string;
}

function emptyEditor(): EditorState {
  return { id: null, title: '', content: '', language: 'Java', code: '' };
}

/**
 * 题解区：列表 + 正文 + 编辑。
 *
 * 正文是否可见由后端判定（`unlocked`）：没通过这道题时列表只给标题与点赞数，
 * 「通过后可见」的提示也由这个字段驱动，页面不自己猜。
 */
export default function SolutionsPage() {
  const { slug = '' } = useParams();
  const { push } = useToast();

  const [page, setPage] = useState(1);
  const [sort, setSort] = useState<'hot' | 'new'>('hot');
  const [editor, setEditor] = useState<EditorState | null>(null);
  const [saving, setSaving] = useState(false);
  const [expandedId, setExpandedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<SolutionDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const detailEpoch = useRef(0);
  // 点赞后就地改计数；整页 reload 会让列表闪回加载态
  const [likeOverrides, setLikeOverrides] = useState<
    Record<number, { liked: boolean; likeCount: number }>
  >({});
  const [pendingLikes, setPendingLikes] = useState<number[]>([]);

  const loadState = useCallback(
    (signal: AbortSignal) => getSolutionState(slug, signal),
    [slug],
  );
  const stateRes = useResource(loadState);

  const loadList = useCallback(
    (signal: AbortSignal) =>
      listSolutions(slug, { page, size: 10, sort }, signal),
    [slug, page, sort],
  );
  const listRes = useResource(loadList);

  const state = stateRes.data;
  const mine = state?.mine ?? null;

  async function openDetail(id: number) {
    if (expandedId === id) {
      setExpandedId(null);
      setDetail(null);
      return;
    }
    const epoch = ++detailEpoch.current;
    setExpandedId(id);
    setDetail(null);
    setDetailLoading(true);
    try {
      const data = await getSolution(id);
      if (epoch !== detailEpoch.current) return;
      setDetail(data);
    } catch (err) {
      if (epoch !== detailEpoch.current || isAborted(err)) return;
      push(errorMessage(err, '题解加载失败'), 'error');
      setExpandedId(null);
    } finally {
      if (epoch === detailEpoch.current) setDetailLoading(false);
    }
  }

  async function startEdit(id: number) {
    try {
      const data = await getSolution(id);
      setEditor({
        id: data.id,
        title: data.title,
        content: data.content,
        language: data.language ?? 'Java',
        code: data.code ?? '',
      });
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '题解加载失败'), 'error');
    }
  }

  async function submit() {
    if (!editor) return;
    if (!editor.title.trim() || !editor.content.trim()) {
      push('标题和正文不能为空', 'error');
      return;
    }
    const hasCode = editor.code.trim().length > 0;
    const body: SolutionSaveRequest = {
      title: editor.title.trim(),
      content: editor.content,
      language: hasCode ? editor.language : null,
      code: hasCode ? editor.code : null,
    };
    setSaving(true);
    try {
      if (editor.id == null) {
        await createSolution(slug, body);
      } else {
        await updateSolution(editor.id, body);
      }
      setEditor(null);
      setLikeOverrides({});
      stateRes.reload();
      listRes.reload();
      push('已保存', 'info');
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '保存失败'), 'error');
    } finally {
      setSaving(false);
    }
  }

  async function remove(item: SolutionSummary) {
    if (!window.confirm(`删除《${item.title}》？`)) return;
    try {
      await deleteSolution(item.id);
      setExpandedId(null);
      setDetail(null);
      setLikeOverrides({});
      stateRes.reload();
      listRes.reload();
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '删除失败'), 'error');
    }
  }

  async function like(item: SolutionSummary) {
    if (pendingLikes.includes(item.id)) return;
    setPendingLikes((prev) => [...prev, item.id]);
    try {
      const liked = await toggleSolutionLike(item.id);
      const base = likeOverrides[item.id] ?? {
        liked: item.liked,
        likeCount: item.likeCount,
      };
      setLikeOverrides((prev) => ({
        ...prev,
        [item.id]: {
          liked,
          likeCount: Math.max(0, base.likeCount + (liked ? 1 : -1)),
        },
      }));
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '操作失败'), 'error');
    } finally {
      setPendingLikes((prev) => prev.filter((id) => id !== item.id));
    }
  }

  function renderCard(item: SolutionSummary) {
    const view = likeOverrides[item.id] ?? {
      liked: item.liked,
      likeCount: item.likeCount,
    };
    const isMine = mine?.id === item.id;
    const open = expandedId === item.id;

    return (
      <article key={item.id} className="sol-card">
        <div className="sol-card-head">
          <h2 className="sol-title">{item.title}</h2>
          <div className="sol-meta">
            <span>{item.authorName ?? '已注销用户'}</span>
            <span>{formatDateTime(item.createdAt)}</span>
            {item.language && <span className="tag">{item.language}</span>}
          </div>
        </div>

        {!item.unlocked && <p className="sol-locked">通过本题后可阅读正文</p>}

        {item.unlocked && (
          <div className="sol-actions">
            <button type="button" onClick={() => void openDetail(item.id)}>
              {open ? '收起' : '阅读全文'}
            </button>
            <button
              type="button"
              disabled={pendingLikes.includes(item.id)}
              onClick={() => void like(item)}
            >
              {view.liked ? '已赞' : '点赞'} {view.likeCount}
            </button>
            {isMine && (
              <button type="button" onClick={() => void startEdit(item.id)}>
                编辑
              </button>
            )}
            {isMine && (
              <button type="button" onClick={() => void remove(item)}>
                删除
              </button>
            )}
          </div>
        )}

        {open && (
          <div className="sol-body">
            {detailLoading && <p className="sol-locked">加载中…</p>}
            {!detailLoading && detail && detail.id === item.id && (
              <>
                <div className="sol-content">{detail.content}</div>
                {detail.code && <pre className="sol-code">{detail.code}</pre>}
              </>
            )}
          </div>
        )}
      </article>
    );
  }

  return (
    <div className="plist-page">
      <div className="sol-head">
        <div>
          <h1 className="plist-title">题解</h1>
          <p className="plist-sub">
            {state?.questionTitle ?? slug} · 共 {listRes.data?.total ?? 0} 篇
          </p>
        </div>
        <div className="sol-head-actions">
          <Link className="link-pill" to={`/questions/${slug}`}>
            返回题目
          </Link>
          {state?.canWrite && !mine && (
            <button
              type="button"
              className="link-pill"
              onClick={() => setEditor(emptyEditor())}
            >
              写题解
            </button>
          )}
          {mine && (
            <button
              type="button"
              className="link-pill"
              onClick={() => void startEdit(mine.id)}
            >
              编辑我的题解
            </button>
          )}
        </div>
      </div>

      {stateRes.state.status === 'error' && (
        <p className="p-empty">
          题解区状态加载失败：{stateRes.state.message}{' '}
          <button type="button" onClick={stateRes.reload}>
            重试
          </button>
        </p>
      )}

      {editor && (
        <section className="sol-editor">
          <h2 className="sol-title">
            {editor.id == null ? '写题解' : '编辑题解'}
          </h2>
          <input
            className="sol-input"
            placeholder="标题：一句话说清思路"
            value={editor.title}
            maxLength={128}
            onChange={(e) => setEditor({ ...editor, title: e.target.value })}
          />
          <textarea
            className="sol-textarea"
            rows={10}
            placeholder="正文（按原文展示，支持 Markdown 记号）"
            value={editor.content}
            maxLength={20000}
            onChange={(e) => setEditor({ ...editor, content: e.target.value })}
          />
          <div className="sol-code-row">
            <select
              className="sol-select"
              value={editor.language}
              onChange={(e) =>
                setEditor({ ...editor, language: e.target.value })
              }
            >
              {LANGUAGES.map((lang) => (
                <option key={lang} value={lang}>
                  {lang}
                </option>
              ))}
            </select>
            <textarea
              className="sol-textarea"
              rows={6}
              placeholder="代码片段（可选）"
              value={editor.code}
              maxLength={20000}
              onChange={(e) => setEditor({ ...editor, code: e.target.value })}
            />
          </div>
          <div className="sol-actions">
            <button
              type="button"
              disabled={saving}
              onClick={() => void submit()}
            >
              {saving ? '保存中…' : '保存'}
            </button>
            <button type="button" onClick={() => setEditor(null)}>
              取消
            </button>
          </div>
        </section>
      )}

      <div className="sol-sort">
        <button
          type="button"
          className={sort === 'hot' ? 'active' : undefined}
          onClick={() => {
            setSort('hot');
            setPage(1);
          }}
        >
          最热
        </button>
        <button
          type="button"
          className={sort === 'new' ? 'active' : undefined}
          onClick={() => {
            setSort('new');
            setPage(1);
          }}
        >
          最新
        </button>
      </div>

      <AsyncStateBlock
        state={listRes.state}
        errorLabel="题解加载失败"
        empty="还没有题解。通过这道题后，你可以写第一篇。"
        isEmpty={(data) => data.records.length === 0}
      >
        {(data) => (
          <div className="sol-list">{data.records.map(renderCard)}</div>
        )}
      </AsyncStateBlock>

      {listRes.data && listRes.data.total > listRes.data.size && (
        <div className="pagination">
          <button
            type="button"
            disabled={page <= 1}
            onClick={() => setPage((p) => Math.max(1, p - 1))}
          >
            上一页
          </button>
          <span>
            第 {page} /{' '}
            {Math.max(1, Math.ceil(listRes.data.total / listRes.data.size))} 页
          </span>
          <button
            type="button"
            disabled={page * listRes.data.size >= listRes.data.total}
            onClick={() => setPage((p) => p + 1)}
          >
            下一页
          </button>
        </div>
      )}
    </div>
  );
}
