import Editor from '@monaco-editor/react';
import type { BeforeMount } from '@monaco-editor/react';
import {
  THEME_NAME,
  defineCodeDojoTheme,
  setupLocalMonaco,
} from '../lib/monaco';

export interface MonacoEditorProps {
  value: string;
  onChange: (value: string) => void;
  language?: string;
}

// 模块加载即完成「用随包发布的 monaco 取代 CDN」的配置。
// 放在模块作用域而不是组件里：loader 的配置必须在 <Editor> 挂载之前生效。
setupLocalMonaco();

const beforeMount: BeforeMount = (monaco) => {
  // 主题颜色全部来自 tokens.css（见 lib/monaco.ts），不再写死色值
  defineCodeDojoTheme(monaco as unknown as typeof import('monaco-editor'));
};

export default function MonacoEditor({
  value,
  onChange,
  language = 'java',
}: MonacoEditorProps) {
  return (
    <div className="monaco-host">
      <Editor
        height="100%"
        language={language}
        theme={THEME_NAME}
        value={value}
        beforeMount={beforeMount}
        onChange={(v) => onChange(v ?? '')}
        options={{
          minimap: { enabled: false },
          fontSize: 13,
          lineHeight: 21,
          fontFamily: "'SF Mono', ui-monospace, Menlo, Consolas, monospace",
          scrollBeyondLastLine: false,
          automaticLayout: true,
          padding: { top: 14, bottom: 14 },
          tabSize: 4,
        }}
      />
    </div>
  );
}
