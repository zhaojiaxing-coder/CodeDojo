import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { getRandomQuestion, listQuestions, listTags } from '../api/questions';
import type { QuestionStatus, QuestionSummary } from '../api/types';
import AddToListButton from '../components/AddToListButton';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import StarButton from '../components/StarButton';
import { useFavorite } from '../hooks/useFavorite';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

const PAGE_SIZE = 20;

/** 面试常见标签白名单，筛选下拉只显示这些 */
const COMMON_TAGS = [
  '数组',
  '字符串',
  '哈希表',
  '链表',
  '二叉树',
  '二分查找',
  '双指针',
  '滑动窗口',
  '动态规划',
  '贪心',
  '回溯',
  '栈',
  '堆（优先队列）',
  '排序',
  '深度优先搜索',
  '广度优先搜索',
  '数学',
  '位运算',
  '前缀和',
  '矩阵',
];

function isStatus(v: string): v is QuestionStatus {
  return v === 'todo' || v === 'tried' || v === 'solved';
}

interface ProblemRowProps {
  question: QuestionSummary;
  /** 把本行收藏的最新值上报给父级，父级据此让 rows 与服务端保持一致 */
  onFavoriteChange: (questionId: number, favorite: boolean) => void;
  onFavoriteError: (message: string) => void;
}

/**
 * 单行题目。
 *
 * 为什么单独拆成一个组件：`useFavorite` 是 hook，不能在 `rows.map()` 里循环调用。
 * 拆开之后每行各自持有一份收藏状态（乐观更新 → 以服务端返回为准 → 失败回滚），
 * 父级只通过 `onFavoriteChange` 记下最新值。
 */
function ProblemRow({
  question,
  onFavoriteChange,
  onFavoriteError,
}: ProblemRowProps) {
  const { favorite, pending, toggle } = useFavorite(
    question.id,
    question.favorite,
    { onError: onFavoriteError },
  );

  // hook 里的 favorite 是唯一真源（乐观值 / 服务端值 / 回滚值），变化时同步给父级。
  // 父级用 useState 做了同值短路，所以首帧这次「上报」不会引起额外渲染。
  useEffect(() => {
    onFavoriteChange(question.id, favorite);
  }, [favorite, question.id, onFavoriteChange]);

  return (
    // 行本身不再是链接：原来整行是 <Link>，里面还嵌着 <StarButton> 和
    // <AddToListButton> 两个 <button>——<button> 嵌进 <a> 是非法 HTML，
    // 而且点收藏会被外层链接抢走导航。
    <div className="p-row">
      <StatusBadge status={question.status} />
      <div className="p-title">
        {/* 可导航区域只有标题，链接仍是 .p-row 网格里的第 2 列（CSS 未改） */}
        <Link className="p-title-link" to={`/questions/${question.slug}`}>
          <span className="p-id">
            {question.frontendId ? `${question.frontendId}.` : ''}
          </span>{' '}
          {question.title}
        </Link>
      </div>
      <DifficultyBadge difficulty={question.difficulty} />
      <span className="freq">🔥 {question.frequency}</span>
      <span className="p-tags">
        {question.tags.slice(0, 3).map((t) => (
          <span key={t} className="tag">
            {t}
          </span>
        ))}
      </span>
      <span className="p-actions">
        <StarButton
          variant="icon"
          favorited={favorite}
          disabled={pending}
          onToggle={() => void toggle()}
        />
        <AddToListButton variant="icon" questionId={question.id} />
      </span>
    </div>
  );
}

export default function ProblemListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const navigate = useNavigate();
  const { push } = useToast();

  const page = Math.max(1, Number(searchParams.get('page') ?? '1'));
  const search = searchParams.get('search') ?? '';
  const difficultyParam = searchParams.get('difficulty') ?? '';
  const difficulty =
    difficultyParam === '1' ||
    difficultyParam === '2' ||
    difficultyParam === '3'
      ? Number(difficultyParam)
      : null;
  const tag = searchParams.get('tag') ?? '';
  const statusParam = searchParams.get('status') ?? '';
  const status = isStatus(statusParam) ? statusParam : null;
  const sort =
    searchParams.get('sort') === 'frontendId' ? 'frontendId' : 'frequency';

  const [searchInput, setSearchInput] = useState(search);
  const [randomStatus, setRandomStatus] = useState('');
  const [randomLoading, setRandomLoading] = useState(false);
  /**
   * 收藏覆盖表：行的收藏值由行组件（`useFavorite`）持有，父级只把最新值记下来，
   * 配合下面的 rows 派生，保证重新渲染 / 重新取数后行数据仍然一致。
   */
  const [favoriteOverrides, setFavoriteOverrides] = useState<
    Partial<Record<number, boolean>>
  >({});

  /**
   * 题目列表：错误语义**致命**（不传 fallback）。
   *
   * 原来是手抄的 `let cancelled = false` + `.catch(弹 toast)`：
   * toast 4 秒后消失、表格留空，页面于是渲染成「没有匹配的题目」——
   * 把「加载失败」说成了「没有匹配的题目」，用户也没有任何重试入口。
   */
  const loadQuestions = useCallback(
    (signal: AbortSignal) =>
      listQuestions(
        {
          page,
          size: PAGE_SIZE,
          difficulty,
          tag: tag || null,
          search: search || null,
          status,
          sort,
        },
        signal,
      ),
    [page, difficulty, tag, search, status, sort],
  );
  const questions = useResource(loadQuestions);

  /**
   * 标签下拉：错误语义同样是**致命**，但它只影响筛选下拉，不阻塞题目列表，
   * 所以就地渲染「标签筛选加载失败 + 重试」。
   *
   * 原来 `.catch(() => setTags([]))` 把失败吞成空数组，下拉里只剩「全部标签」，
   * 和「后端确实一个标签都没有」渲染得一模一样；这里不再传 `fallback: []`，
   * 就是为了保住「失败」与「空」的区别。
   */
  const loadTags = useCallback((signal: AbortSignal) => listTags(signal), []);
  const tagsState = useResource(loadTags);

  /**
   * 上一次成功拿到的总数：加载中/失败时标题与分页沿用旧值，
   * 否则每次筛选都会闪一下「共 0 道题」，底部翻页也跟着忽隐忽现。
   * 这是 React 官方推荐的「渲染期按 state 调整 state」写法（useState 文档的
   * “Storing information from previous renders”），有相等判断兜底，不会死循环。
   */
  const readyTotal =
    questions.state.status === 'ready' ? questions.state.data.total : null;
  const [lastTotal, setLastTotal] = useState(0);
  if (readyTotal != null && readyTotal !== lastTotal) {
    setLastTotal(readyTotal);
  }
  const total = readyTotal ?? lastTotal;
  const records =
    questions.state.status === 'ready'
      ? (questions.state.data.records ?? [])
      : [];
  const rows = records.map((q) => ({
    ...q,
    favorite: favoriteOverrides[q.id] ?? q.favorite,
  }));

  const handleFavoriteChange = useCallback(
    (questionId: number, favorite: boolean) => {
      setFavoriteOverrides((prev) =>
        prev[questionId] === favorite
          ? prev
          : { ...prev, [questionId]: favorite },
      );
    },
    [],
  );

  const handleFavoriteError = useCallback(
    (message: string) => push(message, 'error'),
    [push],
  );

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

  /** 翻页：只改 page，其余筛选参数原样保留 */
  function goToPage(nextPage: number) {
    const params = new URLSearchParams(searchParams);
    params.set('page', String(nextPage));
    setSearchParams(params);
  }

  async function handleRandom() {
    setRandomLoading(true);
    try {
      const q = await getRandomQuestion({
        status: isStatus(randomStatus) ? randomStatus : null,
      });
      if (q == null) {
        // 后端返回 null 是「这个筛选条件下没有题」，属于正常结果，不该冒成异常
        push('当前筛选条件下没有题目，换个条件再试', 'error');
        return;
      }
      void navigate(`/questions/${q.slug}`);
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
            if (e.key === 'Enter')
              patch({ search: searchInput.trim() || null });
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
          {tagsState.state.status === 'ready' &&
            tagsState.state.data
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

      {tagsState.state.status === 'error' && (
        // 「拉不到标签」与「没有标签」必须能分辨：明说失败并给一个就地重试。
        // 复用 index.css 已有的 .pagination / .page-info，不新增样式。
        <div className="pagination">
          <span className="page-info">
            标签筛选加载失败：{tagsState.state.message}
          </span>
          <button type="button" onClick={tagsState.state.retry}>
            重试
          </button>
        </div>
      )}

      <div className="p-table">
        <div className="p-head">
          <span>状态</span>
          <span>题目</span>
          <span>难度</span>
          <span>频次</span>
          {/* index.css 里没有可复用的右对齐类，保持原内联样式（本次不改 CSS） */}
          <span style={{ textAlign: 'right' }}>标签</span>
          <span />
        </div>

        {questions.state.status === 'loading' ? (
          <div className="p-empty">加载中…</div>
        ) : questions.state.status === 'error' ? (
          // 失败要看得见、能重试，而不是一个 4 秒就消失的 toast
          <div className="p-empty">
            题目列表加载失败：{questions.state.message}
            <div className="pagination">
              <button type="button" onClick={questions.state.retry}>
                重试
              </button>
            </div>
          </div>
        ) : rows.length === 0 ? (
          <div className="p-empty">没有匹配的题目</div>
        ) : (
          rows.map((q) => (
            <ProblemRow
              key={q.id}
              question={q}
              onFavoriteChange={handleFavoriteChange}
              onFavoriteError={handleFavoriteError}
            />
          ))
        )}
      </div>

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
