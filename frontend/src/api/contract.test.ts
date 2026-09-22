import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { server } from '../test/server';
import {
  ApiError,
  apiFetch,
  clearToken,
  onUnauthorized,
  setToken,
} from './client';
import { ContractError, decodeSubmission, isSubmissionDetail } from './decode';
import { decodeRunResult } from './decode';
import { getNeighbors, listQuestions } from './questions';
import { getSubmission, runQuestion, submitQuestion } from './submissions';
import { buildRunResultView } from '../lib/resultView';
import { isRunAccepted, runVerdictLabel } from '../lib/verdict';

import error401 from '../test/fixtures/error-401.json';
import error404 from '../test/fixtures/error-404.json';
import questionNeighbors from '../test/fixtures/question-neighbors.json';
import questionsList from '../test/fixtures/questions-list.json';
import runOfficialCe from '../test/fixtures/run-official-ce.json';
import runOfficial from '../test/fixtures/run-official.json';
import runSingleCe from '../test/fixtures/run-single-ce.json';
import runSingleOk from '../test/fixtures/run-single-ok.json';
import submissionDetail from '../test/fixtures/submission-detail.json';
import submissionsByQuestion from '../test/fixtures/submissions-by-question.json';

/**
 * 契约测试：fixture 全部来自真跑后端的抓包（tools/capture-frontend-contract.sh）。
 *
 * 这组用例存在的唯一目的，是让「前端对后端返回的理解」也被测试覆盖。
 * 原来的 18 个用例只断言「我拼出了什么 URL/body」，所以下面这些真实缺陷
 * 一个都没抓到：
 *   - 后端单输入跑通返回 "OK"，前端 Verdict 联合类型没有它 → 渲染成红色「OK」；
 *   - RunResult 前端声明了 memory/compileError，后端根本没有 → compileError 恒 undefined；
 *   - 同一个 SubmissionVO 前端手抄三份，可空性互相矛盾。
 */

describe('「运行」判定：OK 不是 AC，但必须被当成成功', () => {
  beforeEach(() => {
    server.use(
      http.post('*/api/questions/:slug/run', () =>
        HttpResponse.json(runSingleOk),
      ),
    );
  });

  it('后端单输入跑通返回 "OK"，前端原样解码', async () => {
    const response = await runQuestion(
      'longest-substring-without-repeating-characters',
      {
        code: 'x',
        language: 'java',
        mode: 'single',
        input: 'abcabcbb',
      },
    );
    expect(response.verdict).toBe('OK');
    expect(response.stdout).toBe('8\n');
  });

  it('"OK" 必须显示为成功文案，且判定为成功（历史 bug：红色「OK」）', () => {
    expect(runVerdictLabel('OK')).toBe('运行成功');
    expect(isRunAccepted('OK')).toBe(true);
  });

  it('解码结果不含后端没有的幻影字段', async () => {
    const response = await runQuestion('x', { code: 'x', mode: 'single' });
    expect(Object.keys(response).sort()).toEqual(
      [
        'cases',
        'failureReason',
        'stderr',
        'stdout',
        'timeMs',
        'verdict',
      ].sort(),
    );
    expect('memory' in response).toBe(false);
    expect('compileError' in response).toBe(false);
  });
});

describe('official 模式的编译错误必须可见', () => {
  it('official CE：stderr 里带着真实编译错误（后端此前不透传）', async () => {
    server.use(
      http.post('*/api/questions/:slug/run', () =>
        HttpResponse.json(runOfficialCe),
      ),
    );
    const response = await runQuestion('x', { code: 'x', mode: 'official' });
    expect(response.verdict).toBe('CE');
    expect(response.stderr).toContain('错误');

    const view = buildRunResultView(response, 'official', { input: '' });
    expect(view.kind).toBe('run-official');
    if (view.kind === 'run-official') {
      expect(view.compileError).toContain('错误');
      expect(view.cases).toEqual([]);
    }
  });

  it('official 成功：逐用例结果保留', async () => {
    server.use(
      http.post('*/api/questions/:slug/run', () =>
        HttpResponse.json(runOfficial),
      ),
    );
    const response = await runQuestion('x', { code: 'x', mode: 'official' });
    const view = buildRunResultView(response, 'official', { input: '' });
    expect(view.kind).toBe('run-official');
    if (view.kind === 'run-official') {
      expect(view.cases).toHaveLength(1);
      expect(view.compileError).toBeNull();
    }
  });

  it('运行平台失败时 verdict 为空，failureReason 独立解码', () => {
    const result = decodeRunResult({
      verdict: null,
      failureReason: 'NO_TEST_CASE',
      stdout: '',
      stderr: '暂无官方示例',
      timeMs: 0,
      cases: [],
    });
    expect(result.verdict).toBeNull();
    expect(result.failureReason).toBe('NO_TEST_CASE');
  });

  it('single CE：编译错误从 stderr 取出，前端不再读不存在的 compileError 字段', async () => {
    server.use(
      http.post('*/api/questions/:slug/run', () =>
        HttpResponse.json(runSingleCe),
      ),
    );
    const response = await runQuestion('x', {
      code: 'x',
      mode: 'single',
      input: 'abc',
    });
    const view = buildRunResultView(response, 'single', { input: 'abc' });
    expect(view.kind).toBe('run-single');
    if (view.kind === 'run-single') {
      expect(view.compileError).toBeTruthy();
    }
  });
});

describe('SubmissionVO：一个后端 VO 只允许一份前端类型', () => {
  it('详情：逐用例统计与首个失败用例都能解出', () => {
    const submission = decodeSubmission(submissionDetail.data);
    expect(submission.status).toBe('done');
    expect(submission.verdict).toBe('WA');
    expect(submission.passedCount).toBe(0);
    expect(submission.totalCount).toBe(1);
    expect(submission.failedCase?.verdict).toBe('WA');
    expect(submission.results).toHaveLength(1);
    expect(submission.failureReason).toBeNull();
    expect(isSubmissionDetail(submission)).toBe(true);
  });

  it('列表：同一个 VO 的列表形态判为「非详情」', () => {
    const items = (submissionsByQuestion.data as unknown[]).map(
      decodeSubmission,
    );
    expect(items).toHaveLength(1);
    expect(items[0].passedCount ?? null).toBeNull();
    expect(isSubmissionDetail(items[0])).toBe(false);
  });

  it('排队中的提交 verdict 为 null 是合法契约，不是契约损坏', () => {
    const queued = decodeSubmission({
      id: 1,
      questionId: 2,
      slug: 's',
      questionTitle: 't',
      verdict: null,
      status: 'queued',
      timeMs: null,
      failureReason: null,
      createdAt: null,
      code: null,
      results: [],
      passedCount: null,
      totalCount: null,
      compileError: null,
      failedCase: null,
    });
    expect(queued.verdict).toBeNull();
    expect(queued.status).toBe('queued');
  });

  it('平台侧失败走 failureReason，不能伪装成 Verdict', () => {
    const failed = decodeSubmission({
      id: 2,
      questionId: 3,
      slug: 's',
      questionTitle: 't',
      verdict: null,
      failureReason: 'SYSTEM_ERROR',
      status: 'done',
      timeMs: null,
      createdAt: null,
    });
    expect(failed.verdict).toBeNull();
    expect(failed.failureReason).toBe('SYSTEM_ERROR');
  });

  it('OLE 是用户代码判定且可以被解码', () => {
    const result = decodeSubmission({
      id: 3,
      questionId: 3,
      slug: 's',
      questionTitle: 't',
      verdict: 'OLE',
      failureReason: null,
      status: 'done',
      timeMs: 1,
      createdAt: null,
    });
    expect(result.verdict).toBe('OLE');
  });

  it('未知 verdict 会被抓成 ContractError，而不是静默显示成别的判定', () => {
    expect(() =>
      decodeSubmission({
        id: 1,
        questionId: 2,
        slug: null,
        questionTitle: null,
        verdict: 'SOMETHING_NEW',
        status: 'done',
        timeMs: null,
        memory: null,
        createdAt: null,
      }),
    ).toThrow(ContractError);
  });

  it('未知 status 会被抓成 ContractError（它决定轮询是否停止）', () => {
    expect(() =>
      decodeSubmission({
        id: 1,
        questionId: 2,
        slug: null,
        questionTitle: null,
        verdict: null,
        status: 'finished',
        timeMs: null,
        memory: null,
        createdAt: null,
      }),
    ).toThrow(ContractError);
  });
});

describe('轮询接口走真实形状', () => {
  it('getSubmission 解出终态', async () => {
    server.use(
      http.get('*/api/submissions/:id', () =>
        HttpResponse.json(submissionDetail),
      ),
    );
    const submission = await getSubmission(66);
    expect(submission.status).toBe('done');
    expect(submission.verdict).toBe('WA');
  });

  it('submit 返回裸 id（不是对象）', async () => {
    server.use(
      http.post('*/api/questions/:slug/submit', () =>
        HttpResponse.json({ code: 0, data: 66, message: 'ok' }),
      ),
    );
    await expect(submitQuestion('x', 'code', 'java')).resolves.toBe(66);
  });
});

describe('列表与相邻题', () => {
  it('题库分页字段与后端 PageResult 一致', async () => {
    server.use(
      http.get('*/api/questions', () => HttpResponse.json(questionsList)),
    );
    const page = await listQuestions({ page: 1, size: 3 });
    expect(page.page).toBe(1);
    expect(page.size).toBe(3);
    expect(page.total).toBe(304);
    expect(page.records[0].slug).toBe(
      'longest-substring-without-repeating-characters',
    );
  });

  it('相邻题由后端给定，前端不再拉全量题库自己算', async () => {
    server.use(
      http.get('*/api/questions/:slug/neighbors', () =>
        HttpResponse.json(questionNeighbors),
      ),
    );
    const neighbors = await getNeighbors(
      'longest-substring-without-repeating-characters',
    );
    expect(neighbors.prev?.frontendId).toBe('剑指 Offer 31');
    expect(neighbors.next?.frontendId).toBe('4');
  });
});

describe('错误语义：四类失败必须可判别', () => {
  it('404 → HTTP 错误，保留后端 message', async () => {
    server.use(
      http.get('*/api/questions/:slug', () =>
        HttpResponse.json(error404, { status: 404 }),
      ),
    );
    const err = await apiFetch('/questions/nope').catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    const apiErr = err as ApiError;
    expect(apiErr.kind).toBe('http');
    expect(apiErr.status).toBe(404);
    expect(apiErr.message).toBe('题目不存在');
  });

  it('401 → 清 token 并通知全局跳登录（历史问题：页面永久空白）', async () => {
    server.use(
      http.get('*/api/questions', () =>
        HttpResponse.json(error401, { status: 401 }),
      ),
    );
    setToken('expired.jwt.token');
    const listener = vi.fn();
    const unsubscribe = onUnauthorized(listener);

    const err = await apiFetch('/questions').catch((e: unknown) => e);
    expect((err as ApiError).status).toBe(401);
    expect(listener).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem('codedojo.token')).toBeNull();

    unsubscribe();
  });

  it('HTTP 200 但 code≠0 → 业务错误，带上业务码', async () => {
    server.use(
      http.post('*/api/questions/:slug/submit', () =>
        HttpResponse.json(
          {
            code: 40002,
            data: null,
            message: '题目暂无可用测试用例，等待补充后即可提交',
          },
          { status: 200 },
        ),
      ),
    );
    const err = await submitQuestion('x', 'code').catch((e: unknown) => e);
    const apiErr = err as ApiError;
    expect(apiErr.kind).toBe('business');
    expect(apiErr.code).toBe(40002);
    expect(apiErr.message).toContain('暂无可用测试用例');
  });

  it('网络失败 → network（可重试），与「后端说不行」区分开', async () => {
    server.use(http.get('*/api/questions', () => HttpResponse.error()));
    const err = await apiFetch('/questions').catch((e: unknown) => e);
    expect((err as ApiError).kind).toBe('network');
  });

  it('主动取消 → aborted，调用方应静默忽略', async () => {
    clearToken();
    const controller = new AbortController();
    controller.abort();
    const err = await apiFetch('/questions', {
      signal: controller.signal,
    }).catch((e: unknown) => e);
    expect((err as ApiError).kind).toBe('aborted');
  });
});
