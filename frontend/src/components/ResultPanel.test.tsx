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

  it('official 模式渲染逐用例列表（✅❌，且无 stderr 块）', () => {
    const data: ResultPanelData = {
      kind: 'run',
      verdict: 'WA',
      timeMs: 12,
      cases: [
        { input: 'abc', expected: '3', actualOutput: '3', verdict: 'AC' },
        { input: 'dvdf', expected: '3', actualOutput: '2', verdict: 'WA' },
      ],
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('✓')).toBeInTheDocument();
    expect(screen.getByText('✗')).toBeInTheDocument();
    expect(screen.getByText('abc')).toBeInTheDocument();
    expect(screen.getByText('dvdf')).toBeInTheDocument();
    expect(
      screen.queryByText('标准错误 stderr（调试打印）'),
    ).not.toBeInTheDocument();
  });
});
