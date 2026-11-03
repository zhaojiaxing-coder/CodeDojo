import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ContractError } from './decode';
import { getDailyChallenge } from './daily';

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

const QUESTION = {
  id: 7,
  frontendId: '1',
  slug: 'two-sum',
  title: '两数之和',
  difficulty: 1,
  frequency: 90,
  convertStatus: 'ok',
  status: 'todo',
  favorite: false,
  tags: ['数组'],
};

function envelope(data: unknown): Response {
  return jsonResponse({ code: 0, data, message: 'ok' });
}

describe('daily api', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    localStorage.clear();
    fetchMock.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('不带 days 时由后端取默认值，不拼接查询串', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: QUESTION,
        status: 'todo',
        solvedToday: false,
        attemptsToday: 0,
        recent: [],
      }),
    );
    await getDailyChallenge();
    const [url] = fetchMock.mock.calls[0];
    expect(url).toContain('/daily');
    expect(url).not.toContain('days=');
  });

  it('带 days 时拼到查询串上', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: QUESTION,
        status: 'todo',
        solvedToday: false,
        attemptsToday: 0,
        recent: [],
      }),
    );
    await getDailyChallenge(14);
    const [url] = fetchMock.mock.calls[0];
    expect(url).toContain('days=14');
  });

  it('解析出今天的题目与历史记录', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: { ...QUESTION, status: 'solved' },
        status: 'solved',
        solvedToday: true,
        attemptsToday: 2,
        recent: [
          {
            date: '2026-11-02',
            slug: 'add-two-numbers',
            title: '两数相加',
            difficulty: 2,
            solved: false,
            attempts: 3,
          },
        ],
      }),
    );
    const challenge = await getDailyChallenge();
    expect(challenge.date).toBe('2026-11-03');
    expect(challenge.question?.slug).toBe('two-sum');
    expect(challenge.question?.status).toBe('solved');
    expect(challenge.solvedToday).toBe(true);
    expect(challenge.attemptsToday).toBe(2);
    expect(challenge.recent).toHaveLength(1);
    expect(challenge.recent[0].attempts).toBe(3);
  });

  it('题库为空时 question 为 null，页面可走空态', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: null,
        status: 'todo',
        solvedToday: false,
        attemptsToday: 0,
        recent: [],
      }),
    );
    const challenge = await getDailyChallenge();
    expect(challenge.question).toBeNull();
  });

  it('status 取值不在契约内时抛 ContractError', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: QUESTION,
        status: 'doing',
        solvedToday: false,
        attemptsToday: 0,
        recent: [],
      }),
    );
    await expect(getDailyChallenge()).rejects.toBeInstanceOf(ContractError);
  });

  it('缺 attemptsToday 时抛 ContractError，避免把「后端漏字段」显示成「今天没做」', async () => {
    fetchMock.mockResolvedValue(
      envelope({
        date: '2026-11-03',
        question: QUESTION,
        status: 'todo',
        solvedToday: false,
        recent: [],
      }),
    );
    await expect(getDailyChallenge()).rejects.toBeInstanceOf(ContractError);
  });
});
