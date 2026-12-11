import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { login, register } from '../api/auth';
import {
  errorMessage,
  isAborted,
  setRole,
  setToken,
  setUsername,
} from '../api/client';

export default function LoginPage() {
  const navigate = useNavigate();
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [username, setUsernameState] = useState('');
  const [password, setPassword] = useState('');
  const [email, setEmail] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const response =
        mode === 'login'
          ? await login({ username, password })
          : await register({ username, password, email: email || undefined });
      setToken(response.token);
      setUsername(response.username || username);
      setRole(response.role || '');
      void navigate('/questions');
    } catch (err) {
      // 主动取消 / 超时取消的请求不产生用户可见的错误文案
      if (isAborted(err)) return;
      setError(errorMessage(err, '请求失败'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="login-page">
      <form className="login-card" onSubmit={handleSubmit}>
        <div className="logo-row">
          <span className="mark">A</span>
          <h1>CodeDojo · ACM OJ</h1>
        </div>
        <p className="sub">
          {mode === 'login' ? '登录以继续刷题' : '创建你的刷题账号'}
        </p>

        {error && <div className="login-error">{error}</div>}

        <div className="field">
          <label htmlFor="username">用户名</label>
          <input
            id="username"
            value={username}
            autoFocus
            autoComplete="username"
            onChange={(e) => setUsernameState(e.target.value)}
            required
          />
        </div>
        <div className="field">
          <label htmlFor="password">密码</label>
          <input
            id="password"
            type="password"
            value={password}
            autoComplete={
              mode === 'login' ? 'current-password' : 'new-password'
            }
            onChange={(e) => setPassword(e.target.value)}
            required
          />
        </div>
        {mode === 'register' && (
          <div className="field">
            <label htmlFor="email">邮箱（可选）</label>
            <input
              id="email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </div>
        )}

        <button className="btn-block" type="submit" disabled={busy}>
          {busy ? '提交中…' : mode === 'login' ? '登录' : '注册'}
        </button>
        <button
          className="btn-ghost"
          type="button"
          onClick={() => {
            setMode((m) => (m === 'login' ? 'register' : 'login'));
            setError('');
          }}
        >
          {mode === 'login' ? '没有账号？去注册' : '已有账号？去登录'}
        </button>
      </form>
    </div>
  );
}
