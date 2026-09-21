import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import AsyncStateBlock from './AsyncStateBlock';
import type { AsyncState } from '../hooks/useResource';

describe('AsyncStateBlock', () => {
  it('加载中 → 「加载中…」，不谎报空态', () => {
    render(
      <AsyncStateBlock
        state={{ status: 'loading' }}
        errorLabel="X 加载失败"
        empty="暂无 X"
      />,
    );
    expect(screen.getByText('加载中…')).toBeInTheDocument();
    expect(screen.queryByText('暂无 X')).not.toBeInTheDocument();
  });

  it('失败 → 「前缀：原因」+ 重试，点了真的重试', async () => {
    const retry = vi.fn();
    const state: AsyncState<string[]> = {
      status: 'error',
      error: new Error('boom'),
      message: '网络不可用',
      retry,
    };
    render(
      <AsyncStateBlock state={state} errorLabel="X 加载失败" empty="暂无 X" />,
    );

    expect(screen.getByText(/X 加载失败：网络不可用/)).toBeInTheDocument();
    expect(screen.queryByText('暂无 X')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: '重试' }));
    expect(retry).toHaveBeenCalledTimes(1);
  });

  it('成功且为空数组 → 空态文案，不渲染内容', () => {
    render(
      <AsyncStateBlock
        state={{ status: 'ready', data: [] }}
        errorLabel="X 加载失败"
        empty="暂无 X"
      >
        {() => <span>内容</span>}
      </AsyncStateBlock>,
    );
    expect(screen.getByText('暂无 X')).toBeInTheDocument();
    expect(screen.queryByText('内容')).not.toBeInTheDocument();
  });

  it('成功且非空 → 只渲染内容，且把数据交给 children', () => {
    render(
      <AsyncStateBlock
        state={{ status: 'ready', data: ['a', 'b'] }}
        errorLabel="X 加载失败"
        empty="暂无 X"
      >
        {(rows) => <span>内容 {rows.join(',')}</span>}
      </AsyncStateBlock>,
    );
    expect(screen.getByText('内容 a,b')).toBeInTheDocument();
    expect(screen.queryByText('暂无 X')).not.toBeInTheDocument();
  });

  /**
   * 空口径必须能覆盖：收藏页摘掉最后一行后 `rows` 为空而 `state.data` 仍有一条，
   * 默认的「空数组」判定在这里会得出「非空」，于是既不显示空态也不显示内容。
   */
  it('isEmpty 覆盖默认判定', () => {
    render(
      <AsyncStateBlock
        state={{ status: 'ready', data: ['还留在服务端的那条'] }}
        errorLabel="X 加载失败"
        empty="暂无 X"
        isEmpty={() => true}
      />,
    );
    expect(screen.getByText('暂无 X')).toBeInTheDocument();
  });

  it('对象载荷不会被当成空数组', () => {
    render(
      <AsyncStateBlock
        state={{ status: 'ready', data: { total: 0 } }}
        errorLabel="X 加载失败"
        empty="暂无 X"
      >
        {() => <span>内容</span>}
      </AsyncStateBlock>,
    );
    expect(screen.getByText('内容')).toBeInTheDocument();
  });
});
