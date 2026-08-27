import Editor from '@monaco-editor/react';
import type { BeforeMount } from '@monaco-editor/react';

export interface MonacoEditorProps {
  value: string;
  onChange: (value: string) => void;
  language?: string;
}

const THEME_NAME = 'codedojo-light';

const beforeMount: BeforeMount = (monaco) => {
  monaco.editor.defineTheme(THEME_NAME, {
    base: 'vs',
    inherit: true,
    rules: [],
    colors: {
      'editor.background': '#fffefb',
      'editor.lineHighlightBackground': '#f6f5f1',
      'editorLineNumber.foreground': '#b3b3aa',
      'editorLineNumber.activeForeground': '#262626',
      'editorIndentGuide.background': '#f1f0ea',
      'editorCursor.foreground': '#0a84ff',
    },
  });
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
