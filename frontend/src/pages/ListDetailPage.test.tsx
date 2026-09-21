import { render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import ListDetailPage from './ListDetailPage';
import { ToastProvider } from '../components/Toast';

/** 抓包里没有 `/lists/{id}/items` 的 fixture，按 types.ts 的 ListItem 手写 */
const items = [
  {
    questionId: 74,
    slug: 'longest-substring-without-repeating-characters',
    title: '无重复字符的最长子串',
    difficulty: 2,
    status: 'todo',
  },
];

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/lists/7']}>
      <ToastProvider>
        <Routes>
          <Route path="/lists/:id" element={<ListDetailPage />} />
        </Routes>
      </ToastProvider>
    </MemoryRouter>,
  );
}

describe('ListDetailPage', () => {
  it('题单内容加载失败 → 显示错误与「重试」', async () => {
    server.use(
      http.get('*/api/lists/7/items', () => HttpResponse.error()),
      http.get('*/api/lists', () => HttpResponse.error()),
    );

    renderPage();

    expect(await screen.findByText(/题单内容加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
  });

  it('题单元信息（名称/进度）拉不到时静默降级：标题退回「题单」，题目照常显示', async () => {
    server.use(
      // 刻意选择 fallback：这是次要信息，不该把整页打成错误页
      http.get('*/api/lists', () => HttpResponse.error()),
      http.get('*/api/lists/7/items', () =>
        HttpResponse.json({ code: 0, data: items, message: 'ok' }),
      ),
    );

    renderPage();

    expect(await screen.findByText('无重复字符的最长子串')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '题单' })).toBeInTheDocument();
  });

  it('只有 4 列：行是 <tr>、四格 td，且「移除」这一格没被当成频次列', async () => {
    server.use(
      http.get('*/api/lists', () => HttpResponse.error()),
      http.get('*/api/lists/7/items', () =>
        HttpResponse.json({ code: 0, data: items, message: 'ok' }),
      ),
    );

    renderPage();

    const title = await screen.findByRole('link', {
      name: '无重复字符的最长子串',
    });
    const row = title.closest('.p-row');
    expect(row?.tagName).toBe('TR');
    // 这一页只有 4 格。它原来套着 6 列的 grid 模板，「移除」掉进了 76px 的频次列。
    expect(row?.querySelectorAll('td')).toHaveLength(4);
    const header = row?.closest('table')?.querySelector('.p-head');
    expect(header?.children).toHaveLength(4);
    // 「移除」落在行里最后一格，而不是原来那个 76px 的「频次」格
    const removeButton = screen.getByRole('button', { name: '移除' });
    expect(row?.children[3]?.contains(removeButton)).toBe(true);
  });
});
