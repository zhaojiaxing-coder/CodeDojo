import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ToastProvider } from '../components/Toast';
import { server } from '../test/server';
import ProblemDetailPage from './ProblemDetailPage';

import languages from '../test/fixtures/languages.json';
import lists from '../test/fixtures/lists.json';
import questionDetail from '../test/fixtures/question-detail.json';
import questionNeighbors from '../test/fixtures/question-neighbors.json';
import runOfficial from '../test/fixtures/run-official.json';
import runSingleOk from '../test/fixtures/run-single-ok.json';
import submissionsByQuestion from '../test/fixtures/submissions-by-question.json';

/**
 * 直接替换掉 MonacoEditor 组件本身。
 *
 * 不能只 mock `@monaco-editor/react`：MonacoEditor 还会 import `../lib/monaco`
 * 做「用随包发布的 monaco 取代 CDN」的配置，那会把整个 monaco-editor 拉进 jsdom
 * （它依赖真实的 DOM API，例如 `document.queryCommandSupported`）。
 */
vi.mock('../components/MonacoEditor', () => ({
  default: ({
    value,
    onChange,
  }: {
    value: string;
    onChange: (v: string) => void;
  }) => (
    <textarea
      aria-label="代码编辑器"
      value={value}
      onChange={(e) => onChange(e.target.value)}
    />
  ),
}));

const SLUG = 'longest-substring-without-repeating-characters';

const jsonResponse = (data: unknown) =>
  HttpResponse.json({ code: 0, data, message: 'ok' });

function renderPage() {
  return render(
    <MemoryRouter initialEntries={[`/questions/${SLUG}`]}>
      <ToastProvider>
        <Routes>
          <Route path="/questions/:slug" element={<ProblemDetailPage />} />
          <Route path="/questions" element={<div>题库列表</div>} />
        </Routes>
      </ToastProvider>
    </MemoryRouter>,
  );
}

function baseHandlers() {
  return [
    http.get(`*/api/questions/${SLUG}`, () =>
      HttpResponse.json(questionDetail),
    ),
    http.get(`*/api/questions/${SLUG}/neighbors`, () =>
      HttpResponse.json(questionNeighbors),
    ),
    http.get(`*/api/questions/${SLUG}/draft`, () => jsonResponse(null)),
    http.get(`*/api/questions/${SLUG}/submissions`, () =>
      HttpResponse.json(submissionsByQuestion),
    ),
    http.get('*/api/languages', () => HttpResponse.json(languages)),
    http.get('*/api/lists', () => HttpResponse.json(lists)),
  ];
}

describe('ProblemDetailPage', () => {
  beforeEach(() => {
    server.use(...baseHandlers());
  });

  it('渲染题面、标签按钮与上一题/下一题', async () => {
    renderPage();

    expect(
      await screen.findByRole('heading', { name: /无重复字符的最长子串/ }),
    ).toBeInTheDocument();
    // 标签现在是可聚焦的按钮（原来是不可聚焦的 <span onClick>）
    expect(screen.getByRole('button', { name: '哈希表' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /下一题/ })).toBeEnabled();
  });

  it('未改测试输入时「运行」走 official 模式', async () => {
    let body: { mode?: string } = {};
    server.use(
      http.post(`*/api/questions/${SLUG}/run`, async ({ request }) => {
        body = (await request.json()) as { mode?: string };
        return HttpResponse.json(runOfficial);
      }),
    );
    renderPage();

    // 先等测试用例输入框被初始化为该题第一个示例，否则「是否改过输入」的判断会受 effect 时序影响
    const input = (await screen.findByLabelText(
      '测试用例输入',
    )) as HTMLTextAreaElement;
    await waitFor(() => expect(input.value).toBe('abcabcbb'));

    fireEvent.click(screen.getByRole('button', { name: '运行' }));

    await waitFor(() => expect(body.mode).toBe('official'));
  });

  it('改过测试输入后「运行」走 single 模式，且跑通显示为成功（回归：红色 OK）', async () => {
    let body: { mode?: string; input?: string } = {};
    server.use(
      http.post(`*/api/questions/${SLUG}/run`, async ({ request }) => {
        body = (await request.json()) as { mode?: string; input?: string };
        return HttpResponse.json(runSingleOk);
      }),
    );
    renderPage();

    const input = await screen.findByLabelText('测试用例输入');
    fireEvent.change(input, { target: { value: 'bbbbb' } });
    fireEvent.click(screen.getByRole('button', { name: '运行' }));

    await waitFor(() => expect(body.mode).toBe('single'));
    expect(body.input).toBe('bbbbb');

    const verdict = await screen.findByText('运行成功');
    expect(verdict.className).toContain('ac');
    expect(verdict.className).not.toContain('wa');
  });

  it('草稿保存失败时界面如实显示「保存失败」，不再恒显示「已自动保存」', async () => {
    server.use(
      http.put(`*/api/questions/${SLUG}/draft`, () =>
        HttpResponse.json(
          { code: 50000, data: null, message: '服务器内部错误' },
          {
            status: 500,
          },
        ),
      ),
    );
    renderPage();

    const editor = await screen.findByLabelText('代码编辑器');
    fireEvent.change(editor, { target: { value: '// 改一下' } });

    await waitFor(
      () => expect(screen.getByText('保存失败')).toBeInTheDocument(),
      { timeout: 4000 },
    );
  });

  it('加载失败（非 404）时留在原地并给重试，而不是把用户踢回题库', async () => {
    server.use(
      http.get(`*/api/questions/${SLUG}`, () =>
        HttpResponse.json(
          { code: 50000, data: null, message: '服务器内部错误' },
          { status: 500 },
        ),
      ),
    );
    renderPage();

    expect(await screen.findByText('服务器内部错误')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(screen.queryByText('题库列表')).not.toBeInTheDocument();
  });

  it('题目不存在（404）才跳回题库', async () => {
    server.use(
      http.get(`*/api/questions/${SLUG}`, () =>
        HttpResponse.json(
          { code: 40401, data: null, message: '题目不存在' },
          { status: 404 },
        ),
      ),
    );
    renderPage();

    expect(await screen.findByText('题库列表')).toBeInTheDocument();
  });

  it('提交历史按真实抓包渲染（不显示后端从不写入的 memory）', async () => {
    renderPage();

    const history = await screen.findByText('提交历史');
    expect(history).toBeInTheDocument();
    // 该提交是 WA
    expect(await screen.findByText('解答错误')).toBeInTheDocument();
    expect(screen.queryByText(/null MB/)).not.toBeInTheDocument();
  });
});
