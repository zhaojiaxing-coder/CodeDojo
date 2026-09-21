import { render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import submissionsAll from '../test/fixtures/submissions-all.json';
import SubmissionsPage from './SubmissionsPage';

function renderPage() {
  return render(
    <MemoryRouter>
      <SubmissionsPage />
    </MemoryRouter>,
  );
}

/** 字段与 `submissions-all.json` 完全一致，只把「排队中」的字段改成后端真实的排队取值 */
const queuedSubmission = {
  id: 67,
  questionId: 74,
  slug: 'longest-substring-without-repeating-characters',
  questionTitle: '无重复字符的最长子串',
  verdict: null,
  failureReason: null,
  status: 'queued',
  timeMs: null,
  createdAt: null,
  code: null,
  results: [],
  passedCount: null,
  totalCount: null,
  compileError: null,
  failedCase: null,
};

describe('SubmissionsPage', () => {
  it('渲染真实抓包的提交记录（SubmissionVO，不再是 GlobalSubmission）', async () => {
    server.use(
      http.get('*/api/submissions', () => HttpResponse.json(submissionsAll)),
    );

    renderPage();

    const verdict = await screen.findByText('解答错误');
    expect(verdict.className).toContain('wa');

    const link = screen.getByRole('link', { name: '无重复字符的最长子串' });
    expect(link).toHaveAttribute(
      'href',
      '/questions/longest-substring-without-repeating-characters',
    );
    expect(screen.getByText('39 ms')).toBeInTheDocument();
    // 此前这里断言的是后端原样返回的 ISO 串（2026-09-10T13:36:50），那是「时间没格式化」
    // 这个缺陷被测试固化下来的样子；现在走已有的 formatDateTime
    expect(screen.getByText('2026-09-10 13:36')).toBeInTheDocument();
    // fixture 里 memory 是 null（后端从不写这一列）：界面不该凭空显示 MB
    expect(screen.queryByText(/MB/)).not.toBeInTheDocument();
  });

  it('排队中的提交 verdict 为 null → 渲染「判题中」，不崩也不显示成失败', async () => {
    server.use(
      http.get('*/api/submissions', () =>
        HttpResponse.json({ code: 0, data: [queuedSubmission], message: 'ok' }),
      ),
    );

    renderPage();

    expect(await screen.findByText('判题中')).toBeInTheDocument();
  });

  it('请求成功且结果为空 → 「暂无提交记录」', async () => {
    server.use(
      http.get('*/api/submissions', () =>
        HttpResponse.json({ code: 0, data: [], message: 'ok' }),
      ),
    );

    renderPage();

    expect(
      await screen.findByText('暂无提交记录，去题目页运行或提交代码吧'),
    ).toBeInTheDocument();
  });

  it('请求失败 → 显示错误与「重试」，不谎报「暂无提交记录」', async () => {
    server.use(http.get('*/api/submissions', () => HttpResponse.error()));

    renderPage();

    expect(await screen.findByText(/提交记录加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(
      screen.queryByText('暂无提交记录，去题目页运行或提交代码吧'),
    ).not.toBeInTheDocument();
  });
});
