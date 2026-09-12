import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { runQuestion, submitQuestion } from './submissions';

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('submissions api', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    localStorage.clear();
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('runQuestion 带 language 与 mode', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({
        code: 0,
        data: {
          verdict: 'AC',
          failureReason: null,
          stdout: null,
          stderr: null,
          timeMs: 0,
          cases: [],
        },
        message: 'ok',
      }),
    );
    await runQuestion('two-sum', {
      code: 'class Main {}',
      language: 'java',
      mode: 'official',
    });
    const [url, opts] = fetchMock.mock.calls[0];
    expect(url).toContain('/questions/two-sum/run');
    expect(opts?.method).toBe('POST');
    expect(JSON.parse(opts?.body as string)).toEqual({
      code: 'class Main {}',
      language: 'java',
      mode: 'official',
    });
  });

  it('submitQuestion 带 language、不带 mode', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ code: 0, data: 1, message: 'ok' }),
    );
    const id = await submitQuestion('two-sum', 'class Main {}', 'go');
    expect(id).toBe(1);
    const [url, opts] = fetchMock.mock.calls[0];
    expect(url).toContain('/questions/two-sum/submit');
    expect(JSON.parse(opts?.body as string)).toEqual({
      code: 'class Main {}',
      language: 'go',
    });
  });
});
