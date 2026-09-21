import { useCallback, useEffect, useRef, useState } from 'react';
import type { RefObject } from 'react';

export interface DragResizeOptions {
  /** 初始面板高度（px） */
  initial?: number;
  /** 最大高度（px） */
  max?: number;
  /** 低于该高度视为「收起」 */
  collapseAt?: number;
  /** 键盘微调的步长（px） */
  step?: number;
}

export interface DragResizeState {
  height: number;
  collapsed: boolean;
  onSplitterMouseDown: (e: React.MouseEvent) => void;
  /** 分隔条的无障碍键盘操作：上下箭头微调、Home/End 到极值、Enter/Space 收起展开 */
  onSplitterKeyDown: (e: React.KeyboardEvent) => void;
  /** 收起 / 展开（恢复 initial 高度） */
  toggle: () => void;
  max: number;
}

/**
 * 可拖动分隔条：按住分隔条上下拖动调整底部面板高度；拖到低于 `collapseAt` 则收起。
 *
 * 原实现有两个问题：
 * 1. **纯鼠标**：分隔条是 `<div onMouseDown>`，没有 `role`、没有 `tabIndex`、
 *    没有键盘处理，键盘用户完全无法调整面板；
 * 2. `toggle` 有文档却从未接线，而 `CasePanel` 自己又维护了一份独立的 `open` 状态 ——
 *    于是「拖动收起」和「点击标题收起」是两套互不知晓的收起机制，状态会打架。
 *    现在整面板的收起状态只有这一处（`collapsed`），`toggle` 由分隔条的键盘
 *    Enter/Space 调用（见 onSplitterKeyDown）；CasePanel 里那份 `open` 只管用例体的
 *    展开/收起，不再与整面板收起打架。
 */
export function useDragResize(
  containerRef: RefObject<HTMLElement | null>,
  options: DragResizeOptions = {},
): DragResizeState {
  const { initial = 130, max = 360, collapseAt = 24, step = 16 } = options;
  const [height, setHeight] = useState(initial);
  const [collapsed, setCollapsed] = useState(false);
  const dragging = useRef(false);

  useEffect(() => {
    function onMove(e: MouseEvent) {
      if (!dragging.current || !containerRef.current) return;
      const bottom = containerRef.current.getBoundingClientRect().bottom;
      const next = Math.max(0, Math.min(max, bottom - e.clientY));
      setHeight(next);
      setCollapsed(next < collapseAt);
    }
    function onUp() {
      if (!dragging.current) return;
      dragging.current = false;
      document.body.style.userSelect = '';
      document.body.style.cursor = '';
    }
    window.addEventListener('mousemove', onMove);
    window.addEventListener('mouseup', onUp);
    return () => {
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mouseup', onUp);
    };
  }, [containerRef, max, collapseAt]);

  const onSplitterMouseDown = useCallback((e: React.MouseEvent) => {
    e.preventDefault();
    dragging.current = true;
    document.body.style.userSelect = 'none';
    document.body.style.cursor = 'row-resize';
  }, []);

  const toggle = useCallback(() => {
    setCollapsed((prev) => {
      setHeight(prev ? initial : 0);
      return !prev;
    });
  }, [initial]);

  const onSplitterKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      switch (e.key) {
        case 'ArrowUp':
          e.preventDefault();
          setHeight((h) => {
            const next = Math.min(max, h + step);
            setCollapsed(next < collapseAt);
            return next;
          });
          break;
        case 'ArrowDown':
          e.preventDefault();
          setHeight((h) => {
            const next = Math.max(0, h - step);
            setCollapsed(next < collapseAt);
            return next;
          });
          break;
        case 'Home':
          e.preventDefault();
          setCollapsed(true);
          setHeight(0);
          break;
        case 'End':
          e.preventDefault();
          setCollapsed(false);
          setHeight(max);
          break;
        case 'Enter':
        case ' ':
          e.preventDefault();
          toggle();
          break;
        default:
          break;
      }
    },
    [max, collapseAt, step, toggle],
  );

  return {
    height,
    collapsed,
    onSplitterMouseDown,
    onSplitterKeyDown,
    toggle,
    max,
  };
}
