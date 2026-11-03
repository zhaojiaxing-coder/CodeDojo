import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { getRandomQuestion, listQuestions, listTags } from '../api/questions';
import type { QuestionStatus, QuestionSummary } from '../api/types';
import AddToListButton from '../components/AddToListButton';
import AsyncStateBlock from '../components/AsyncStateBlock';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import StarButton from '../components/StarButton';
import { useFavorite } from '../hooks/useFavorite';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

const PAGE_SIZE = 20;

/** 后端排序白名单里的三个键（见 `QuestionBrowseCache#applySort`） */
const SORT_KEYS = ['frequency', 'difficulty', 'frontendId'] as const;
type SortKey = (typeof SORT_KEYS)[number];
type SortOrder = 'asc' | 'desc';

/** 首次点某一列时用的方向：难度由易到难，频次从高到低（与页面默认取向一致） */
const FIRST_CLICK_ORDER: Record<Exclude<SortKey, 'frontendId'>, SortOrder> = {
  difficulty: 'asc',
  frequency: 'desc',
};

function isSortKey(v: string | null): v is SortKey {
  return v != null && (SORT_KEYS as readonly string[]).includes(v);
}

/**
 * 某一列**实际生效**的方向。
 *
 * 题号没有反向：后端对 `sort=frontendId` 忽略 `order`（列表顺序必须与详情页的
 * 「上一题/下一题」一致），所以这里不能照搬 URL 里的 order——URL 没带 order 时
 * `order` 是 'desc'，直接拿去渲染会让题号列头显示成降序。
 */
function effectiveOrder(key: SortKey, order: SortOrder): SortOrder {
  return key === 'frontendId' ? 'asc' : order;
}

interface SortHeaderProps {
  label: string;
  sortKey: SortKey;
  /** 当前生效的排序键 */
  active: SortKey;
  /** URL 里的方向（未做「某列实际方向」的折算，交给本组件处理） */
  order: SortOrder;
  onSort: (key: SortKey) => void;
  /** 鼠标悬停提示；题号那种「点了不反向」的列需要靠它解释一句 */
  hint?: string;
}

/**
 * 可点的列头。
 *
 * 里面是**真的 `<button>`**，不是给 `<th>` 挂 onClick：键盘能 Tab 到、回车触发，
 * 读屏也会把它念成按钮。
 *
 * 两个属性各司其职：`aria-sort` 挂在 `<th>` 上——这个属性只有 `columnheader` 角色支持，
 * 挂到 `button` 上会被读屏忽略；箭头是纯装饰，所以 `aria-hidden`。这样列头的可访问名
 * 仍然是干净的「难度」，方向由 `aria-sort` 表达，两点测试都能钉住。
 */
function SortHeader({
  label,
  sortKey,
  active,
  order,
  onSort,
  hint,
}: SortHeaderProps) {
  const isActive = active === sortKey;
  const direction = effectiveOrder(sortKey, order);
  return (
    <th
      scope="col"
      aria-sort={
        isActive ? (direction === 'asc' ? 'ascending' : 'descending') : 'none'
      }
    >
      <button
        type="button"
        className="th-sort"
        title={hint}
        onClick={() => onSort(sortKey)}
      >
        {label}
        <span className="th-sort-dir" aria-hidden="true">
          {isActive ? (direction === 'asc' ? '▲' : '▼') : '▲▼'}
        </span>
      </button>
    </th>
  );
}

/** 副标题必须如实反映当前排序，否则按难度排时页面还在说「先刷高频」 */
function sortLabel(sort: SortKey, order: SortOrder): string {
  if (sort === 'frontendId') {
    return '按题号排序';
  }
  if (sort === 'difficulty') {
    return `按难度排序，由${order === 'asc' ? '易到难' : '难到易'}`;
  }
  return `按面试频次排序，${order === 'asc' ? '从低频开始' : '先刷高频'}`;
}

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

interface QuestionSummaryRowProps {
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
function QuestionSummaryRow({
  question,
  onFavoriteChange,
  onFavoriteError,
}: QuestionSummaryRowProps) {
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
    // 行本身不是链接：整行当 <Link> 时里面还嵌着 <StarButton> 和 <AddToListButton>
    // 两个 <button>——<button> 嵌进 <a> 是非法 HTML，而且点收藏会被外层链接抢走导航。
    <tr className="p-row">
      <td>
        <StatusBadge status={question.status} />
      </td>
      <td className="p-title">
        {/* 可导航区域只有标题 */}
        <Link className="p-title-link" to={`/questions/${question.slug}`}>
          <span className="p-id">
            {question.frontendId ? `${question.frontendId}.` : ''}
          </span>{' '}
          {question.title}
        </Link>
      </td>
      <td>
        <DifficultyBadge difficulty={question.difficulty} />
      </td>
      <td>
        <span className="freq">🔥 {question.frequency}</span>
      </td>
      <td>
        <span className="p-tags">
          {question.tags.slice(0, 3).map((t) => (
            <span key={t} className="tag">
              {t}
            </span>
          ))}
        </span>
      </td>
      <td>
        <span className="p-actions">
          <StarButton
            variant="icon"
            favorited={favorite}
            disabled={pending}
            onToggle={() => void toggle()}
          />
          <AddToListButton variant="icon" questionId={question.id} />
        </span>
      </td>
    </tr>
  );
}

export default function QuestionCatalogPage() {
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
  const sortParam = searchParams.get('sort');
  const sort: SortKey = isSortKey(sortParam) ? sortParam : 'frequency';
  const order: SortOrder = searchParams.get('order') === 'asc' ? 'asc' : 'desc';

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
          // 题号忽略 order，就别发一个服务端不会看的参数
          order: sort === 'frontendId' ? null : order,
        },
        signal,
      ),
    [page, difficulty, tag, search, status, sort, order],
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
  const rows = records.map((question) => ({
    ...question,
    favorite: favoriteOverrides[question.id] ?? question.favorite,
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

  /**
   * 点列头：同一列反向，换一列用该列的默认方向。
   *
   * 题号是例外——它没有反向（后端忽略 order，见 `effectiveOrder` 的注释），所以
   * 再点一次不会翻转，只把 order 参数从 URL 里去掉。
   */
  function toggleSort(key: SortKey) {
    if (key === 'frontendId') {
      patch({ sort: key, order: null });
      return;
    }
    const nextOrder =
      sort === key
        ? order === 'asc'
          ? 'desc'
          : 'asc'
        : FIRST_CLICK_ORDER[key];
    patch({ sort: key, order: nextOrder });
  }

  async function handleRandom() {
    setRandomLoading(true);
    try {
      const question = await getRandomQuestion({
        status: isStatus(randomStatus) ? randomStatus : null,
      });
      if (question == null) {
        // 后端返回 null 是「这个筛选条件下没有题」，属于正常结果，不该冒成异常
        push('当前筛选条件下没有题目，换个条件再试', 'error');
        return;
      }
      void navigate(`/questions/${question.slug}`);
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
      <p className="plist-sub">
        共 {total} 道题 · {sortLabel(sort, order)}
      </p>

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
        <table className="p-list-6col" aria-label="题目列表">
          <thead>
            <tr className="p-head">
              <th scope="col">状态</th>
              <SortHeader
                label="题目"
                sortKey="frontendId"
                active={sort}
                order={order}
                onSort={toggleSort}
                hint="按题号排序：与题目详情的「上一题/下一题」同序，固定升序"
              />
              <SortHeader
                label="难度"
                sortKey="difficulty"
                active={sort}
                order={order}
                onSort={toggleSort}
              />
              <SortHeader
                label="频次"
                sortKey="frequency"
                active={sort}
                order={order}
                onSort={toggleSort}
              />
              <th scope="col">标签</th>
              <th scope="col">
                <span className="sr-only">操作</span>
              </th>
            </tr>
          </thead>
          {rows.length > 0 && (
            <tbody>
              {rows.map((question) => (
                <QuestionSummaryRow
                  key={question.id}
                  question={question}
                  onFavoriteChange={handleFavoriteChange}
                  onFavoriteError={handleFavoriteError}
                />
              ))}
            </tbody>
          )}
        </table>

        {/* 状态块必须是 <table> 的**兄弟**：把 <div> 放进 <table> 里，真实浏览器的
            HTML 解析器会把它「寄养」到表格外面，而 jsdom 用 createElement 构造、
            不会走解析器，于是单元测试会假绿。 */}
        <AsyncStateBlock
          state={questions.state}
          errorLabel="题目列表加载失败"
          empty="没有匹配的题目"
          isEmpty={() => rows.length === 0}
        />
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
