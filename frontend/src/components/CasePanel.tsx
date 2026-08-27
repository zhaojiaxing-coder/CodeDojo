import { useState } from 'react';

export interface CasePanelProps {
  height: number;
  collapsed: boolean;
  input: string;
  onInputChange: (value: string) => void;
}

/** 底部测试用例面板：可编辑输入，点击标题展开/收起用例体。 */
export default function CasePanel({
  height,
  collapsed,
  input,
  onInputChange,
}: CasePanelProps) {
  const [open, setOpen] = useState(true);

  if (collapsed) {
    return <div className="tc-panel" style={{ height: 0 }} />;
  }

  return (
    <div className="tc-panel" style={{ height }}>
      <div
        className={`tc-head${open ? ' open' : ''}`}
        onClick={() => setOpen((o) => !o)}
      >
        测试用例
      </div>
      {open && (
        <div className="tc-body">
          <textarea
            value={input}
            onChange={(e) => onInputChange(e.target.value)}
            spellCheck={false}
            aria-label="测试用例输入"
          />
          <div className="tc-tip">
            示例输入，可直接修改后点「运行」调试自定义数据 · 调试打印请用 System.err
          </div>
        </div>
      )}
    </div>
  );
}
