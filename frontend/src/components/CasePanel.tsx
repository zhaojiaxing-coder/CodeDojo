import { useId, useState } from 'react';

export interface CasePanelProps {
  height: number;
  collapsed: boolean;
  input: string;
  onInputChange: (value: string) => void;
}

/**
 * 底部测试用例面板：可编辑输入，点击标题展开/收起用例体。
 *
 * 无障碍修正：标题原来是 `<div onClick>`——不可聚焦、键盘无法操作、读屏软件
 * 也不会把它当控件。现在是一个带 `aria-expanded` / `aria-controls` 的真按钮。
 */
export default function CasePanel({
  height,
  collapsed,
  input,
  onInputChange,
}: CasePanelProps) {
  const [open, setOpen] = useState(true);
  const bodyId = useId();

  if (collapsed) {
    return <div className="tc-panel" style={{ height: 0 }} />;
  }

  return (
    <div className="tc-panel" style={{ height }}>
      <button
        type="button"
        className={`tc-head${open ? ' open' : ''}`}
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        aria-controls={bodyId}
        aria-label={open ? '收起测试用例' : '展开测试用例'}
      >
        测试用例
      </button>
      {open && (
        <div className="tc-body" id={bodyId}>
          <textarea
            value={input}
            onChange={(e) => onInputChange(e.target.value)}
            spellCheck={false}
            aria-label="测试用例输入"
          />
          <div className="tc-tip">
            示例输入，可直接修改后点「运行」调试自定义数据 · 调试打印请用
            System.err
          </div>
        </div>
      )}
    </div>
  );
}
