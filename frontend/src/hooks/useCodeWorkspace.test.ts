import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getDraft, saveDraft } from '../api/questions';
import { DEBOUNCE_MS, useCodeWorkspace } from './useCodeWorkspace';

vi.mock('../api/questions', () => ({
  getDraft: vi.fn(),
  saveDraft: vi.fn(),
}));
vi.mock('../lib/languages', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../lib/languages')>();
  return { ...actual, fetchLanguageTemplates: vi.fn().mockResolvedValue({}) };
});

const mockGetDraft = vi.mocked(getDraft);
const mockSaveDraft = vi.mocked(saveDraft);

const SLUG = 'longest-substring-without-repeating-characters';
const TEMPLATE = 'public class Main {}';

function render(slug = SLUG, mainTemplate = TEMPLATE) {
  return renderHook(
    ({ s, t }: { s: string; t: string }) =>
      useCodeWorkspace({ slug: s, mainTemplate: t }),
    { initialProps: { s: slug, t: mainTemplate } },
  );
}

/**
 * 草稿链路的真实缺陷（重构前）：
 * - 唯一的保存路径是 1.5s 防抖 effect，cleanup 会 clearTimeout，切换语言 / 翻题时
 *   未到期的保存被直接丢弃，而界面还恒显示「已自动保存」；
 * - 切换语言时先 setLanguage 再改 lastSavedRef，旧语言的未保存代码在客户端已无引用；
 * - 保存失败被静默 catch，用户永远不知道代码没存上。
 */
describe('useCodeWorkspace', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    mockGetDraft.mockReset();
    mockSaveDraft.mockReset();
    mockGetDraft.mockResolvedValue(null);
    mockSaveDraft.mockResolvedValue(undefined);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('有草稿用草稿，没有草稿用模板', async () => {
    mockGetDraft.mockResolvedValue('// 我的草稿');
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    expect(result.current.code).toBe('// 我的草稿');
    expect(result.current.ready).toBe(true);

    mockGetDraft.mockResolvedValue(null);
    const other = render('other-slug');
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    expect(other.result.current.code).toBe(TEMPLATE);
  });

  it('编辑后经过防抖窗口自动保存', async () => {
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('// edited');
    });
    expect(mockSaveDraft).not.toHaveBeenCalled();

    await act(async () => {
      await vi.advanceTimersByTimeAsync(DEBOUNCE_MS);
    });
    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      '// edited',
      'java',
      expect.objectContaining({ keepalive: false }),
    );
  });

  it('防抖窗口内连续编辑只落盘最后一次', async () => {
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('a');
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(DEBOUNCE_MS / 2);
    });
    act(() => {
      result.current.setCode('ab');
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(DEBOUNCE_MS);
    });

    expect(mockSaveDraft).toHaveBeenCalledTimes(1);
    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      'ab',
      'java',
      expect.anything(),
    );
  });

  it('切语言前先 flush 旧语言草稿（否则旧语言的代码永久丢失）', async () => {
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('// java 未保存的代码');
    });

    // 没有等防抖窗口到期，直接切语言
    await act(async () => {
      await result.current.changeLanguage('python');
    });

    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      '// java 未保存的代码',
      'java',
      expect.anything(),
    );
    expect(result.current.language).toBe('python');
  });

  it('pagehide 时 flush（关页面前把最后的编辑落盘）', async () => {
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('// 关页面前的最后编辑');
    });
    await act(async () => {
      window.dispatchEvent(new Event('pagehide'));
      await vi.advanceTimersByTimeAsync(0);
    });

    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      '// 关页面前的最后编辑',
      'java',
      expect.objectContaining({ keepalive: true }),
    );
  });

  it('保存失败必须可见，不能一边失败一边显示「已自动保存」', async () => {
    mockSaveDraft.mockRejectedValue(new Error('boom'));
    const { result } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('// will fail');
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(DEBOUNCE_MS);
    });

    expect(result.current.saveState).toBe('error');
  });

  it('翻题（slug 变化）前 flush 并重新载入新题草稿', async () => {
    const { result, rerender } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    act(() => {
      result.current.setCode('// 上一题的代码');
    });

    mockGetDraft.mockResolvedValue('// 下一题的草稿');
    await act(async () => {
      rerender({ s: 'two-sum', t: 'public class Main { /* two sum */ }' });
      await vi.advanceTimersByTimeAsync(0);
    });

    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      '// 上一题的代码',
      'java',
      expect.anything(),
    );
    expect(result.current.code).toBe('// 下一题的草稿');
  });

  it('卸载时把未到期的编辑落盘（SPA 内切页不触发 pagehide）', async () => {
    const { result, unmount } = render();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });
    await act(async () => {
      result.current.setCode('// 刚敲的字，还没等到防抖');
    });

    mockSaveDraft.mockClear();
    await act(async () => {
      unmount();
    });

    expect(mockSaveDraft).toHaveBeenCalledWith(
      SLUG,
      '// 刚敲的字，还没等到防抖',
      'java',
      expect.anything(),
    );
  });
});
