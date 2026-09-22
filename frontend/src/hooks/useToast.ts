import { useContext } from 'react';
import { ToastContext } from '../components/toastContext';
import type { ToastContextValue } from '../components/toastContext';

/**
 * 读取 Toast 上下文。
 *
 * 单独放在 `hooks/` 而不是和 `ToastProvider` 同文件：组件文件只导出组件，
 * 更容易让 `react-refresh` 之类的工具做增量刷新（oxlint 的
 * `react/only-export-components` 规则也是这个诉求）。
 */
export function useToast(): ToastContextValue {
  const context = useContext(ToastContext);
  if (!context) throw new Error('useToast 必须在 ToastProvider 内使用');
  return context;
}
