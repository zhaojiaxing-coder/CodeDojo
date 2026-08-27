import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import ResultPanel from './ResultPanel';
import type { ResultPanelData } from './ResultPanel';

describe('ResultPanel', () => {
  it('AC 渲染为绿色「通过」', () => {
    const data: ResultPanelData = {
      kind: 'run',
      verdict: 'AC',
      input: 'abcabcbb',
      expected: '3',
      output: '3',
      stderr: '',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    const verdict = screen.getByText('通过');
    expect(verdict.className).toContain('ac');
  });

  it('WA 渲染为红色「解答错误」并展示 输入/期望/你的输出', () => {
    const data: ResultPanelData = {
      kind: 'run',
      verdict: 'WA',
      input: 'dvdf',
      expected: '3',
      output: '2',
      stderr: 'System.err 调试信息',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('解答错误').className).toContain('wa');
    expect(screen.getByText('输入')).toBeInTheDocument();
    expect(screen.getByText('期望')).toBeInTheDocument();
    expect(screen.getByText('你的输出')).toBeInTheDocument();
    expect(screen.getByText('dvdf')).toBeInTheDocument();
    expect(screen.getByText('3')).toBeInTheDocument();
    expect(screen.getByText('2')).toBeInTheDocument();
    expect(screen.getByText('System.err 调试信息')).toBeInTheDocument();
  });

  it('× 点击触发 onClose', () => {
    const onClose = vi.fn();
    const data: ResultPanelData = { kind: 'run', verdict: 'AC', stderr: '' };
    render(<ResultPanel data={data} onClose={onClose} />);

    fireEvent.click(screen.getByRole('button', { name: '关闭结果' }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});
