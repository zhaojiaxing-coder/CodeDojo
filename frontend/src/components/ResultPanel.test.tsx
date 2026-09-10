import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { ResultView } from '../lib/resultView';
import ResultPanel from './ResultPanel';

describe('ResultPanel', () => {
  it('「运行」跑通（OK）渲染为绿色「运行成功」', () => {
    const data: ResultView = {
      kind: 'run-single',
      verdict: 'OK',
      timeMs: 83,
      input: 'abcabcbb',
      output: '8\n',
      stderr: '',
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    const verdict = screen.getByText('运行成功');
    expect(verdict.className).toContain('ac');
    expect(verdict.className).not.toContain('wa');
  });

  it('WA 渲染为红色「解答错误」并展示 输入/期望/你的输出', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 39,
      passedCount: 0,
      totalCount: 1,
      results: [],
      failedCase: {
        judgeCaseId: 87,
        input: 'dvdf',
        expected: '3',
        verdict: 'WA',
        actualOutput: '2',
        timeMs: 39,
      },
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('解答错误').className).toContain('wa');
    expect(screen.getByText('dvdf')).toBeInTheDocument();
    expect(screen.getByText('2')).toBeInTheDocument();
    expect(screen.getByText(/0\/1 用例通过/)).toBeInTheDocument();
  });

  it('× 点击触发 onClose', () => {
    const onClose = vi.fn();
    const data: ResultView = {
      kind: 'run-single',
      verdict: 'OK',
      timeMs: 1,
      input: '',
      output: '',
      stderr: '',
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={onClose} />);

    fireEvent.click(screen.getByRole('button', { name: '关闭结果' }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('official 模式渲染逐用例列表（且不显示 stderr 调试块）', () => {
    const data: ResultView = {
      kind: 'run-official',
      verdict: 'WA',
      timeMs: 12,
      compileError: null,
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

  it('official 模式编译错误必须显示编译错误原文（回归：原来只有一句红字）', () => {
    const data: ResultView = {
      kind: 'run-official',
      verdict: 'CE',
      timeMs: 0,
      cases: [],
      compileError: 'Main.java:1: 错误: 非法的类型开始\n4 个错误',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(
      screen.getByText('编译错误', { selector: '.r-verdict' }),
    ).toBeInTheDocument();
    expect(screen.getByTestId('compile-error')).toHaveTextContent(
      '非法的类型开始',
    );
  });

  it('平台侧判定与「你的代码没过」在视觉上分开', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'NO_TEST_CASE',
      timeMs: null,
      passedCount: 0,
      totalCount: 0,
      results: [],
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('暂无测试用例').className).toContain('sys');
    expect(screen.getByText(/不是你的代码没过/)).toBeInTheDocument();
  });

  it('平台异常（轮询超时/网络故障）单独成一种面板', () => {
    const data: ResultView = {
      kind: 'platform-error',
      message: '判题等待超过 5 分钟仍未返回结果，已停止轮询。',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('平台异常')).toBeInTheDocument();
    expect(screen.getByText(/已停止轮询/)).toBeInTheDocument();
  });
});
