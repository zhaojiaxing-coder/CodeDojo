import { act, renderHook } from '@testing-library/react';
import type { RefObject } from 'react';
import { describe, expect, it } from 'vitest';
import { useDragResize } from './useDragResize';

/** 让容器底边固定在 y=500，方便按 clientY 反推高度 */
function containerRef(bottom = 500): RefObject<HTMLElement | null> {
  return {
    current: {
      getBoundingClientRect: () => ({ bottom }) as DOMRect,
    } as unknown as HTMLElement,
  };
}

function keyEvent(key: string): React.KeyboardEvent {
  return { key, preventDefault: () => {} } as React.KeyboardEvent;
}

describe('useDragResize', () => {
  it('初始高度为 initial，未收起', () => {
    const { result } = renderHook(() => useDragResize(containerRef()));
    expect(result.current.height).toBe(130);
    expect(result.current.collapsed).toBe(false);
  });

  it('拖动改变高度', () => {
    const { result } = renderHook(() => useDragResize(containerRef(500)));
    act(() => {
      result.current.onSplitterMouseDown({
        preventDefault: () => {},
      } as React.MouseEvent);
    });
    act(() => {
      window.dispatchEvent(
        Object.assign(new Event('mousemove'), { clientY: 300 }),
      );
    });
    expect(result.current.height).toBe(200);
    expect(result.current.collapsed).toBe(false);

    act(() => {
      window.dispatchEvent(new Event('mouseup'));
    });
  });

  it('拖到低于 collapseAt 视为收起', () => {
    const { result } = renderHook(() => useDragResize(containerRef(500)));
    act(() => {
      result.current.onSplitterMouseDown({
        preventDefault: () => {},
      } as React.MouseEvent);
    });
    act(() => {
      window.dispatchEvent(
        Object.assign(new Event('mousemove'), { clientY: 490 }),
      );
    });
    expect(result.current.height).toBe(10);
    expect(result.current.collapsed).toBe(true);

    act(() => {
      window.dispatchEvent(new Event('mouseup'));
    });
  });

  it('高度被 clamp 在 max 以内', () => {
    const { result } = renderHook(() => useDragResize(containerRef(500)));
    act(() => {
      result.current.onSplitterMouseDown({
        preventDefault: () => {},
      } as React.MouseEvent);
    });
    act(() => {
      window.dispatchEvent(
        Object.assign(new Event('mousemove'), { clientY: -500 }),
      );
    });
    expect(result.current.height).toBe(360);

    act(() => {
      window.dispatchEvent(new Event('mouseup'));
    });
  });

  it('键盘可以调整高度（可访问性：原来分隔条是鼠标专属）', () => {
    const { result } = renderHook(() => useDragResize(containerRef()));

    act(() => {
      result.current.onSplitterKeyDown(keyEvent('ArrowUp'));
    });
    expect(result.current.height).toBe(146);

    act(() => {
      result.current.onSplitterKeyDown(keyEvent('ArrowDown'));
    });
    expect(result.current.height).toBe(130);
  });

  it('键盘 Home/End 到极值，Enter 收起与展开', () => {
    const { result } = renderHook(() => useDragResize(containerRef()));

    act(() => {
      result.current.onSplitterKeyDown(keyEvent('Home'));
    });
    expect(result.current.collapsed).toBe(true);
    expect(result.current.height).toBe(0);

    act(() => {
      result.current.onSplitterKeyDown(keyEvent('Enter'));
    });
    expect(result.current.collapsed).toBe(false);
    expect(result.current.height).toBe(130);

    act(() => {
      result.current.onSplitterKeyDown(keyEvent('End'));
    });
    expect(result.current.height).toBe(360);
  });

  it('toggle 收起后恢复 initial 高度', () => {
    const { result } = renderHook(() => useDragResize(containerRef()));

    act(() => {
      result.current.toggle();
    });
    expect(result.current.collapsed).toBe(true);
    expect(result.current.height).toBe(0);

    act(() => {
      result.current.toggle();
    });
    expect(result.current.collapsed).toBe(false);
    expect(result.current.height).toBe(130);
  });

  it('暴露 max 供 aria-valuemax 使用', () => {
    const { result } = renderHook(() =>
      useDragResize(containerRef(), { max: 240 }),
    );
    expect(result.current.max).toBe(240);
  });
});
