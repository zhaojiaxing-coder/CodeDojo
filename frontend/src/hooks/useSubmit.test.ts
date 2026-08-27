import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getSubmission } from '../api/submissions';
import type { Submission } from '../api/types';
import { POLL_INTERVAL_MS, shouldStopPolling, useSubmit } from './useSubmit';

vi.mock('../api/submissions', () => ({
  getSubmission: vi.fn(),
}));

const mockGetSubmission = vi.mocked(getSubmission);

function sub(status: Submission['status']): Submission {
  return { id: 1, status, verdict: null, passedCount: 0, totalCount: 0 };
}

describe('shouldStopPolling', () => {
  it('只有 done 才停止轮询', () => {
    expect(shouldStopPolling(sub('queued'))).toBe(false);
    expect(shouldStopPolling(sub('running'))).toBe(false);
    expect(shouldStopPolling(sub('done'))).toBe(true);
  });
});

describe('useSubmit', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    mockGetSubmission.mockReset();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('轮询直到 done 才停止', async () => {
    mockGetSubmission
      .mockResolvedValueOnce(sub('queued'))
      .mockResolvedValueOnce({
        ...sub('done'),
        verdict: 'AC',
        passedCount: 3,
        totalCount: 3,
      });

    const { result } = renderHook(() => useSubmit());

    await act(async () => {
      result.current.start(1);
    });

    expect(result.current.state.phase).toBe('running');
    expect(mockGetSubmission).toHaveBeenCalledTimes(1);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
    });

    expect(result.current.state.phase).toBe('done');
    expect(mockGetSubmission).toHaveBeenCalledTimes(2);
    if (result.current.state.phase === 'done') {
      expect(result.current.state.submission.verdict).toBe('AC');
    }

    // done 之后不再继续轮询
    await act(async () => {
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS * 3);
    });
    expect(mockGetSubmission).toHaveBeenCalledTimes(2);
  });
});
