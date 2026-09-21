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
        source: 'official',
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
    expect(screen.getByText(/已通过 0% 的用例/)).toBeInTheDocument();
    // 官方示例不打徽章：它本来就是做题页上给用户看的材料
    expect(screen.queryByTestId('case-source-badge')).not.toBeInTheDocument();
  });

  it('非官方用例的输入与期望照常展示，只多一枚来源徽章', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 39,
      passedCount: 0,
      totalCount: 1,
      results: [
        {
          judgeCaseId: 99,
          source: 'ai',
          input: '9 99',
          expected: '108',
          verdict: 'WA',
          actualOutput: '107',
          timeMs: 39,
        },
      ],
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    // 规则变更前这里是「（隐藏用例，不提供输入与期望输出）」，现在内容必须原样出现
    expect(screen.getByText('9 99')).toBeInTheDocument();
    expect(screen.getByText('108')).toBeInTheDocument();
    expect(screen.getByText('107')).toBeInTheDocument();
    expect(screen.getByTestId('case-source-badge')).toHaveTextContent(
      'AI 补充用例',
    );
  });

  it('用例已被删除时渲染占位符，而不是伪装成空输入', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 39,
      passedCount: 2,
      totalCount: 3,
      results: [],
      failedCase: {
        judgeCaseId: 99,
        source: null,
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

    expect(screen.getAllByText('—')).toHaveLength(2);
    expect(screen.getByText('41')).toBeInTheDocument();
    // 来源查不到就不打徽章，不能猜成「官方示例」
    expect(screen.queryByTestId('case-source-badge')).not.toBeInTheDocument();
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
  it('未通过时只展开那一条失败用例，已通过的不展开', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'WA',
      timeMs: 40,
      passedCount: 2,
      totalCount: 4,
      results: [
        {
          judgeCaseId: 1,
          source: 'official',
          input: 'a',
          expected: '1',
          verdict: 'AC',
          actualOutput: '1',
          timeMs: 3,
        },
        {
          judgeCaseId: 2,
          source: 'official',
          input: 'b',
          expected: '2',
          verdict: 'AC',
          actualOutput: '2',
          timeMs: 3,
        },
        {
          judgeCaseId: 3,
          source: 'official',
          input: 'cc',
          expected: '3',
          verdict: 'WA',
          actualOutput: '9',
          timeMs: 4,
        },
      ],
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('用例 3 未通过')).toBeInTheDocument();
    expect(screen.getByText('cc')).toBeInTheDocument();
    // 已通过的用例不展开明细，也不再有用例总览条（它只用来暴露「平台准备了多少条用例」）
    expect(screen.queryByText('用例 1 未通过')).not.toBeInTheDocument();
    expect(screen.queryByTestId('case-strip')).not.toBeInTheDocument();
    expect(screen.getByText(/已通过 50% 的用例/)).toBeInTheDocument();
    expect(screen.queryByText(/用例通过/)).not.toBeInTheDocument();
  });

  it('全通过只给判定与耗时，不展示任何用例内容', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'AC',
      timeMs: 34,
      passedCount: 3,
      totalCount: 3,
      results: ['a', 'b', 'c'].map((input, i) => ({
        judgeCaseId: i + 1,
        source: 'official',
        input,
        expected: '1',
        verdict: 'AC' as const,
        actualOutput: '1',
        timeMs: 3,
      })),
      failedCase: null,
      stderr: null,
      compileError: null,
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(screen.getByText('通过')).toBeInTheDocument();
    expect(screen.getByText('运行时间 34 ms')).toBeInTheDocument();
    // 全通过时 results[] 是完整的：渲染它等于一次交出全部用例的输入与期望
    expect(screen.queryByText('a')).not.toBeInTheDocument();
    expect(screen.queryByText('用例 1')).not.toBeInTheDocument();
    expect(screen.queryByText(/已通过/)).not.toBeInTheDocument();
  });

  it('编译失败不给百分比（一条用例都没跑，算出来是 0% 等于凭空指责）', () => {
    const data: ResultView = {
      kind: 'submit',
      verdict: 'CE',
      timeMs: null,
      passedCount: 0,
      totalCount: 5,
      results: [],
      failedCase: null,
      stderr: null,
      compileError: 'Main.java:3: error: \';\' expected',
    };
    render(<ResultPanel data={data} onClose={() => {}} />);

    expect(
      screen.getByText('编译错误', { selector: '.r-verdict' }),
    ).toBeInTheDocument();
    expect(screen.getByTestId('compile-error')).toHaveTextContent(
      "';' expected",
    );
    expect(screen.queryByText(/已通过/)).not.toBeInTheDocument();
    expect(screen.queryByText(/用例/)).not.toBeInTheDocument();
    // 一条用例都没跑，不能印出「运行时间 0 ms」——那是个从没发生过的测量
    expect(screen.queryByText(/运行时间/)).not.toBeInTheDocument();
  });
});
