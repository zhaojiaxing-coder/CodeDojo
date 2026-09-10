import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { onUnauthorized } from '../api/client';
import { useToast } from '../hooks/useToast';

/**
 * 401 统一收口：任何在途请求拿到 401（JWT 过期）时，清 token 并跳到登录页。
 *
 * 原来的行为：`apiFetch` 只是把 401 抛成普通错误，各页面各自 `catch` 掉或者弹一条
 * toast，而 `RequireAuth` 只在**挂载时**检查一次 token —— 于是 JWT 一过期，
 * 页面就永久空白，用户不知道该干什么。
 */
export function useUnauthorizedRedirect(): void {
  const navigate = useNavigate();
  const { push } = useToast();

  useEffect(
    () =>
      onUnauthorized(() => {
        push('登录已过期，请重新登录', 'error');
        void navigate('/login', { replace: true });
      }),
    [navigate, push],
  );
}
