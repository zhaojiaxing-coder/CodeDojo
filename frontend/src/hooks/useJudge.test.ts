import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../api/client';
import { getSubmission, runQuestion, submitQuestion } from '../api/submissions';
import type { SubmissionVO } from '../api/types';
import {
  POLL_DEADLINE_MS,
  POLL_INTERVAL_MS,
  POLL_MAX_INTERVAL_MS,
  POLL_SLOW_INTERVAL_MS,
  nextPollDelay,
  shouldStopPolling,
  useJudge,
} from './useJudge';

vi.mock('../api/submissions', () => ({
  getSubmission: vi.fn(),
  runQuestion: vi.fn(),
  submitQuestion: vi.fn(),
}));

const mockGet = vi.mocked(getSubmission);
const mockRun = vi.mocked(runQuestion);
const mockSubmit = vi.mocked(submitQuestion);

function submission(over: Partial<SubmissionVO> = {}): SubmissionVO {
  return {
    id: 1,
    questionId: 74,
    slug: 'longest-substring-without-repeating-characters',
    questionTitle: '无重复字符的最长子串',
    verdict: null,
    failureReason: null,
    status: 'queued',
    timeMs: null,
    createdAt: null,
    ...over,
  };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

const RUN_REQ = {
  slug: 'longest-substring-without-repeating-characters',
  code: 'code',
  language: 'java',
  mode: 'single' as const,
  input: 'abc',
};
const SUBMIT_REQ = {
  slug: 'longest-substring-without-repeating-characters',
  code: 'code',
  language: 'java',
};

describe('退避与停止条件（纯函数）', () => {
  it('前 10 次保持 800ms，之后逐级退避到上限', () => {
    expect(nextPollDelay(0)).toBe(POLL_INTERVAL_MS);
    expect(nextPollDelay(9)).toBe(POLL_INTERVAL_MS);
    expect(nextPollDelay(10)).toBe(POLL_SLOW_INTERVAL_MS);
    expect(nextPollDelay(29)).toBe(POLL_SLOW_INTERVAL_MS);
    expect(nextPollDelay(30)).toBe(POLL_MAX_INTERVAL_MS);
    expect(nextPollDelay(1000)).toBe(POLL_MAX_INTERVAL_MS);
  });

  it('只有 done 才停止', () => {
    expect(shouldStopPolling(submission({ status: 'queued' }))).toBe(false);
    expect(shouldStopPolling(submission({ status: 'running' }))).toBe(false);
    expect(shouldStopPolling(submission({ status: 'done' }))).toBe(true);
  });
});

describe('useJudge', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    mockGet.mockReset();
    mockRun.mockReset();
    mockSubmit.mockReset();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('提交后轮询到 done 才停，并把结果转成统一视图模型', async () => {
    mockSubmit.mockResolvedValue(66);
    mockGet
      .mockResolvedValueOnce(submission({ id: 66, status: 'running' }))
      .mockResolvedValueOnce(
        submission({
          id: 66,
          status: 'done',
          verdict: 'AC',
          passedCount: 3,
          totalCount: 3,
        }),
      );

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });
    expect(result.current.state.phase).toBe('polling');
    expect(result.current.state.submissionId).toBe(66);
    expect(mockGet).toHaveBeenCalledTimes(1);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
    });

    expect(result.current.state.phase).toBe('done');
    expect(result.current.state.result?.kind).toBe('submit');
    if (result.current.state.result?.kind === 'submit') {
      expect(result.current.state.result.verdict).toBe('AC');
      expect(result.current.state.result.passedCount).toBe(3);
    }

    // done 之后不再继续轮询
    await act(async () => {
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS * 5);
    });
    expect(mockGet).toHaveBeenCalledTimes(2);
  });

  it('同一 tick 连按提交只发一次请求（互斥锁在 ref 里，不是 state）', async () => {
    mockSubmit.mockResolvedValue(1);
    mockGet.mockResolvedValue(submission({ status: 'done', verdict: 'AC' }));

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await Promise.all([
        result.current.submit(SUBMIT_REQ),
        result.current.submit(SUBMIT_REQ),
      ]);
    });

    expect(mockSubmit).toHaveBeenCalledTimes(1);
  });

  it('旧提交的迟到响应不得覆盖新操作，也不得续排定时器（世代校验）', async () => {
    const late = deferred<SubmissionVO>();
    mockSubmit.mockResolvedValue(66);
    mockGet.mockReturnValueOnce(late.promise);
    mockRun.mockResolvedValue({
      verdict: 'OK',
      failureReason: null,
      stdout: '3\n',
      stderr: '',
      timeMs: 12,
      cases: [],
    });

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });
    expect(result.current.state.phase).toBe('polling');

    // 用户在判题期间继续调代码：运行接管面板，旧轮询被作废
    await act(async () => {
      await result.current.run(RUN_REQ);
    });
    expect(result.current.state.result?.kind).toBe('run-single');
    expect(result.current.state.abandonedSubmissionId).toBe(66);

    // 旧提交的响应此刻才回来
    await act(async () => {
      late.resolve(submission({ id: 66, status: 'done', verdict: 'WA' }));
      await late.promise;
    });

    expect(result.current.state.phase).toBe('done');
    expect(result.current.state.result?.kind).toBe('run-single');
    if (result.current.state.result?.kind === 'run-single') {
      expect(result.current.state.result.verdict).toBe('OK');
    }
    // 没有被旧响应装回轮询定时器
    await act(async () => {
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS * 5);
    });
    expect(mockGet).toHaveBeenCalledTimes(1);
  });

  it('后端卡在 queued 时不会永久轮询：超过截止时间进入 failed', async () => {
    mockSubmit.mockResolvedValue(7);
    mockGet.mockResolvedValue(submission({ id: 7, status: 'queued' }));

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });

    await act(async () => {
      await vi.advanceTimersByTimeAsync(
        POLL_DEADLINE_MS + POLL_MAX_INTERVAL_MS * 2,
      );
    });

    expect(result.current.state.phase).toBe('failed');
    expect(result.current.state.result?.kind).toBe('platform-error');
  });

  it('轮询请求失败时进入 failed，并给出可重试的语义（而不是静默卡住）', async () => {
    mockSubmit.mockResolvedValue(8);
    mockGet.mockRejectedValue(new ApiError('network', '网络异常'));

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });

    expect(result.current.state.phase).toBe('failed');
    expect(result.current.state.error).toContain('网络异常');
  });

  it('卸载时 abort 在途轮询请求', async () => {
    const late = deferred<SubmissionVO>();
    let captured: AbortSignal | undefined;
    mockSubmit.mockResolvedValue(9);
    mockGet.mockImplementation((_id, signal) => {
      captured = signal;
      return late.promise;
    });

    const { result, unmount } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });
    expect(captured?.aborted).toBe(false);

    unmount();
    expect(captured?.aborted).toBe(true);
  });

  it('「运行」跑通（后端返回 OK）被判为成功', async () => {
    mockRun.mockResolvedValue({
      verdict: 'OK',
      failureReason: null,
      stdout: '8\n',
      stderr: '',
      timeMs: 83,
      cases: [],
    });

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.run(RUN_REQ);
    });

    expect(result.current.state.result?.kind).toBe('run-single');
    if (result.current.state.result?.kind === 'run-single') {
      expect(result.current.state.result.verdict).toBe('OK');
      expect(result.current.state.result.output).toBe('8\n');
    }
  });

  it('提交被后端拒绝时展示平台错误，而不是假装还在判题', async () => {
    mockSubmit.mockRejectedValue(
      new ApiError('business', '题目暂无可用测试用例，等待补充后即可提交', {
        code: 40002,
      }),
    );

    const { result } = renderHook(() => useJudge());

    await act(async () => {
      await result.current.submit(SUBMIT_REQ);
    });

    expect(result.current.state.phase).toBe('failed');
    expect(result.current.state.result?.kind).toBe('platform-error');
    if (result.current.state.result?.kind === 'platform-error') {
      expect(result.current.state.result.message).toContain('暂无可用测试用例');
    }
  });
});

describe('useJudge 换题重置', () => {
  /**
   * 详情页换 slug 时组件**不会**重新挂载（router 上没有 key，也不能加——加了会绕过
   * useCodeWorkspace 的「先落盘再装载」，把草稿弄丢）。所以判题状态必须由 resetKey 主动清掉，
   * 否则上一题的「解答错误」会挂在下一题上。
   */
  it('resetKey 变化后不再保留上一题的判题结果', async () => {
    mockSubmit.mockResolvedValue(1);
    mockGet.mockResolvedValue(
      submission({
        status: 'done',
        verdict: 'AC',
        passedCount: 1,
        totalCount: 1,
      }),
    );

    const { result, rerender } = renderHook(({ key }) => useJudge(key), {
      initialProps: { key: 'two-sum' as string | undefined },
    });

    await act(async () => {
      await result.current.submit({
        slug: 'two-sum',
        code: 'c',
        language: 'Java',
      });
    });
    expect(result.current.state.phase).toBe('done');
    expect(result.current.state.result).not.toBeNull();

    rerender({ key: 'lru-cache' });
    await act(async () => {});

    expect(result.current.state.phase).toBe('idle');
    expect(result.current.state.result).toBeNull();
  });
});
