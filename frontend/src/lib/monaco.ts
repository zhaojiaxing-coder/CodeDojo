import * as monaco from 'monaco-editor';
import { loader } from '@monaco-editor/react';
// 注意 specifier 里**不带** `esm/vs/` 前缀：monaco-editor 0.56 的 package.json
// `exports` 把 `./*` 映射到 `./esm/vs/*.js`，写上前缀会解析成 `esm/vs/esm/vs/...`。
import EditorWorker from 'monaco-editor/editor/editor.worker?worker';

/**
 * 把 Monaco 从「运行时 CDN」改为「随包发布」。
 *
 * 背景（真实测出来的问题）：`@monaco-editor/react` 默认用 `@monaco-editor/loader`，
 * 而后者会去 `cdn.jsdelivr.net/npm/monaco-editor@<version>/min/vs` 拉取编辑器内核。
 * 打开一道题会实时发出 11 个外部请求（`loader.js`、`editor.main.js`、各语言
 * contribution、`workers-*.js`、`editor.main.css`）。
 *
 * 实测把 `cdn.jsdelivr.net` 的请求全部阻断后：编辑器永久停在 `Loading...`，
 * `.monaco-host` 里连 textarea 都不存在，`window.monaco` 为 undefined，
 * 而「运行 / 提交」按钮照常渲染 —— **内网或离线部署下平台根本无法写代码**。
 *
 * 改成随包发布后：没有运行时外部依赖，可离线部署；Monaco 体积落在
 * `ProblemDetailPage` 的懒加载 chunk 里，只有打开题目时才下载（与走 CDN 的时机相同）。
 *
 * worker 说明：本项目的 4 种语言（Java / Python / Go / JavaScript）在 Monaco 里
 * 只用 `basic-languages` 的分词器做语法高亮，那是在主线程完成的；因此只需要
 * 编辑器基础 worker（分词/差异计算等后台工作），不需要 TypeScript 之类的语言服务 worker。
 */

let configured = false;

export function setupLocalMonaco(): typeof monaco {
  if (!configured) {
    configured = true;

    self.MonacoEnvironment = {
      getWorker: () => new EditorWorker(),
    };

    // 关键一行：让 loader 直接用随包发布的这份 monaco，不再走 CDN
    loader.config({ monaco });

    /*
     * 把 monaco 挂到 window 上。
     *
     * 这不是给生产代码用的开关：AMD 版（也就是原来走 CDN 的那条路径）本来就会设
     * `window.monaco`，改用直接注入后会丢掉这个副作用，导致调试时拿不到编辑器实例、
     * 端到端测试也读不到 model。这里显式补回来，保持与改造前一致的对外行为。
     */
    (window as Window & { monaco?: typeof monaco }).monaco = monaco;
  }
  return monaco;
}

/**
 * 从 CSS 设计令牌里读一个颜色，供 Monaco 主题使用。
 *
 * Monaco 的主题颜色必须是具体色值（它画在 canvas / inline style 上，不认 CSS 变量），
 * 所以这里在运行时把 `tokens.css` 的值读出来 —— 这样「主题色只有一个真源」这条
 * 对编辑器同样成立，改 `tokens.css` 就能同时改变编辑器配色。
 */
function token(name: string, fallback: string): string {
  if (typeof window === 'undefined') return fallback;
  const value = getComputedStyle(document.documentElement)
    .getPropertyValue(name)
    .trim();
  return value || fallback;
}

export const THEME_NAME = 'codedojo-light';

/** 用设计令牌注册编辑器主题（`beforeMount` 时调用） */
export function defineCodeDojoTheme(instance: typeof monaco): void {
  instance.editor.defineTheme(THEME_NAME, {
    base: 'vs',
    inherit: true,
    rules: [],
    colors: {
      'editor.background': token('--panel', '#fffefb'),
      'editor.lineHighlightBackground': token('--bg', '#f6f5f1'),
      'editorLineNumber.foreground': token('--muted', '#6b7280'),
      'editorLineNumber.activeForeground': token('--text', '#262626'),
      'editorIndentGuide.background': token('--border', '#e9e7e0'),
      'editorCursor.foreground': token('--run', '#0a84ff'),
    },
  });
}
