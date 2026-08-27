import { useCallback, useEffect, useRef, useState } from 'react';
import type { RefObject } from 'react';

export interface DragResizeOptions {
  /** 初始面板高度（px） */
  initial?: number;
  /** 最大高度（px） */
  max?: number;
  /** 低于该高度视为「收起」 */
  collapseAt?: number;
}

export interface DragResizeState {
  height: number;
  collapsed: boolean;
  onSplitterMouseDown: (e: React.MouseEvent) => void;
  toggle: () => void;
}

/**
 * 可拖动分隔条：按住分隔条上下拖动，调整底部面板高度；
 * 拖到低于 collapseAt 时收起（高度归零），点击面板标题可展开/收起。
 */
export function useDragResize(
  containerRef: RefObject<HTMLElement | null>,
  options: DragResizeOptions = {},
): DragResizeState {
  const { initial = 130, max = 360, collapseAt = 24 } = options;
  const [height, setHeight] = useState(initial);
  const [collapsed, setCollapsed] = useState(false);
  const dragging = useRef(false);

  useEffect(() => {
    function onMove(e: MouseEvent) {
      if (!dragging.current || !containerRef.current) return;
      const bottom = containerRef.current.getBoundingClientRect().bottom;
      const h = Math.max(0, Math.min(max, bottom - e.clientY));
      setHeight(h);
      setCollapsed(h < collapseAt);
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
      const next = !prev;
      if (next) {
        setHeight(0);
      } else {
        setHeight(initial);
      }
      return next;
    });
  }, [initial]);

  return { height, collapsed, onSplitterMouseDown, toggle };
}
