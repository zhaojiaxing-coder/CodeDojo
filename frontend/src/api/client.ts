/**
 * fetch 封装：自动带 JWT、统一解 `{ code, data, message }`、统一错误语义。
 *
 * 错误语义（`ApiErrorKind`）——调用方按 kind 分流，不要再靠猜 message：
 *
 * | kind       | 触发条件                                   | 调用方该做什么                    |
 * | ---------- | ------------------------------------------ | --------------------------------- |
 * | `network`  | fetch 直接 reject（断网 / DNS / 连接被拒） | 可重试，提示「网络异常」          |
 * | `timeout`  | 超过 `timeoutMs`                           | 可重试；要如实告知用户            |
 * | `aborted`  | 调用方主动 abort（组件卸载 / 取消）        | **静默忽略**，绝不要 push toast   |
 * | `http`     | HTTP 非 2xx                                | 401 交给 `onUnauthorized` 统一处理 |
 * | `business` | HTTP 2xx 但 `code !== 0`                   | 直接展示 message                  |
 * | `contract` | 响应能解析但字段不符合契约（见 decode.ts） | 视为缺陷，应上报                  |
 */

import { ContractError } from './decode';

const TOKEN_KEY = 'codedojo.token';
const USERNAME_KEY = 'codedojo.username';
const ROLE_KEY = 'codedojo.role';

/** 默认超时：判题编译上限 10s + 运行 5s，30s 足够，同时避免请求永久挂起 */
export const DEFAULT_TIMEOUT_MS = 30_000;

/** 后端统一返回结构 */
export interface ApiEnvelope<T> {
  code: number;
  data: T;
  message: string;
}

export type ApiErrorKind =
  'http' | 'business' | 'network' | 'timeout' | 'aborted' | 'contract';

export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  /** HTTP 状态码；非 HTTP 错误时为 0 */
  readonly status: number;
  /** 后端业务码（envelope.code）；无业务码时为 0 */
  readonly code: number;

  constructor(
    kind: ApiErrorKind,
    message: string,
    opts: { status?: number; code?: number } = {},
  ) {
    super(message);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = opts.status ?? 0;
    this.code = opts.code ?? 0;
  }
}

/** 资源不存在（题目/提交/题单被删或链接写错） */
export function isNotFound(err: unknown): boolean {
  return err instanceof ApiError && err.status === 404;
}

/**
 * 调用方**主动取消**（组件卸载 / 被更新的请求取代 / 依赖变化）导致的错误。
 * 这类错误必须静默——用户没做错任何事，弹 toast 只会是噪音。
 *
 * 注意这里**不**包含 `timeout`：客户端超时意味着请求真的没能在时限内完成，
 * 用户需要知道（否则只会看到一个永远转不完的圈）。判断超时用 `isTimeout`。
 */
export function isAborted(err: unknown): boolean {
  return err instanceof ApiError && err.kind === 'aborted';
}

/** 客户端超时：与主动取消区分开，应当如实告知用户 */
export function isTimeout(err: unknown): boolean {
  return err instanceof ApiError && err.kind === 'timeout';
}

/** 需要展示给用户的错误文案 */
export function errorMessage(err: unknown, fallback = '操作失败'): string {
  if (err instanceof ApiError || err instanceof ContractError)
    return err.message;
  if (err instanceof Error && err.message) return err.message;
  return fallback;
}

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token);
}

export function clearToken(): void {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USERNAME_KEY);
  localStorage.removeItem(ROLE_KEY);
}

export function getUsername(): string {
  return localStorage.getItem(USERNAME_KEY) ?? '我';
}

export function setUsername(username: string): void {
  localStorage.setItem(USERNAME_KEY, username);
}

/** 管理端入口按角色显示；后端每个管理接口仍有独立的 @PreAuthorize。 */
export function getRole(): string {
  return localStorage.getItem(ROLE_KEY) ?? '';
}

export function setRole(role: string): void {
  localStorage.setItem(ROLE_KEY, role);
}

export function isAdmin(): boolean {
  return getRole() === 'ADMIN';
}

export function isAuthenticated(): boolean {
  return getToken() != null;
}

/**
 * 401 统一处理：在途请求拿到 401（JWT 过期）时通知全局，
 * 由 `useUnauthorizedRedirect` 清 token 并跳登录页。
 * 历史问题：401 没有任何处理路径，JWT 过期后页面永久空白。
 */
type UnauthorizedListener = () => void;

const unauthorizedListeners = new Set<UnauthorizedListener>();

export function onUnauthorized(listener: UnauthorizedListener): () => void {
  unauthorizedListeners.add(listener);
  return () => {
    unauthorizedListeners.delete(listener);
  };
}

function notifyUnauthorized(): void {
  clearToken();
  for (const listener of unauthorizedListeners) listener();
}

const BASE_URL: string =
  (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '/api';

/** 业务码里表示「未登录 / 未授权」的两个值（见后端 ErrorCode） */
const UNAUTHORIZED_CODES = new Set([40100, 40101]);

/**
 * 解析错误响应体。
 * 后端 `GlobalExceptionHandler` 同时给出 HTTP 状态码和业务码，两个都要保留：
 * 状态码用于分流（401 要跳登录），业务码用于精确判断原因。
 */
async function parseError(
  response: Response,
): Promise<{ message: string; code: number }> {
  try {
    const body = (await response.json()) as Partial<ApiEnvelope<unknown>>;
    const code = typeof body.code === 'number' ? body.code : 0;
    if (typeof body.message === 'string' && body.message) {
      return { message: body.message, code };
    }
    return { message: `请求失败（HTTP ${response.status}）`, code };
  } catch {
    // 非 JSON 错误体（例如反向代理返回的 HTML 错误页）
    return { message: `请求失败（HTTP ${response.status}）`, code: 0 };
  }
}

/** 把调用方的 signal 与超时合并成一个 signal；调用方未提供时只保留超时 */
function withTimeout(
  signal: AbortSignal | undefined,
  timeoutMs: number,
): { signal: AbortSignal | undefined; cleanup: () => void } {
  if (timeoutMs <= 0 || typeof AbortController === 'undefined') {
    return { signal, cleanup: () => {} };
  }
  const controller = new AbortController();
  const timer = window.setTimeout(() => {
    controller.abort(new DOMException('timeout', 'TimeoutError'));
  }, timeoutMs);
  const cleanup = () => window.clearTimeout(timer);

  if (!signal) return { signal: controller.signal, cleanup };

  if (signal.aborted) {
    controller.abort(signal.reason);
    return { signal: controller.signal, cleanup };
  }
  const onAbort = () => controller.abort(signal.reason);
  signal.addEventListener('abort', onAbort, { once: true });
  return {
    signal: controller.signal,
    cleanup: () => {
      cleanup();
      signal.removeEventListener('abort', onAbort);
    },
  };
}

export interface ApiFetchOptions extends RequestInit {
  /** 超时毫秒数；0 表示不超时。默认 `DEFAULT_TIMEOUT_MS` */
  timeoutMs?: number;
}

/**
 * 发送请求并返回 `data` 字段。
 * - 自动附加 `Authorization: Bearer <token>`
 * - 支持 `signal`（组件卸载时取消）
 * - 统一解包 `{ code, data, message }`
 * - 一切失败都抛 `ApiError`，携带可判别的 `kind`
 */
export async function apiFetch<T>(
  path: string,
  opts: ApiFetchOptions = {},
): Promise<T> {
  const { timeoutMs = DEFAULT_TIMEOUT_MS, ...init } = opts;
  const headers = new Headers(init.headers);
  if (init.body != null) {
    headers.set('Content-Type', 'application/json');
  }
  const token = getToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const { signal, cleanup } = withTimeout(init.signal ?? undefined, timeoutMs);

  let response: Response;
  try {
    response = await fetch(`${BASE_URL}${path}`, { ...init, headers, signal });
  } catch {
    if (signal?.aborted) {
      const timedOut =
        (signal.reason as DOMException | undefined)?.name === 'TimeoutError';
      throw new ApiError(
        timedOut ? 'timeout' : 'aborted',
        timedOut ? '请求超时' : '请求已取消',
      );
    }
    throw new ApiError('network', '网络异常，请检查后端是否已启动');
  } finally {
    cleanup();
  }

  if (!response.ok) {
    const { message, code } = await parseError(response);
    if (response.status === 401 || UNAUTHORIZED_CODES.has(code)) {
      notifyUnauthorized();
    }
    throw new ApiError('http', message, { status: response.status, code });
  }

  let body: ApiEnvelope<T>;
  try {
    body = (await response.json()) as ApiEnvelope<T>;
  } catch {
    throw new ApiError('http', `响应不是合法 JSON（HTTP ${response.status}）`, {
      status: response.status,
    });
  }

  if (
    body == null ||
    typeof body !== 'object' ||
    typeof body.code !== 'number'
  ) {
    throw new ApiError('business', '响应缺少 code 字段，后端契约不符');
  }
  if (body.code !== 0) {
    if (UNAUTHORIZED_CODES.has(body.code)) notifyUnauthorized();
    throw new ApiError('business', body.message || '未知错误', {
      code: body.code,
      status: response.status,
    });
  }
  return body.data;
}
