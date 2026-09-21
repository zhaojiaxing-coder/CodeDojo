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

  it('隐藏用例失败时说明「不提供输入与期望」，而不是留一个没解释的空格', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 39,
      passedCount: 2,
      totalCount: 3,
      results: [],
      failedCase: {
        judgeCaseId: 99,
        input: null,
        expected: null,
        verdict: 'WA',
        actualOutput: '41',
        timeMs: 39,
      },
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getAllByText(/隐藏用例，不提供输入与期望输出/).length).toBe(2);
    expect(screen.getByText('41')).toBeInTheDocument();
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
      kind: 'platform-error',
      message: '暂无测试用例',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('平台异常').className).toContain('sys');
    expect(screen.getByText('暂无测试用例')).toBeInTheDocument();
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
  it('提交结果展示全部用例的通过/失败总览（后端已返回 results[]）', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 40,
      passedCount: 2,
      totalCount: 4,
      results: [
        {
          judgeCaseId: 1,
          input: 'a',
          expected: '1',
          verdict: 'AC',
          actualOutput: '1',
          timeMs: 3,
        },
        {
          judgeCaseId: 2,
          input: 'b',
          expected: '2',
          verdict: 'AC',
          actualOutput: '2',
          timeMs: 3,
        },
        {
          judgeCaseId: 3,
          input: 'cc',
          expected: '3',
          verdict: 'WA',
          actualOutput: '9',
          timeMs: 4,
        },
        {
          judgeCaseId: 4,
          input: 'ddd',
          expected: '4',
          verdict: 'RE',
          actualOutput: '',
          timeMs: 5,
        },
      ],
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    const strip = screen.getByTestId('case-strip');
    expect(strip.children).toHaveLength(4);
    expect(strip.textContent).toContain('1 ✓');
    expect(strip.textContent).toContain('3 ✗');
    // 未通过的用例展开明细
    expect(screen.getByText('用例 3 未通过')).toBeInTheDocument();
    expect(screen.getByText('用例 4 未通过')).toBeInTheDocument();
    // 通过的不展开
    expect(screen.queryByText('用例 1 未通过')).not.toBeInTheDocument();
    expect(screen.getByText('cc')).toBeInTheDocument();
  });

  it('用例很多时只展开前 8 个未通过的并说明', () => {
    const results = Array.from({ length: 12 }, (_, i) => ({
      judgeCaseId: i + 1,
      input: `in${i}`,
      expected: 'x',
      verdict: 'WA' as const,
      actualOutput: 'y',
      timeMs: 1,
    }));
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 40,
      passedCount: 0,
      totalCount: 12,
      results,
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByTestId('case-strip').children).toHaveLength(12);
    expect(screen.getByText('用例 8 未通过')).toBeInTheDocument();
    expect(screen.queryByText('用例 9 未通过')).not.toBeInTheDocument();
    expect(screen.getByText(/只展开前 8 个未通过的明细/)).toBeInTheDocument();
  });
});
