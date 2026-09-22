import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { apiFetch, clearToken, onUnauthorized, setToken } from './client';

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

  it('code !== 0（HTTP 200）→ 业务错误，带业务码', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 40401, data: null, message: '题目不存在' }),
    );

    await expect(apiFetch('/questions/x')).rejects.toMatchObject({
      kind: 'business',
      code: 40401,
      message: '题目不存在',
    });
  });

  it('HTTP 非 2xx → http 错误，同时保留状态码与后端业务码', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 50000, data: null, message: '系统错误' }, 500),
    );

    await expect(apiFetch('/questions')).rejects.toMatchObject({
      kind: 'http',
      status: 500,
      code: 50000,
      message: '系统错误',
    });
  });

  it('HTTP 401 → 清 token 并通知全局（跳登录页）', async () => {
    setToken('expired');
    fetchMock.mockResolvedValue(
      jsonResponse(
        { code: 40100, data: null, message: '未登录或登录已过期' },
        401,
      ),
    );
    const listener = vi.fn();
    const unsubscribe = onUnauthorized(listener);

    await expect(apiFetch('/questions')).rejects.toMatchObject({
      kind: 'http',
      status: 401,
    });
    expect(listener).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem('codedojo.token')).toBeNull();

    unsubscribe();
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
