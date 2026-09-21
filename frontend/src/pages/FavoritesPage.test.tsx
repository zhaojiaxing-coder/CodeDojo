import { render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import favoritesFixture from '../test/fixtures/favorites.json';
import FavoritesPage from './FavoritesPage';
import { ToastProvider } from '../components/Toast';

function renderPage() {
  return render(
    <MemoryRouter>
      <ToastProvider>
        <FavoritesPage />
      </ToastProvider>
    </MemoryRouter>,
  );
}

/**
 * 抓包 fixture（`favorites.json`）的 `data` 是空数组，所以这一页**行结构在测试里没有覆盖**，
 * 而「行的导航方式」恰好是这一轮改过的东西（整行是 `<Link>` → 只有标题是链接）。
 * 按 `types.ts` 的 `FavoriteSummary` 手写一行，照 `ListDetailPage.test.tsx` 的做法。
 */
const favoriteRows = [
  {
    id: 1,
    questionId: 74,
    frontendId: '3',
    slug: 'longest-substring-without-repeating-characters',
    title: '无重复字符的最长子串',
    difficulty: 2,
    frequency: 1189,
    status: 'todo',
    favorite: true,
    tags: ['哈希表', '字符串', '滑动窗口'],
  },
];

describe('FavoritesPage', () => {
  it('请求成功且没有收藏 → 「还没有收藏题目…」', async () => {
    server.use(
      http.get('*/api/favorites', () => HttpResponse.json(favoritesFixture)),
    );

    renderPage();

    expect(
      await screen.findByText('还没有收藏题目，去题库点 ⭐ 收藏吧'),
    ).toBeInTheDocument();
  });

  it('行是表格里的 <tr>：标题是链接，星标不在链接里', async () => {
    server.use(
      http.get('*/api/favorites', () =>
        HttpResponse.json({ code: 0, data: favoriteRows, message: 'ok' }),
      ),
    );

    renderPage();

    const titleLink = await screen.findByRole('link', {
      name: /无重复字符的最长子串/,
    });
    const row = titleLink.closest('.p-row');
    expect(row?.tagName).toBe('TR');
    expect(row?.closest('table')).not.toBeNull();
    expect(row?.querySelectorAll('td')).toHaveLength(6);

    // 改之前整行是 <Link>，星标这个 <button> 嵌在 <a> 里（非法 HTML），
    // 点收藏还会被外层链接抢走导航。现在两者是并列的单元格。
    const star = screen.getByRole('button', { name: '取消收藏' });
    expect(star.closest('a')).toBeNull();
    expect(titleLink.contains(star)).toBe(false);
  });

  it('请求失败 → 显示错误与「重试」，不谎报「还没有收藏题目」', async () => {
    server.use(http.get('*/api/favorites', () => HttpResponse.error()));

    renderPage();

    expect(await screen.findByText(/收藏列表加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(
      screen.queryByText('还没有收藏题目，去题库点 ⭐ 收藏吧'),
    ).not.toBeInTheDocument();
  });

  /**
   * 双击守卫。取消收藏是幂等 POST：连发两次服务端净状态不变（还是收藏），
   * 而本地已经把行摘掉了——用户看着行没了，刷新一看又回来了。
   */
  it('连点两次星标只发一次请求，第二次点击被守卫丢弃', async () => {
    let toggles = 0;
    server.use(
      http.get('*/api/favorites', () =>
        HttpResponse.json({ code: 0, data: favoriteRows, message: 'ok' }),
      ),
      http.post('*/api/favorites/:id', async () => {
        toggles++;
        // 让第一次请求悬在半空，第二次点击必然落在「在途」窗口里
        await new Promise((resolve) => setTimeout(resolve, 50));
        return HttpResponse.json({ code: 0, data: false, message: 'ok' });
      }),
    );

    renderPage();

    const star = await screen.findByRole('button', { name: '取消收藏' });
    star.click();
    star.click();

    await screen.findByText('还没有收藏题目，去题库点 ⭐ 收藏吧');
    expect(toggles).toBe(1);
  });
});
