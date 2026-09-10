import { createContext } from 'react';

/**
 * Toast 的 context 与类型定义。
 *
 * 单独成文件（既不是组件也不是 hook）的原因：`react/only-export-components`
 * 要求「组件文件只导出组件」，而 context 对象、provider 组件、`useToast` hook
 * 分属三种东西，塞在一个文件里必然有一条规则要被违反。
 */

export interface ToastItem {
  id: number;
  message: string;
  kind: 'info' | 'error';
}

export interface ToastContextValue {
  push: (message: string, kind?: 'info' | 'error') => void;
}

export const ToastContext = createContext<ToastContextValue | null>(null);
