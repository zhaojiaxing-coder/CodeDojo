import type { Verdict } from '../api/types';

export const VERDICT_LABEL: Record<Verdict, string> = {
  AC: '通过',
  WA: '解答错误',
  TLE: '超时',
  CE: '编译错误',
  RE: '运行错误',
  MLE: '内存超限',
  SYSTEM_ERROR: '系统错误',
  NO_TEST_CASE: '暂无测试用例',
  CONVERT_BROKEN: '题目转换异常',
};

export function isAccepted(v: Verdict): boolean {
  return v === 'AC';
}

export function verdictLabel(v: Verdict | null | undefined): string {
  if (!v) return '判题中';
  return VERDICT_LABEL[v] ?? v;
}
