import { useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import {
  getRandomQuestion,
  listQuestions,
  listTags,
  toggleFavorite,
} from '../api/questions';
import type { QuestionStatus, QuestionSummary, TagItem } from '../api/types';
import AddToListButton from '../components/AddToListButton';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import StarButton from '../components/StarButton';
import { useToast } from '../components/Toast';

const PAGE_SIZE = 20;

/** 面试常见标签白名单，筛选下拉只显示这些 */
const COMMON_TAGS = [
  '数组', '字符串', '哈希表', '链表', '二叉树', '二分查找', '双指针',
  '滑动窗口', '动态规划', '贪心', '回溯', '栈', '堆（优先队列）', '排序',
  '深度优先搜索', '广度优先搜索', '数学', '位运算', '前缀和', '矩阵',
];

function isStatus(v: string): v is QuestionStatus {
  return v === 'todo' || v === 'tried' || v === 'solved';
}

export default function ProblemListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const { push } = useToast();

  const page = Math.max(1, Number(searchParams.get('page') ?? '1'));
  const search = searchParams.get('search') ?? '';
  const difficultyParam = searchParams.get('difficulty') ?? '';
  const difficulty =
    difficultyParam === '1' || difficultyParam === '2' || difficultyParam === '3'
      ? Number(difficultyParam)
      : null;
  const tag = searchParams.get('tag') ?? '';
  const statusParam = searchParams.get('status') ?? '';
  const status = isStatus(statusParam) ? statusParam : null;
  const sort = searchParams.get('sort') === 'frontendId' ? 'frontendId' : 'frequency';

  const [rows, setRows] = useState<QuestionSummary[]>([]);
  const [total, setTotal] = useState(0);
  const [tags, setTags] = useState<TagItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchInput, setSearchInput] = useState(search);
  const [randomStatus, setRandomStatus] = useState('');
  const [randomLoading, setRandomLoading] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    listQuestions({
      page,
      size: PAGE_SIZE,
      difficulty,
      tag: tag || null,
      search: search || null,
      status,
      sort,
    })
      .then((res) => {
        if (cancelled) return;
        setRows(res.records ?? []);
        setTotal(res.total ?? 0);
      })
      .catch((err: unknown) => {
        if (!cancelled) push(err instanceof Error ? err.message : '加载失败', 'error');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [page, difficulty, tag, search, status, sort, push]);

  useEffect(() => {
    listTags()
      .then(setTags)
      .catch(() => setTags([]));
  }, []);

  function patch(next: Record<string, string | null>) {
    const params = new URLSearchParams(searchParams);
    for (const [key, value] of Object.entries(next)) {
      if (value == null || value === '') params.delete(key);
      else params.set(key, value);
    }
    // 筛选项变化时回到第一页
    params.delete('page');
    setSearchParams(params);
  }

  async function handleToggleFav(q: QuestionSummary) {
    try {
      await toggleFavorite(q.id);
      setRows((prev) =>
        prev.map((x) => (x.id === q.id ? { ...x, favorite: !x.favorite } : x)),
      );
    } catch (err) {
      push(err instanceof Error ? err.message : '操作失败', 'error');
    }
  }

  async function handleRandom() {
    setRandomLoading(true);
    try {
      const q = await getRandomQuestion({
        status: isStatus(randomStatus) ? randomStatus : null,
      });
      navigate(`/questions/${q.slug}`);
    } catch (err) {
      push(err instanceof Error ? err.message : '抽取失败', 'error');
    } finally {
      setRandomLoading(false);
    }
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="plist-page">
      <h1 className="plist-title">题库</h1>
      <p className="plist-sub">共 {total} 道题 · 按面试频次排序，先刷高频</p>

      <div className="plist-actions">
        <button
          className="btn-random"
          type="button"
          disabled={randomLoading}
          onClick={handleRandom}
        >
          {randomLoading ? '抽取中…' : '🎲 随机一题'}
        </button>
        <select
          value={randomStatus}
          aria-label="随机一题状态过滤"
          onChange={(e) => setRandomStatus(e.target.value)}
        >
          <option value="">全部状态</option>
          <option value="todo">未做</option>
          <option value="tried">尝试过</option>
          <option value="solved">已解决</option>
        </select>
      </div>

      <div className="plist-toolbar">
        <input
          placeholder="搜索题目 / 标签 …"
          value={searchInput}
          onChange={(e) => setSearchInput(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') patch({ search: searchInput.trim() || null });
          }}
        />
        <select
          value={difficultyParam}
          aria-label="难度筛选"
          onChange={(e) => patch({ difficulty: e.target.value || null })}
        >
          <option value="">全部难度</option>
          <option value="1">简单</option>
          <option value="2">中等</option>
          <option value="3">困难</option>
        </select>
        <select
          value={tag}
          aria-label="标签筛选"
          onChange={(e) => patch({ tag: e.target.value || null })}
        >
          <option value="">全部标签</option>
          {tags
            .filter((t) => COMMON_TAGS.includes(t.name))
            .sort((a, b) => (b.count ?? 0) - (a.count ?? 0))
            .map((t) => (
            <option key={t.slug} value={t.slug}>
              {t.name} ({t.count ?? 0})
            </option>
          ))}
        </select>
        <select
          value={statusParam}
          aria-label="状态筛选"
          onChange={(e) => patch({ status: e.target.value || null })}
        >
          <option value="">全部状态</option>
          <option value="todo">未做</option>
          <option value="tried">尝试过</option>
          <option value="solved">已解决</option>
        </select>
        <select
          value={sort}
          aria-label="排序"
          onChange={(e) => patch({ sort: e.target.value || 'frequency' })}
        >
          <option value="frequency">按频次</option>
          <option value="frontendId">按题号</option>
        </select>
      </div>

      <div className="p-table">
        <div className="p-head">
          <span>状态</span>
          <span>题目</span>
          <span>难度</span>
          <span>频次</span>
          <span style={{ textAlign: 'right' }}>标签</span>
          <span />
        </div>

        {loading ? (
          <div className="p-empty">加载中…</div>
        ) : rows.length === 0 ? (
          <div className="p-empty">没有匹配的题目</div>
        ) : (
          rows.map((q) => (
            <Link key={q.id} to={`/questions/${q.slug}`} className="p-row">
              <StatusBadge status={q.status} />
              <div className="p-title">
                <span className="p-id">{q.frontendId ? `${q.frontendId}.` : ''}</span> {q.title}
              </div>
              <DifficultyBadge difficulty={q.difficulty} />
              <span className="freq">🔥 {q.heat ?? q.frequency}</span>
              <span className="p-tags">
                {q.tags.slice(0, 3).map((t) => (
                  <span key={t} className="tag">
                    {t}
                  </span>
                ))}
              </span>
              <span className="p-actions">
                <StarButton
                  variant="icon"
                  favorited={q.favorite}
                  onToggle={() => void handleToggleFav(q)}
                />
                <AddToListButton variant="icon" questionId={q.id} />
              </span>
            </Link>
          ))
        )}
      </div>

      {total > 0 && (
        <div className="pagination">
          <button
            disabled={page <= 1}
            onClick={() => setSearchParams({ ...Object.fromEntries(searchParams), page: String(page - 1) })}
          >
            ← 上一页
          </button>
          <span className="page-info">
            第 {page} / {totalPages} 页
          </span>
          <button
            disabled={page >= totalPages}
            onClick={() => setSearchParams({ ...Object.fromEntries(searchParams), page: String(page + 1) })}
          >
            下一页 →
          </button>
        </div>
      )}
    </div>
  );
}
