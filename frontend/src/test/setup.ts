import '@testing-library/jest-dom/vitest';
import { afterAll, afterEach, beforeAll } from 'vitest';
import { server } from './server';

// MSW：拦截 fetch，让 api 层测试跑在真实 HTTP 形状上（fixture 来自真实后端抓包）
beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

/**
 * Node 22+ 提供实验性 `globalThis.localStorage`（未传 `--localstorage-file` 时为
 * undefined，访问时会打印警告），会遮蔽 jsdom 的 `window.localStorage`。
 * 这里直接安装内存版 localStorage，覆盖该实验性全局（它可配置）。
 */
function installLocalStoragePolyfill() {
  const store = new Map<string, string>();
  const storage: Storage = {
    get length() {
      return store.size;
    },
    clear() {
      store.clear();
    },
    getItem(key: string) {
      return store.has(key) ? (store.get(key) as string) : null;
    },
    key(index: number) {
      return Array.from(store.keys())[index] ?? null;
    },
    removeItem(key: string) {
      store.delete(key);
    },
    setItem(key: string, value: string) {
      store.set(String(key), String(value));
    },
  };

  const define = (obj: object, key: string, value: unknown) => {
    try {
      Object.defineProperty(obj, key, {
        value,
        configurable: true,
        writable: true,
      });
    } catch {
      // 属性不可配置时保留原有实现
    }
  };

  define(globalThis, 'localStorage', storage);
  if (typeof window !== 'undefined' && window !== globalThis) {
    define(window, 'localStorage', storage);
  }
}

installLocalStoragePolyfill();
