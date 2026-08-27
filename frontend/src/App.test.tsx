import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import App from './App';

describe('App 冒烟测试', () => {
  it('未登录时重定向到登录页并可正常渲染', async () => {
    localStorage.clear();
    render(<App />);

    expect(
      await screen.findByRole('button', { name: '登录' }),
    ).toBeInTheDocument();
    expect(screen.getByText('CodeDojo · ACM OJ')).toBeInTheDocument();
  });
});
