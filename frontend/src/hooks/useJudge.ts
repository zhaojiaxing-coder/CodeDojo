import { useCallback, useEffect, useRef, useState } from 'react';
import { errorMessage, isAborted } from '../api/client';
import {
  getSubmission,
  runQuestion,
  submitQuestion,
  type RunMode,
} from '../api/submissions';
import type { SubmissionVO } from '../api/types';
import {
  buildRunResultView,
  buildSubmitResultView,
  type ResultView,
} from '../lib/resultView';

/**
 * 「运行 / 提交 / 判题轮询」的唯一入口。
 *
 * 取代了原来分散在 `useSubmit` + `ProblemDetailPage` 里的三条逻辑，原因：
 *
 * 1. **轮询没有世代概念**：`poll(id)` 回来无条件 `setState` 并续排定时器，`start()` 只
 *    clearTimeout 就开新循环 —— 旧提交的在途响应可以把状态覆盖回去，于是一次提交能跑出
 *    两个轮询循环、每 800ms 发双份请求、面板显示旧提交的判定；
 * 2. **没有取消**：全仓库无 `AbortController`，卸载后在途请求仍然写状态；
 * 3. **停止条件只有 `status === 'done'`**：后端若卡在 queued/running，前端永久每 800ms 轮询；
 * 4. **用 React state 当互斥锁**：短路路径（⌘↵）通过 ref 调同一对 handler，
 *    同一 tick 连按即可并发触发 submit，正好命中上面的竞态。
 *
 * 这里分别用 **世代号（epoch）**、**AbortController**、**截止时间 + 退避**、
 * **ref 互斥锁** 逐条修掉。`nextPollDelay` 与 `shouldStopPolling` 是纯函数，单独测。
 */

export const POLL_INTERVAL_MS = 800;
export const POLL_SLOW_INTERVAL_MS = 2000;
export const POLL_MAX_INTERVAL_MS = 3000;

/** 判题最长等待时间：超过即认为平台侧异常，停止轮询并如实告知 */
export const POLL_DEADLINE_MS = 5 * 60 * 1000;

export type JudgePhase =
  | 'idle'
  /** POST /run 在途 */
  | 'running'
  /** POST /submit 在途 */
  | 'submitting'
  /** 已受理，轮询判题结果中 */
  | 'polling'
  | 'done'
  /** 平台侧失败（轮询出错 / 判题超时），与会话里的「用户代码没过」分开 */
  | 'failed';

export interface JudgeState {
  phase: JudgePhase;
  result: ResultView | null;
  /** 提交受理后的最新快照 */
  submission: SubmissionVO | null;
  /** 正在轮询 / 最近一次操作的提交 id */
  submissionId: number | null;
  /** 被「运行」打断、但服务端仍在判题的提交 id（结果可到提交记录查看） */
  abandonedSubmissionId: number | null;
  error: string | null;
}

const IDLE: JudgeState = {
  phase: 'idle',
  result: null,
  submission: null,
  submissionId: null,
  abandonedSubmissionId: null,
  error: null,
};

/** 轮询停止条件：进入终态 */
export function shouldStopPolling(submission: SubmissionVO): boolean {
  return submission.status === 'done';
}

/**
 * 若此刻正在轮询某次提交，新操作会打断它——返回被丢下的提交 id，
 * 供 UI 提示「结果仍在服务端，可到提交记录查看」。
 */
function abandonedFrom(state: JudgeState): number | null {
  return state.phase === 'polling' ? state.submissionId : null;
}

/**
 * 下一次轮询的间隔。
 *
 * 绝大多数提交在 1~2 次轮询内出结果，所以前 10 次保持 800ms 的响应速度；
 * 之后逐步退避，避免一道卡住的题让前端一直以最高频率打后端。
 */
export function nextPollDelay(attempt: number): number {
  if (attempt < 10) return POLL_INTERVAL_MS;
  if (attempt < 30) return POLL_SLOW_INTERVAL_MS;
  return POLL_MAX_INTERVAL_MS;
}

type PollFn = (
  id: number,
  epoch: number,
  attempt: number,
  startedAt: number,
) => Promise<void>;

export interface RunRequest {
  slug: string;
  code: string;
  language: string;
  mode: RunMode;
  input: string;
}

export interface SubmitRequest {
  slug: string;
  code: string;
  language: string;
}

export interface UseJudgeResult {
  state: JudgeState;
  /** 是否允许发起新操作（运行/提交共用一个互斥锁） */
  busy: boolean;
  run: (request: RunRequest) => Promise<void>;
  submit: (request: SubmitRequest) => Promise<void>;
  /** 关闭结果面板 */
  dismissResult: () => void;
}

export function useJudge(resetKey?: string): UseJudgeResult {
  const [state, setState] = useState<JudgeState>(IDLE);

  /** 世代号：任何一次「作废」都 +1，在途响应据此丢弃自己 */
  const epochRef = useRef(0);
  const timerRef = useRef<number | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  /**
   * 互斥锁放在 ref 里：state 更新是异步的，跨 tick 连按会漏（这正是原来
   * 「用 React state 当互斥锁」失效、快捷键盘路径能并发触发 submit 的原因）。
   *
   * 它**只覆盖 POST 在途的那一小段**，不覆盖轮询：轮询是可被打断的，
   * 打断后靠世代号作废即可（用户提交后想继续调代码是完全正常的行为，
   * 不应该被判题卡住）。
   */
  const postingRef = useRef(false);

  const clearTimer = useCallback(() => {
    if (timerRef.current != null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
  }, []);

  /** 作废当前操作：递增世代、清定时器、abort 在途请求 */
  const invalidate = useCallback(() => {
    epochRef.current += 1;
    clearTimer();
    abortRef.current?.abort();
    abortRef.current = null;
    return epochRef.current;
  }, [clearTimer]);

  useEffect(
    () => () => {
      // 卸载：作废一切在途请求，避免卸载后写状态
      invalidate();
      postingRef.current = false;
    },
    [invalidate],
  );

  /**
   * 换题重置：详情页换 slug 时组件**不会**重新挂载（router 上没有 key），所以判题状态
   * 会跨题残留——上一题的「解答错误」面板挂在下一题上，更糟的是在途轮询回来后，
   * 调用方会拿旧提交的 verdict 去标新题的做题状态（「你没做过的题显示已解决」）。
   *
   * 这里只作废与清空，不新造机制：复用 invalidate() 的世代号，在途响应自己会认出来。
   */
  const lastKeyRef = useRef(resetKey);
  useEffect(() => {
    if (lastKeyRef.current === resetKey) {
      return;
    }
    lastKeyRef.current = resetKey;
    invalidate();
    postingRef.current = false;
    setState(IDLE);
  }, [resetKey, invalidate]);

  /**
   * 轮询是自递归的，而 `useCallback` 初始化期间不能引用自身（react/immutability）。
   * 用 ref 持有自身，递归调用走 ref。
   */
  const pollRef = useRef<PollFn | null>(null);

  const poll: PollFn = useCallback(async (id, epoch, attempt, startedAt) => {
    if (epoch !== epochRef.current) return;

    const controller = new AbortController();
    abortRef.current = controller;

    let submission: SubmissionVO;
    try {
      submission = await getSubmission(id, controller.signal);
    } catch (err) {
      if (epoch !== epochRef.current || isAborted(err)) return;
      setState((prev) => ({
        ...prev,
        phase: 'failed',
        error: errorMessage(err, '获取判题结果失败'),
      }));
      return;
    }

    if (epoch !== epochRef.current) return;

    if (shouldStopPolling(submission)) {
      timerRef.current = null;
      setState((prev) => ({
        ...prev,
        phase: 'done',
        submission,
        result: buildSubmitResultView(submission) ?? prev.result,
      }));
      return;
    }

    if (Date.now() - startedAt > POLL_DEADLINE_MS) {
      timerRef.current = null;
      setState((prev) => ({
        ...prev,
        phase: 'failed',
        submission,
        result: {
          kind: 'platform-error',
          message:
            '判题等待超过 5 分钟仍未返回结果，已停止轮询。该提交仍在服务端队列中，稍后可在「提交记录」查看最终判定。',
        },
      }));
      return;
    }

    setState((prev) => ({ ...prev, phase: 'polling', submission }));
    timerRef.current = window.setTimeout(() => {
      void pollRef.current?.(id, epoch, attempt + 1, startedAt);
    }, nextPollDelay(attempt));
  }, []);

  useEffect(() => {
    pollRef.current = poll;
  }, [poll]);

  const run = useCallback(
    async (request: RunRequest) => {
      if (postingRef.current) return;
      postingRef.current = true;

      // 「运行」会接管结果面板：作废在途轮询，但如果它对应一次真实提交，
      // 记下 id 让 UI 提示用户结果仍在服务端（不要假装它没发生过）。
      const abandoned = abandonedFrom(state);
      const epoch = invalidate();

      setState({ ...IDLE, phase: 'running', abandonedSubmissionId: abandoned });

      try {
        const result = await runQuestion(request.slug, {
          code: request.code,
          language: request.language,
          mode: request.mode,
          input: request.mode === 'single' ? request.input : undefined,
        });
        if (epoch !== epochRef.current) return;
        setState((prev) => ({
          ...prev,
          phase: 'done',
          result: buildRunResultView(result, request.mode, {
            input: request.input,
          }),
        }));
      } catch (err) {
        if (isAborted(err)) return;
        setState((prev) => ({
          ...prev,
          phase: 'failed',
          result: {
            kind: 'platform-error',
            message: errorMessage(err, '运行失败'),
          },
        }));
      } finally {
        postingRef.current = false;
      }
    },
    [invalidate, state],
  );

  const submit = useCallback(
    async (request: SubmitRequest) => {
      if (postingRef.current) return;
      postingRef.current = true;

      const abandoned = abandonedFrom(state);
      const epoch = invalidate();

      setState({
        ...IDLE,
        phase: 'submitting',
        abandonedSubmissionId: abandoned,
      });

      let id: number;
      try {
        id = await submitQuestion(request.slug, request.code, request.language);
      } catch (err) {
        if (isAborted(err)) return;
        setState((prev) => ({
          ...prev,
          phase: 'failed',
          result: {
            kind: 'platform-error',
            message: errorMessage(err, '提交失败'),
          },
        }));
        return;
      } finally {
        // 互斥锁只覆盖 POST 在途：POST 一结束就放开，轮询阶段不占锁
        postingRef.current = false;
      }

      if (epoch !== epochRef.current) return;
      setState((prev) => ({ ...prev, phase: 'polling', submissionId: id }));
      void poll(id, epoch, 0, Date.now());
    },
    [invalidate, poll, state],
  );

  const dismissResult = useCallback(() => {
    setState((prev) => ({ ...prev, result: null }));
  }, []);

  const busy = state.phase === 'running' || state.phase === 'submitting';

  return { state, busy, run, submit, dismissResult };
}
