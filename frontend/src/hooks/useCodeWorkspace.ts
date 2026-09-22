import { useCallback, useEffect, useRef, useState } from 'react';
import { errorMessage } from '../api/client';
import { getDraft, saveDraft } from '../api/questions';
import {
  fetchLanguageTemplates,
  templateFor,
  type Language,
} from '../lib/languages';

/**
 * 代码工作区：语言 + 代码 + 草稿持久化。
 *
 * 这里修的是重构前草稿链路的一组真实缺陷：
 *
 * 1. **只有防抖、没有 flush 点**：唯一的保存路径是 1.5s 防抖 effect，cleanup 会
 *    `clearTimeout`。切换语言 / 上一题下一题时未到期的保存被直接丢弃，
 *    而界面恒显示「已自动保存」；
 * 2. **切语言丢代码**：先 `setLanguage/setCode` 再覆盖 `lastSavedRef`，旧语言的
 *    未保存代码在客户端已无引用，服务端停在更早的版本；
 * 3. **保存无序**：并发 PUT 谁后到不确定，后端按 `(slug, language)` 存，可能被旧版本覆盖；
 * 4. **失败静默**：`catch {}` 吞掉，用户永远不知道代码没存上。
 *
 * 对应修法：`flush()` 显式落盘点（切语言 / 翻题 / pagehide 都调用）、
 * 保存串行化且只接受「仍是当前 key 的最新内容」的结果、保存状态对外可见。
 */

export const DEBOUNCE_MS = 1500;

export type DraftSaveState =
  /** 没有未保存的改动 */
  | 'idle'
  /** 有改动，等防抖窗口 */
  | 'pending'
  | 'saving'
  | 'saved'
  | 'error';

export interface UseCodeWorkspaceOptions {
  slug: string;
  /** 题目的 Java 模板；同一道题内必须稳定 */
  mainTemplate: string;
  /** 题目尚未加载完时传 false，避免用空模板覆盖草稿 */
  enabled?: boolean;
  /** 保存失败上报（页面据此弹 toast）；`saveState` 同时变为 'error' */
  onSaveError?: (message: string) => void;
}

export interface CodeWorkspace {
  language: Language;
  code: string;
  /** 草稿/模板已就绪；未就绪时不会触发自动保存 */
  ready: boolean;
  saveState: DraftSaveState;
  setCode: (value: string) => void;
  changeLanguage: (next: Language) => Promise<void>;
  /** 立即落盘（切语言/翻题/离开页面前调用） */
  flush: () => Promise<void>;
}

interface DraftKey {
  slug: string;
  language: Language;
}

export function useCodeWorkspace({
  slug,
  mainTemplate,
  enabled = true,
  onSaveError,
}: UseCodeWorkspaceOptions): CodeWorkspace {
  const [language, setLanguage] = useState<Language>('java');
  const [code, setCodeState] = useState('');
  const [ready, setReady] = useState(false);
  const [saveState, setSaveState] = useState<DraftSaveState>('idle');

  /**
   * 下面这些用 ref 而不是 state：`flush` 会被「pagehide」和 effect cleanup 调用，
   * 那些闭包可能来自更早的一次渲染。用 ref 才能保证读到的是此刻的真实值。
   */
  const keyRef = useRef<DraftKey>({ slug, language: 'java' });
  const codeRef = useRef('');
  const savedRef = useRef<string | null>(null);
  const readyRef = useRef(false);
  const timerRef = useRef<number | null>(null);
  const loadEpochRef = useRef(0);
  const saveChainRef = useRef<Promise<void>>(Promise.resolve());
  const mainTemplateRef = useRef(mainTemplate);
  const templatesRef = useRef<Record<string, string>>({});
  const onSaveErrorRef = useRef(onSaveError);

  // 最新值 ref：事件回调 / effect cleanup 里读到的必须是当前渲染的值
  useEffect(() => {
    mainTemplateRef.current = mainTemplate;
    onSaveErrorRef.current = onSaveError;
  });

  const clearTimer = useCallback(() => {
    if (timerRef.current != null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
  }, []);

  /**
   * 落盘当前草稿。
   *
   * 串行化：所有 PUT 挂在同一条 promise 链上，保证服务端看到的最后一次写入
   * 就是用户最后一次编辑的内容；`savedRef` 只在「key 未变且内容未被再次修改」
   * 时推进，避免旧响应把新内容标记成已保存。
   */
  const persist = useCallback(
    (keepalive: boolean): Promise<void> => {
      if (!readyRef.current) return saveChainRef.current;

      const key = keyRef.current;
      const value = codeRef.current;
      if (value === savedRef.current) return saveChainRef.current;

      clearTimer();
      setSaveState('saving');

      const chain = saveChainRef.current
        // 上一次失败不应阻断后续保存
        .catch(() => undefined)
        .then(() =>
          saveDraft(key.slug, value, key.language, { keepalive }).then(() => {
            const sameKey =
              keyRef.current.slug === key.slug &&
              keyRef.current.language === key.language;
            if (sameKey && codeRef.current === value) {
              savedRef.current = value;
              setSaveState('saved');
            }
          }),
        )
        .catch((err: unknown) => {
          setSaveState('error');
          onSaveErrorRef.current?.(errorMessage(err, '草稿保存失败'));
        });

      saveChainRef.current = chain;
      return chain;
    },
    [clearTimer],
  );

  /** 装载某个 (slug, language) 的初始代码：有草稿用草稿，没有用模板 */
  const load = useCallback(async (key: DraftKey, template: string) => {
    const epoch = ++loadEpochRef.current;
    keyRef.current = key;
    readyRef.current = false;
    setReady(false);
    savedRef.current = null;
    codeRef.current = template;
    setCodeState(template);
    setSaveState('idle');

    try {
      const draft = await getDraft(key.slug, key.language);
      if (epoch !== loadEpochRef.current) return;
      const initial = draft ?? template;
      savedRef.current = initial;
      codeRef.current = initial;
      setCodeState(initial);
    } catch {
      // 草稿读取失败不阻塞编辑：退回模板，且把模板标记为「已保存」，
      // 免得用户没动过代码却触发一次把草稿覆盖成模板的写入
      if (epoch !== loadEpochRef.current) return;
      savedRef.current = template;
      codeRef.current = template;
    } finally {
      if (epoch === loadEpochRef.current) {
        readyRef.current = true;
        setReady(true);
      }
    }
  }, []);

  // 语言模板来自后端（GET /api/languages），新增语言只改后端
  useEffect(() => {
    let cancelled = false;
    fetchLanguageTemplates()
      .then((t) => {
        if (cancelled) return;
        templatesRef.current = t;
      })
      .catch(() => {
        /* 模板拉取失败只影响非 Java 语言的初始内容，不阻塞主流程 */
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // 翻题：先把上一题未保存的代码落盘，再装载新题
  useEffect(() => {
    if (!enabled) return;
    void persist(false);
    void load({ slug, language: 'java' }, mainTemplateRef.current ?? '');
    // persist 只依赖 clearTimer，稳定；不把 mainTemplate 放进依赖，
    // 否则「题目详情异步到达」会重置用户已经写了一半的代码
  }, [slug, enabled, load, persist]);

  // 防抖自动保存
  useEffect(() => {
    if (!enabled || !ready) return;
    if (code === savedRef.current) return;

    setSaveState('pending');
    clearTimer();
    timerRef.current = window.setTimeout(() => {
      void persist(false);
    }, DEBOUNCE_MS);
    return clearTimer;
  }, [code, ready, enabled, persist, clearTimer]);

  // 页面即将卸载：用 keepalive 把最后一次编辑发出去（原有实现完全没有这个时机）
  useEffect(() => {
    function onPageHide() {
      void persist(true);
    }
    window.addEventListener('pagehide', onPageHide);
    return () => window.removeEventListener('pagehide', onPageHide);
  }, [persist]);

  /**
   * 组件卸载：SPA 内切页（顶栏是 NavLink）不会触发 pagehide，而防抖 effect 的 cleanup
   * 只是 clearTimeout——没到期的编辑就这么没了。这里在卸载时补一次落盘。
   *
   * persist 内部对「内容没变」会直接返回，所以正常切页不会多出请求；真正会发出去的
   * 只有「刚敲了字还没来得及等防抖到期」这一种情况。
   */
  useEffect(() => {
    return () => {
      void persist(true);
    };
  }, [persist]);

  const setCode = useCallback((value: string) => {
    codeRef.current = value;
    setCodeState(value);
  }, []);

  const changeLanguage = useCallback(
    async (next: Language) => {
      const current = keyRef.current;
      if (next === current.language) return;
      // 关键：先 flush 旧语言，否则旧语言里未到期的编辑会永久丢失
      await persist(false);
      const template = templateFor(
        next,
        mainTemplateRef.current ?? '',
        templatesRef.current,
      );
      setLanguage(next);
      await load({ slug: current.slug, language: next }, template);
    },
    [load, persist],
  );

  const flush = useCallback(() => persist(false), [persist]);

  return {
    language,
    code,
    ready,
    saveState,
    setCode,
    changeLanguage,
    flush,
  };
}

/** 保存状态 → 界面文案 */
export const DRAFT_SAVE_LABEL: Record<DraftSaveState, string> = {
  idle: '已自动保存',
  pending: '待保存…',
  saving: '保存中…',
  saved: '已自动保存',
  error: '保存失败',
};
