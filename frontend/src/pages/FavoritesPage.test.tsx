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

  it('请求失败 → 显示错误与「重试」，不谎报「还没有收藏题目」', async () => {
    server.use(http.get('*/api/favorites', () => HttpResponse.error()));

    renderPage();

    expect(await screen.findByText(/收藏列表加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(
      screen.queryByText('还没有收藏题目，去题库点 ⭐ 收藏吧'),
    ).not.toBeInTheDocument();
  });
});
