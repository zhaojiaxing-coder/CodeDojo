import { useCallback, useEffect, useRef, useState } from 'react';
import { getSubmission } from '../api/submissions';
import type { Submission } from '../api/types';

export type SubmitState =
  | { phase: 'idle' }
  | { phase: 'running'; submission: Submission }
  | { phase: 'done'; submission: Submission }
  | { phase: 'error'; message: string };

export const POLL_INTERVAL_MS = 800;

/** 轮询停止条件：只有 done 才停止 */
export function shouldStopPolling(submission: Submission): boolean {
  return submission.status === 'done';
}

/**
 * 提交后轮询 GET /api/submissions/{id}，直到 status === 'done'。
 */
export function useSubmit() {
  const [state, setState] = useState<SubmitState>({ phase: 'idle' });
  const timerRef = useRef<number | null>(null);

  const stop = useCallback(() => {
    if (timerRef.current != null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
  }, []);

  const poll = useCallback(
    async (id: number) => {
      try {
        const submission = await getSubmission(id);
        if (shouldStopPolling(submission)) {
          timerRef.current = null;
          setState({ phase: 'done', submission });
          return;
        }
        setState({ phase: 'running', submission });
        timerRef.current = window.setTimeout(() => {
          void poll(id);
        }, POLL_INTERVAL_MS);
      } catch (err) {
        timerRef.current = null;
        setState({
          phase: 'error',
          message: err instanceof Error ? err.message : '轮询失败',
        });
      }
    },
    [],
  );

  const start = useCallback(
    (id: number) => {
      stop();
      setState({ phase: 'running', submission: initialSubmission(id) });
      void poll(id);
    },
    [stop, poll],
  );

  useEffect(() => stop, [stop]);

  return { state, start, stop };
}

function initialSubmission(id: number): Submission {
  return {
    id,
    status: 'queued',
    verdict: null,
    passedCount: 0,
    totalCount: 0,
  };
}
