import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, delay, http } from 'msw';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { ToastProvider } from '../components/Toast';
import questionsListFixture from '../test/fixtures/questions-list.json';
import tagsFixture from '../test/fixtures/tags.json';
import { server } from '../test/server';
import QuestionCatalogPage from './QuestionCatalogPage';

/**
 * 路由探针：`MemoryRouter` 不会真的改 `window.location`，
 * 断言「点行内按钮没有跳转」和翻页后的查询参数都必须从这里读。
 */
function LocationProbe() {
  const location = useLocation();
  return (
    <div data-testid="location">{`${location.pathname}${location.search}`}</div>
  );
}

function currentLocation() {
  const raw = screen.getByTestId('location').textContent ?? '';
  const [pathname, search = ''] = raw.split('?');
  return { pathname, params: Object.fromEntries(new URLSearchParams(search)) };
}

function renderPage(initialEntry = '/') {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ToastProvider>
        <QuestionCatalogPage />
        <LocationProbe />
      </ToastProvider>
    </MemoryRouter>,
  );
}

/**
 * 页面进页面就发两个请求：题目列表 + 标签。
 * MSW 是 `onUnhandledRequest: 'error'`，少注册任何一个测试都会直接失败——
 * 这里刻意保持「每个用例自己写 handler」，避免 helper 把契约藏起来。
 */
function mockListAndTags() {
  server.use(
    http.get('*/api/questions', () => HttpResponse.json(questionsListFixture)),
    http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
  );
}

describe('QuestionCatalogPage', () => {
  it('渲染真实抓包 fixture：标题 / 难度 / 频次 / 标签都在', async () => {
    mockListAndTags();

    renderPage();

    // 真实抓包：total=304，首行 frontendId 3 / 难度 2 / 频次 1189
    const titleLink = await screen.findByRole('link', {
      name: /无重复字符的最长子串/,
    });
    expect(titleLink).toHaveAttribute(
      'href',
      '/questions/longest-substring-without-repeating-characters',
    );
    expect(screen.getByText(/共 304 道题/)).toBeInTheDocument();

    // 断言限定在首行内：「中等」「未做」在筛选下拉里也有同名选项
    const firstRow = titleLink.closest('.p-row');
    expect(firstRow).not.toBeNull();
    // 行是真表格行：列宽由浏览器对整张表算一次，不再每行各算各的
    expect((firstRow as HTMLElement).tagName).toBe('TR');
    expect((firstRow as HTMLElement).closest('table')).not.toBeNull();
    const row = within(firstRow as HTMLElement);
    expect(row.getByText('3.')).toBeInTheDocument();
    expect(row.getByText('中等')).toBeInTheDocument();
    expect(row.getByText('🔥 1189')).toBeInTheDocument();
    expect(row.getByText('未做')).toBeInTheDocument();
    // 标签来自 fixture 的 tags 数组（哈希表 / 字符串 / 滑动窗口）
    expect(row.getByText('哈希表')).toBeInTheDocument();
    expect(row.getByText('滑动窗口')).toBeInTheDocument();
    // fixture 的三条记录都渲染成了行
    expect(document.querySelectorAll('.p-row')).toHaveLength(3);

    // 标签下拉来自 /api/tags 抓包，而不是被吞成空数组
    expect(
      within(screen.getByLabelText('标签筛选')).getByRole('option', {
        name: '哈希表 (47)',
      }),
    ).toBeInTheDocument();
  });

  it('请求未回来 → 「加载中…」，不谎报「没有匹配的题目」', () => {
    server.use(
      http.get('*/api/questions', async () => {
        await delay('infinite');
        return HttpResponse.json(questionsListFixture);
      }),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );

    renderPage();

    expect(screen.getByText('加载中…')).toBeInTheDocument();
    expect(screen.queryByText('没有匹配的题目')).not.toBeInTheDocument();
  });

  it('加载失败 → 显示错误与「重试」；点「重试」重新请求并渲染出题目', async () => {
    let listCalls = 0;
    server.use(
      http.get('*/api/questions', () => {
        listCalls += 1;
        return listCalls === 1
          ? HttpResponse.error()
          : HttpResponse.json(questionsListFixture);
      }),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );
    const user = userEvent.setup();

    renderPage();

    // 失败必须是可见的错误态，而不是「没有匹配的题目」+ 4 秒后消失的 toast
    expect(await screen.findByText(/题目列表加载失败/)).toBeInTheDocument();
    expect(screen.queryByText('没有匹配的题目')).not.toBeInTheDocument();
    expect(listCalls).toBe(1);

    await user.click(screen.getByRole('button', { name: '重试' }));

    expect(await screen.findByText(/无重复字符的最长子串/)).toBeInTheDocument();
    expect(listCalls).toBe(2);
    expect(screen.queryByText(/题目列表加载失败/)).not.toBeInTheDocument();
  });

  it('请求成功但没有匹配结果 → 「没有匹配的题目」，与加载失败区分开', async () => {
    server.use(
      http.get('*/api/questions', () =>
        HttpResponse.json({
          code: 0,
          data: { records: [], total: 0, page: 1, size: 20 },
          message: 'ok',
        }),
      ),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );

    renderPage();

    expect(await screen.findByText('没有匹配的题目')).toBeInTheDocument();
    expect(screen.queryByText(/题目列表加载失败/)).not.toBeInTheDocument();
    expect(screen.queryByText('加载中…')).not.toBeInTheDocument();
  });

  it('状态块与 <table> 是兄弟：<div> 放进 <table> 会被解析器寄养出去', async () => {
    server.use(
      http.get('*/api/questions', () =>
        HttpResponse.json({
          code: 0,
          data: { records: [], total: 0, page: 1, size: 20 },
          message: 'ok',
        }),
      ),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );

    renderPage();

    const empty = await screen.findByText('没有匹配的题目');
    // 真实浏览器的 HTML 解析器会把 <table> 里的 <div> 移到表格**前面**（foster
    // parenting），而 jsdom 用 createElement 构造、不走解析器，所以这个坑单元测试
    // 默认看不见——这条断言是唯一能挡住它的东西。
    expect(empty.closest('table')).toBeNull();
    expect(empty.closest('.p-table')).not.toBeNull();
    // 表头照常渲染（它在 <table> 里，还有可访问名）
    expect(screen.getByRole('table', { name: '题目列表' })).toBeInTheDocument();
    expect(
      screen.getByRole('columnheader', { name: '难度' }),
    ).toBeInTheDocument();
  });

  it('点收藏星标不会跳转：星标不在行链接里，路由也不变', async () => {
    let toggles = 0;
    server.use(
      http.get('*/api/questions', () =>
        HttpResponse.json(questionsListFixture),
      ),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
      http.post('*/api/favorites/:questionId', () => {
        toggles += 1;
        return HttpResponse.json({ code: 0, data: true, message: 'ok' });
      }),
    );
    const user = userEvent.setup();

    renderPage();

    // 原来整行是 <Link>，星标是它的后代 —— <button> 套在 <a> 里是非法 HTML，
    // 点收藏还会顺带触发导航。现在链接只包住标题，两者是并列元素。
    //
    // 注意：断言「路由没变」本身抓不到这个缺陷 —— StarButton 内部已经
    // preventDefault，而 react-router 的 <Link> 遇到 defaultPrevented 就不导航，
    // 所以结构断言（星标不在 <a> 里）才是真正的回归守卫。
    const titleLink = await screen.findByRole('link', {
      name: /无重复字符的最长子串/,
    });
    expect(titleLink.className).toContain('p-title-link');
    const star = screen.getAllByRole('button', { name: '收藏' })[0];
    expect(star.closest('a')).toBeNull();
    expect(titleLink.contains(star)).toBe(false);
    expect(currentLocation().pathname).toBe('/');

    await user.click(star);

    // 乐观更新：星标立刻变成「取消收藏」，并且真的打了收藏接口
    expect(
      await screen.findByRole('button', { name: '取消收藏' }),
    ).toBeInTheDocument();
    expect(toggles).toBe(1);
    expect(currentLocation().pathname).toBe('/');
    expect(currentLocation().params).toEqual({});
  });

  it('标签接口失败 → 明说「标签筛选加载失败」并给重试，不伪装成「没有标签」', async () => {
    server.use(
      http.get('*/api/questions', () =>
        HttpResponse.json(questionsListFixture),
      ),
      http.get('*/api/tags', () => HttpResponse.error()),
    );
    const user = userEvent.setup();

    renderPage();

    expect(await screen.findByText(/标签筛选加载失败/)).toBeInTheDocument();
    const tagSelect = screen.getByLabelText('标签筛选');
    // 下拉里只剩「全部标签」——但页面同时明说了这是加载失败，不是没有标签
    expect(within(tagSelect).getAllByRole('option')).toHaveLength(1);
    // 标签只是筛选辅助，不该拖垮题目列表
    expect(screen.getByText('🔥 1189')).toBeInTheDocument();

    server.use(http.get('*/api/tags', () => HttpResponse.json(tagsFixture)));
    await user.click(screen.getByRole('button', { name: '重试' }));

    expect(
      await within(tagSelect).findByRole('option', { name: '哈希表 (47)' }),
    ).toBeInTheDocument();
    expect(screen.queryByText(/标签筛选加载失败/)).not.toBeInTheDocument();
  });

  it('翻页只改 page，其余筛选参数原样保留', async () => {
    const requestedUrls: string[] = [];
    server.use(
      http.get('*/api/questions', ({ request }) => {
        requestedUrls.push(request.url);
        return HttpResponse.json(questionsListFixture);
      }),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );
    const user = userEvent.setup();

    renderPage(
      '/?difficulty=2&tag=哈希表&search=abc&status=todo&sort=difficulty&order=asc',
    );

    await screen.findByText(/无重复字符的最长子串/);
    expect(currentLocation().params).toEqual({
      difficulty: '2',
      tag: '哈希表',
      search: 'abc',
      status: 'todo',
      sort: 'difficulty',
      order: 'asc',
    });

    await user.click(screen.getByRole('button', { name: /下一页/ }));

    expect(currentLocation().params).toEqual({
      difficulty: '2',
      tag: '哈希表',
      search: 'abc',
      status: 'todo',
      sort: 'difficulty',
      order: 'asc',
      page: '2',
    });

    await waitFor(() => expect(requestedUrls).toHaveLength(2));
    // 第二次请求真的带着 page=2 与全部筛选条件发出去了
    const secondUrl = new URL(requestedUrls[1]);
    expect(secondUrl.searchParams.get('page')).toBe('2');
    expect(secondUrl.searchParams.get('difficulty')).toBe('2');
    expect(secondUrl.searchParams.get('tag')).toBe('哈希表');
    expect(secondUrl.searchParams.get('search')).toBe('abc');
    expect(secondUrl.searchParams.get('status')).toBe('todo');
    expect(secondUrl.searchParams.get('sort')).toBe('difficulty');
    // 翻页必须把方向一起带上：丢了它第 2 页会静默变回降序
    expect(secondUrl.searchParams.get('order')).toBe('asc');
  });

  it('点「难度」列头：请求带 sort=difficulty&order=asc，列头 aria-sort 与箭头跟着变', async () => {
    const requestedUrls: string[] = [];
    server.use(
      http.get('*/api/questions', ({ request }) => {
        requestedUrls.push(request.url);
        return HttpResponse.json(questionsListFixture);
      }),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );
    const user = userEvent.setup();

    renderPage();
    await screen.findByText(/无重复字符的最长子串/);

    // 默认是频次降序，难度列头没在排序态
    expect(screen.getByRole('columnheader', { name: '难度' })).toHaveAttribute(
      'aria-sort',
      'none',
    );

    await user.click(screen.getByRole('button', { name: '难度' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({
        sort: 'difficulty',
        order: 'asc',
      }),
    );
    const headerCell = screen.getByRole('columnheader', { name: '难度' });
    expect(headerCell).toHaveAttribute('aria-sort', 'ascending');
    // 箭头是装饰（aria-hidden），所以列头的可访问名仍然只是「难度」
    expect(within(headerCell).getByText('▲')).toHaveAttribute(
      'aria-hidden',
      'true',
    );
    expect(screen.getByText(/按难度排序，由易到难/)).toBeInTheDocument();

    const url = new URL(requestedUrls[requestedUrls.length - 1]);
    expect(url.searchParams.get('sort')).toBe('difficulty');
    expect(url.searchParams.get('order')).toBe('asc');
  });

  it('再点一次「难度」：方向翻转，副标题与列头一起翻', async () => {
    mockListAndTags();
    const user = userEvent.setup();

    renderPage('/?sort=difficulty&order=asc');
    await screen.findByText(/无重复字符的最长子串/);
    expect(screen.getByText(/由易到难/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: '难度' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({
        sort: 'difficulty',
        order: 'desc',
      }),
    );
    expect(screen.getByRole('columnheader', { name: '难度' })).toHaveAttribute(
      'aria-sort',
      'descending',
    );
    expect(screen.getByText(/难到易/)).toBeInTheDocument();
  });

  it('换一列排序：用该列的默认方向，上一列的 aria-sort 回到 none', async () => {
    mockListAndTags();
    const user = userEvent.setup();

    renderPage('/?sort=difficulty&order=desc');
    await screen.findByText(/无重复字符的最长子串/);

    await user.click(screen.getByRole('button', { name: '频次' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({
        sort: 'frequency',
        order: 'desc',
      }),
    );
    expect(screen.getByRole('columnheader', { name: '频次' })).toHaveAttribute(
      'aria-sort',
      'descending',
    );
    expect(screen.getByRole('columnheader', { name: '难度' })).toHaveAttribute(
      'aria-sort',
      'none',
    );
    expect(screen.getByText(/按面试频次排序，先刷高频/)).toBeInTheDocument();
  });

  it('点「题目」：sort=frontendId 且不带 order；再点一次不反向（题号没有反向）', async () => {
    const requestedUrls: string[] = [];
    server.use(
      http.get('*/api/questions', ({ request }) => {
        requestedUrls.push(request.url);
        return HttpResponse.json(questionsListFixture);
      }),
      http.get('*/api/tags', () => HttpResponse.json(tagsFixture)),
    );
    const user = userEvent.setup();

    renderPage();
    await screen.findByText(/无重复字符的最长子串/);

    await user.click(screen.getByRole('button', { name: '题目' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({ sort: 'frontendId' }),
    );
    expect(screen.getByRole('columnheader', { name: '题目' })).toHaveAttribute(
      'aria-sort',
      'ascending',
    );
    // 后端对 frontendId 忽略 order，所以别发它
    const url = new URL(requestedUrls[requestedUrls.length - 1]);
    expect(url.searchParams.get('sort')).toBe('frontendId');
    expect(url.searchParams.has('order')).toBe(false);

    await user.click(screen.getByRole('button', { name: '题目' }));

    expect(currentLocation().params).toEqual({ sort: 'frontendId' });
    expect(screen.getByRole('columnheader', { name: '题目' })).toHaveAttribute(
      'aria-sort',
      'ascending',
    );
  });

  it('换排序回到第 1 页：排序变了还留在第 5 页会看到一堆不相干的行', async () => {
    mockListAndTags();
    const user = userEvent.setup();

    renderPage('/?page=5');
    await screen.findByText(/无重复字符的最长子串/);
    expect(currentLocation().params).toEqual({ page: '5' });

    await user.click(screen.getByRole('button', { name: '难度' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({
        sort: 'difficulty',
        order: 'asc',
      }),
    );
  });

  it('默认状态就是频次降序，列头照实显示为选中；点它翻成升序', async () => {
    mockListAndTags();
    const user = userEvent.setup();

    renderPage();
    await screen.findByText(/无重复字符的最长子串/);

    // 首页 URL 没有 sort/order，但生效的是频次降序，列头必须如实标注
    expect(screen.getByRole('columnheader', { name: '频次' })).toHaveAttribute(
      'aria-sort',
      'descending',
    );
    expect(screen.getByText(/按面试频次排序，先刷高频/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: '频次' }));

    await waitFor(() =>
      expect(currentLocation().params).toEqual({
        sort: 'frequency',
        order: 'asc',
      }),
    );
    expect(screen.getByRole('columnheader', { name: '频次' })).toHaveAttribute(
      'aria-sort',
      'ascending',
    );
    expect(screen.getByText(/从低频开始/)).toBeInTheDocument();
  });
});
