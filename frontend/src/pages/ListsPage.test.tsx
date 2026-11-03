import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import listsFixture from '../test/fixtures/lists.json';
import ListsPage from './ListsPage';
import { ToastProvider } from '../components/Toast';

function renderPage() {
  return render(
    <MemoryRouter>
      <ToastProvider>
        <ListsPage />
      </ToastProvider>
    </MemoryRouter>,
  );
}

/** 抓包里的 `lists.json` 是空数组，这条非空题单按 types.ts 的 QuestionCollection 手写 */
const createdList = {
  id: 7,
  name: '两周冲刺',
  description: '每天 5 题',
  targetDays: 14,
  createdAt: '2026-09-10T12:00:00',
  total: 70,
  solved: 0,
  daysElapsed: 0,
  daysRemaining: 14,
  donePct: 0,
};

describe('ListsPage', () => {
  it('请求成功且没有题单 → 「还没有题单，新建一个开始规划吧」', async () => {
    server.use(http.get('*/api/lists', () => HttpResponse.json(listsFixture)));

    renderPage();

    expect(
      await screen.findByText('还没有题单，新建一个开始规划吧'),
    ).toBeInTheDocument();
  });

  it('请求失败 → 显示错误与「重试」，不谎报「还没有题单」', async () => {
    server.use(http.get('*/api/lists', () => HttpResponse.error()));

    renderPage();

    expect(await screen.findByText(/题单加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(
      screen.queryByText('还没有题单，新建一个开始规划吧'),
    ).not.toBeInTheDocument();
  });

  it('新建成功后重新拉列表并清空表单', async () => {
    let lists: unknown[] = [];
    server.use(
      http.get('*/api/lists', () =>
        HttpResponse.json({ code: 0, data: lists, message: 'ok' }),
      ),
      http.post('*/api/lists', () => {
        lists = [createdList];
        return HttpResponse.json({
          code: 0,
          data: createdList,
          message: 'ok',
        });
      }),
    );

    renderPage();
    await screen.findByText('还没有题单，新建一个开始规划吧');

    const nameInput = screen.getByPlaceholderText('题单名称');
    fireEvent.change(nameInput, { target: { value: '两周冲刺' } });
    fireEvent.click(screen.getByRole('button', { name: '新建题单' }));

    expect(await screen.findByText('两周冲刺')).toBeInTheDocument();
    await waitFor(() => expect(nameInput).toHaveValue(''));
  });
});
