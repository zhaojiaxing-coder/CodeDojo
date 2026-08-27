import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { apiFetch, clearToken, setToken } from './client';

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('apiFetch', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    localStorage.clear();
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('自动带 JWT', async () => {
    setToken('abc123');
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: { ok: true }, message: 'ok' }),
    );

    const result = await apiFetch<{ ok: boolean }>('/questions');

    expect(result).toEqual({ ok: true });
    const [url, opts] = fetchMock.mock.calls[0];
    expect(url).toContain('/questions');
    const headers = new Headers(opts?.headers as HeadersInit);
    expect(headers.get('Authorization')).toBe('Bearer abc123');
  });

  it('统一解包 { code, data, message }', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: [1, 2, 3], message: 'ok' }),
    );

    await expect(apiFetch<number[]>('/tags')).resolves.toEqual([1, 2, 3]);
  });

  it('code !== 0 抛 ApiError（带中文 message）', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 40401, data: null, message: '题目不存在' }),
    );

    await expect(apiFetch('/questions/x')).rejects.toMatchObject({
      code: 40401,
      message: '题目不存在',
    });
  });

  it('HTTP 非 2xx 抛 ApiError', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 50000, data: null, message: '系统错误' }, 500),
    );

    await expect(apiFetch('/questions')).rejects.toMatchObject({
      code: 500,
      message: '系统错误',
    });
  });

  it('无 token 时不带 Authorization 头', async () => {
    clearToken();
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: null, message: 'ok' }),
    );

    await apiFetch('/tags');
    const [, opts] = fetchMock.mock.calls[0];
    const headers = new Headers(opts?.headers as HeadersInit);
    expect(headers.get('Authorization')).toBeNull();
  });
});
