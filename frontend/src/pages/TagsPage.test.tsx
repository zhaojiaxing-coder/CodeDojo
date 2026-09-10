import { fireEvent, render, screen } from '@testing-library/react';
import { HttpResponse, delay, http } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import tagsFixture from '../test/fixtures/tags.json';
import TagsPage from './TagsPage';

/** 标签页用 useNavigate，必须包在 Router 里 */
function renderPage() {
  return render(
    <MemoryRouter>
      <TagsPage />
    </MemoryRouter>,
  );
}

/**
 * 历史缺陷：TagsPage 没有加载态也没有错误态，`tags` 初值是 `[]`，
 * 「请求在飞」「请求挂了」「真的没有标签」三件事渲染成同一句「暂无标签」。
 * 下面四个用例把这三态锁开。
 */
describe('TagsPage：加载中 / 失败 / 空 三态必须可区分', () => {
  it('请求未返回时显示「加载中…」，不显示「暂无标签」', () => {
    server.use(
      http.get('*/api/tags', async () => {
        // 永不返回：把页面钉在加载态
        await delay('infinite');
        return HttpResponse.json(tagsFixture);
      }),
    );

    renderPage();

    expect(screen.getByText('加载中…')).toBeInTheDocument();
    expect(screen.queryByText('暂无标签')).not.toBeInTheDocument();
  });

  it('请求成功且结果为空 → 「暂无标签」', async () => {
    server.use(
      http.get('*/api/tags', () =>
        HttpResponse.json({ code: 0, data: [], message: 'ok' }),
      ),
    );

    renderPage();

    expect(await screen.findByText('暂无标签')).toBeInTheDocument();
    expect(screen.queryByText('加载中…')).not.toBeInTheDocument();
  });

  it('请求失败 → 显示错误与「重试」，绝不谎报「暂无标签」', async () => {
    server.use(
      http.get('*/api/tags', () =>
        HttpResponse.json(
          { code: 50000, data: null, message: '系统错误' },
          { status: 500 },
        ),
      ),
    );

    renderPage();

    expect(
      await screen.findByText('标签加载失败：系统错误'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(screen.queryByText('暂无标签')).not.toBeInTheDocument();
  });

  it('「重试」会重新请求，成功后渲染真实抓包的标签', async () => {
    server.use(
      http.get('*/api/tags', () =>
        HttpResponse.json(
          { code: 50000, data: null, message: '系统错误' },
          { status: 500 },
        ),
      ),
    );

    renderPage();
    await screen.findByText('标签加载失败：系统错误');

    // 后端恢复：后注册的 handler 优先生效
    server.use(http.get('*/api/tags', () => HttpResponse.json(tagsFixture)));
    fireEvent.click(screen.getByRole('button', { name: '重试' }));

    expect(
      await screen.findByRole('button', { name: '哈希表' }),
    ).toBeInTheDocument();
    expect(screen.queryByText('暂无标签')).not.toBeInTheDocument();
  });
});
