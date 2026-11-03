import { fireEvent, render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import listsFixture from '../test/fixtures/lists.json';
import AddToListButton from './AddToListButton';
import { ToastProvider } from './Toast';

function renderButton() {
  return render(
    <ToastProvider>
      <AddToListButton questionId={74} />
    </ToastProvider>,
  );
}

/** 抓包里的 `lists.json` 是空数组，因此这条非空题单按 types.ts 的 QuestionCollection 手写 */
const oneList = {
  id: 1,
  name: '面试高频 30 题',
  description: '两周冲刺',
  targetDays: 14,
  createdAt: '2026-09-01T10:00:00',
  total: 30,
  solved: 3,
  daysElapsed: 2,
  daysRemaining: 12,
  donePct: 10,
};

/**
 * 历史缺陷：`listCollections().catch(() => setLists([]))` 把加载失败吞成空数组，
 * 菜单于是显示「暂无题单，去「题单」页新建」——接口挂了却说用户没有题单。
 */
describe('AddToListButton：拉不到题单 ≠ 没有题单', () => {
  it('请求成功且确实没有题单 → 「暂无题单，去「题单」页新建」', async () => {
    server.use(http.get('*/api/lists', () => HttpResponse.json(listsFixture)));

    renderButton();
    fireEvent.click(screen.getByRole('button', { name: /加入题单/ }));

    expect(
      await screen.findByText('暂无题单，去「题单」页新建'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/题单加载失败/)).not.toBeInTheDocument();
  });

  it('请求失败 → 显示加载失败与「重试」，不再谎报「暂无题单」', async () => {
    server.use(http.get('*/api/lists', () => HttpResponse.error()));

    renderButton();
    fireEvent.click(screen.getByRole('button', { name: /加入题单/ }));

    expect(await screen.findByText(/题单加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(
      screen.queryByText('暂无题单，去「题单」页新建'),
    ).not.toBeInTheDocument();
  });

  it('「重试」成功后菜单里出现真实题单', async () => {
    server.use(http.get('*/api/lists', () => HttpResponse.error()));

    renderButton();
    fireEvent.click(screen.getByRole('button', { name: /加入题单/ }));
    await screen.findByText(/题单加载失败/);

    server.use(
      http.get('*/api/lists', () =>
        HttpResponse.json({ code: 0, data: [oneList], message: 'ok' }),
      ),
    );
    fireEvent.click(screen.getByRole('button', { name: '重试' }));

    expect(await screen.findByText('面试高频 30 题')).toBeInTheDocument();
    expect(screen.getByText('3/30')).toBeInTheDocument();
  });
});
