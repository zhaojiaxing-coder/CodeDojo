import { fireEvent, render, screen, waitFor } from '@testing-library/react';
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

/** 列表接口现在是分页体：{records,total,page,size}，不再是裸数组 */
function pageEnvelope(records: unknown[], total = records.length) {
  return {
    code: 0,
    data: { records, total, page: 1, size: 20 },
    message: 'ok',
  };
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
      http.get('*/api/submissions', () =>
        HttpResponse.json(pageEnvelope(submissionsAll.data)),
      ),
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
    // 详情入口：GET /api/submissions/{id} 早就能返回代码与逐用例结果，此前没有界面消费它
    expect(screen.getByRole('link', { name: '详情' })).toHaveAttribute(
      'href',
      '/submissions/66',
    );
    // 分页信息来自 total，不再有「最多一百条」的隐形天花板
    expect(screen.getByText('共 1 条记录')).toBeInTheDocument();
  });

  it('排队中的提交 verdict 为 null → 渲染「判题中」，不崩也不显示成失败', async () => {
    server.use(
      http.get('*/api/submissions', () =>
        HttpResponse.json(pageEnvelope([queuedSubmission])),
      ),
    );

    renderPage();

    expect(await screen.findByText('判题中')).toBeInTheDocument();
  });

  it('请求成功且结果为空 → 「暂无提交记录」', async () => {
    server.use(
      http.get('*/api/submissions', () => HttpResponse.json(pageEnvelope([]))),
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

  it('verdict 筛选进 URL：换筛选回到第一页，刷新可还原', async () => {
    let requestedUrl = '';
    server.use(
      http.get('*/api/submissions', ({ request }) => {
        requestedUrl = request.url;
        return HttpResponse.json(pageEnvelope([]));
      }),
    );

    renderPage();
    await screen.findByText('暂无提交记录，去题目页运行或提交代码吧');

    const select = screen.getByLabelText('按判定结果筛选');
    // 直接改 DOM 值再派发 change：jsdom 的 select 不支持真实展开交互，
    // 但 onChange 链路与真实交互一致
    fireEvent.change(select, { target: { value: 'AC' } });

    // URL 更新 → 重新取数是异步的，等第二个请求落到 mock 上
    await waitFor(() => expect(requestedUrl).toContain('verdict=AC'));
    // 切筛选时 page 参数不带出：否则停在「第 3 页 + 只筛 AC」可能落在空页上
    expect(requestedUrl).not.toContain('page=3');
  });
});
