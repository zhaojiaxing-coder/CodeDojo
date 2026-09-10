import { apiFetch } from './client';
import type { AuthUser } from './types';

export interface LoginPayload {
  username: string;
  password: string;
}

export interface RegisterPayload {
  username: string;
  password: string;
  email?: string;
}

/** 登录：POST /api/auth/login → JWT */
export function login(
  payload: LoginPayload,
  signal?: AbortSignal,
): Promise<AuthUser> {
  return apiFetch<AuthUser>('/auth/login', {
    method: 'POST',
    body: JSON.stringify(payload),
    signal,
  });
}

/** 注册：POST /api/auth/register → JWT */
export function register(
  payload: RegisterPayload,
  signal?: AbortSignal,
): Promise<AuthUser> {
  return apiFetch<AuthUser>('/auth/register', {
    method: 'POST',
    body: JSON.stringify(payload),
    signal,
  });
}
