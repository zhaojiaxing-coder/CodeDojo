import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getDraft, getRandomQuestion, getStats, saveDraft } from './questions';

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('questions api', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    localStorage.clear();
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('getRandomQuestion 拼接状态过滤参数', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: { slug: 'x' }, message: 'ok' }),
    );
    await getRandomQuestion({ status: 'todo' });
    const [url] = fetchMock.mock.calls[0];
    expect(url).toContain('/questions/random');
    expect(url).toContain('status=todo');
  });

  it('getStats 调用 /stats', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: { solved: 1 }, message: 'ok' }),
    );
    await getStats();
    const [url] = fetchMock.mock.calls[0];
    expect(url).toContain('/stats');
  });

  it('saveDraft 用 PUT 发送代码和语言', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: null, message: 'ok' }),
    );
    await saveDraft('two-sum', 'class Main {}');
    const [url, opts] = fetchMock.mock.calls[0];
    expect(url).toContain('/questions/two-sum/draft');
    expect(opts?.method).toBe('PUT');
    expect(opts?.body).toBe(
      JSON.stringify({ code: 'class Main {}', language: 'java' }),
    );
  });

  it('getDraft 返回 code 字符串', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: 'class Main {}', message: 'ok' }),
    );
    await expect(getDraft('two-sum')).resolves.toBe('class Main {}');
  });
});
