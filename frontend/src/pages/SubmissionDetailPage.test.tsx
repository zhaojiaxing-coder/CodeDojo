import { render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import submissionDetail from '../test/fixtures/submission-detail.json';
import SubmissionDetailPage from './SubmissionDetailPage';

function renderPage(path = '/submissions/66') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/submissions/:id" element={<SubmissionDetailPage />} />
        <Route path="/submissions" element={<div>提交记录列表</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('SubmissionDetailPage', () => {
  it('展示判定、代码与逐用例明细（详情接口的完整契约）', async () => {
    server.use(
      http.get('*/api/submissions/66', () =>
        HttpResponse.json(submissionDetail),
      ),
    );

    renderPage();

    expect(await screen.findByText('提交 #66')).toBeInTheDocument();
    // 「解答错误」出现两次是应该的：顶部判定徽标 + 用例级判定列
    expect(screen.getAllByText('解答错误').length).toBe(2);
    expect(screen.getByText('0 / 1 用例通过')).toBeInTheDocument();
    expect(screen.getByText('39 ms')).toBeInTheDocument();

    // 题目链接回详情页，历史提交由此可以重新进入题目
    const questionLink = screen.getByRole('link', {
      name: '无重复字符的最长子串',
    });
    expect(questionLink).toHaveAttribute(
      'href',
      '/questions/longest-substring-without-repeating-characters',
    );

    // 代码原样展示：详情接口才返回 code，此前没有任何界面消费它
    expect(screen.getByText(/public class Main/)).toBeInTheDocument();

    // 逐用例明细：输入 / 期望 / 实际输出三者缺一不可，否则用户无法复盘。
    // 实际输出带尾随换行（"8\n"），DTL 的字符串匹配器只归一化节点文本、
    // 不归一化匹配串，所以这里按归一后的 '8' 匹配
    expect(screen.getByText('abcabcbb')).toBeInTheDocument();
    expect(screen.getByText('8')).toBeInTheDocument();
    // 期望输出「3」与被判错的输出都在；判定列显示用例级判定
    expect(screen.getAllByText('3').length).toBeGreaterThan(0);
  });

  it('链接里的编号不是数字 → 明确报错，不发请求', async () => {
    let called = false;
    server.use(
      http.get('*/api/submissions/:id', () => {
        called = true;
        return HttpResponse.json({});
      }),
    );

    renderPage('/submissions/abc');

    expect(
      await screen.findByText('链接里的提交编号无效。'),
    ).toBeInTheDocument();
    expect(called).toBe(false);
  });

  it('详情加载失败 → 错误态，不渲染空代码块', async () => {
    server.use(http.get('*/api/submissions/66', () => HttpResponse.error()));

    renderPage();

    expect(await screen.findByText(/提交详情加载失败/)).toBeInTheDocument();
    expect(screen.queryByText('代码')).not.toBeInTheDocument();
  });
});
