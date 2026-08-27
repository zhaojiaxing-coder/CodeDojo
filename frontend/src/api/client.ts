/**
 * fetch 封装：自动带 JWT、统一解 `{ code, data, message }`、code ≠ 0 抛 ApiError。
 */

const TOKEN_KEY = 'codedojo.token';
const USERNAME_KEY = 'codedojo.username';

/** 后端统一返回结构 */
export interface ApiEnvelope<T> {
  code: number;
  data: T;
  message: string;
}

export class ApiError extends Error {
  readonly code: number;

  constructor(code: number, message: string) {
    super(message);
    this.name = 'ApiError';
    this.code = code;
  }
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
}

export function getUsername(): string {
  return localStorage.getItem(USERNAME_KEY) ?? '我';
}

export function setUsername(username: string): void {
  localStorage.setItem(USERNAME_KEY, username);
}

export function isAuthenticated(): boolean {
  return getToken() != null;
}

const BASE_URL: string =
  (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '/api';

async function parseErrorMessage(res: Response): Promise<string> {
  try {
    const body = (await res.json()) as Partial<ApiEnvelope<unknown>>;
    if (typeof body.message === 'string' && body.message) return body.message;
  } catch {
    // ignore non-JSON error bodies
  }
  return `请求失败（HTTP ${res.status}）`;
}

/**
 * 发送请求并返回 `data` 字段。
 * - 自动附加 `Authorization: Bearer <token>`
 * - 统一解包 `{ code, data, message }`
 * - HTTP 非 2xx 或 `code !== 0` 时抛 `ApiError`
 */
export async function apiFetch<T>(
  path: string,
  opts: RequestInit = {},
): Promise<T> {
  const headers = new Headers(opts.headers);
  if (opts.body != null) {
    headers.set('Content-Type', 'application/json');
  }
  const token = getToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const res = await fetch(`${BASE_URL}${path}`, { ...opts, headers });

  if (!res.ok) {
    throw new ApiError(res.status, await parseErrorMessage(res));
  }

  const body = (await res.json()) as ApiEnvelope<T>;
  if (body.code !== 0) {
    throw new ApiError(body.code, body.message || '未知错误');
  }
  return body.data;
}
