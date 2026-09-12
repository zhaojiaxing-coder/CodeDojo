import { describe, expect, it } from 'vitest';
import type { Verdict } from '../api/types';
import {
  isPlatformFailure,
  isRunAccepted,
  runVerdictLabel,
  verdictLabel,
  verdictTone,
} from './verdict';

describe('verdictLabel / runVerdictLabel', () => {
  it('两个判定域的文案刻意区分：跑通 ≠ 答案正确', () => {
    expect(verdictLabel('AC')).toBe('通过');
    expect(runVerdictLabel('OK')).toBe('运行成功');
  });

  it('排队中（verdict 为 null）显示为「判题中」，不是空字符串', () => {
    expect(verdictLabel(null)).toBe('判题中');
    expect(runVerdictLabel(undefined)).toBe('运行中');
  });

  it('未知判定原样显示，不静默吞掉', () => {
    expect(verdictLabel('SOMETHING_NEW' as Verdict)).toBe('SOMETHING_NEW');
  });
});

describe('verdictTone：让「谁的问题」在视觉上可区分', () => {
  it('通过是绿色', () => {
    expect(verdictTone('AC')).toBe('ac');
  });

  it('用户代码没过是红色', () => {
    for (const v of ['WA', 'TLE', 'CE', 'RE', 'MLE'] as Verdict[]) {
      expect(verdictTone(v)).toBe('wa');
    }
  });

  it('平台/题目侧判定是独立的色调，不是红色', () => {
    for (const v of [
      'SYSTEM_ERROR',
      'NO_TEST_CASE',
      'CONVERT_BROKEN',
    ] as const) {
      expect(isPlatformFailure(v)).toBe(true);
      expect(verdictTone(null, 'done', v)).toBe('sys');
    }
  });

  it('排队中/判题中是中性色，绝不显示成失败（回归：排队中的提交曾是红色）', () => {
    expect(verdictTone(null)).toBe('pending');
    expect(verdictTone(null, 'queued')).toBe('pending');
    expect(verdictTone(null, 'running')).toBe('pending');
    // status 未到终态时，即使后端带了历史 verdict 也还没有结果
    expect(verdictTone('WA', 'running')).toBe('pending');
  });

  it('终态才按 verdict 着色', () => {
    expect(verdictTone('WA', 'done')).toBe('wa');
    expect(verdictTone('AC', 'done')).toBe('ac');
  });
});

describe('isRunAccepted', () => {
  it('单输入跑通的 OK 也算成功（回归：红色 OK）', () => {
    expect(isRunAccepted('OK')).toBe(true);
    expect(isRunAccepted('AC')).toBe(true);
    expect(isRunAccepted('WA')).toBe(false);
    expect(isRunAccepted('CE')).toBe(false);
  });
});
