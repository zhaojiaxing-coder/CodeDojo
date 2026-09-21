import { useId, useState } from 'react';

export interface CasePanelProps {
  height: number;
  collapsed: boolean;
  input: string;
  onInputChange: (value: string) => void;
  /** 整面板收起后恢复展开；收起时空 div 会让鼠标用户没有恢复入口 */
  onRestore: () => void;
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
  onRestore,
}: CasePanelProps) {
  const [open, setOpen] = useState(true);
  const bodyId = useId();

  if (collapsed) {
    // 收起时保留一个可点的恢复条：此前这里是个高度 0 的空 div，鼠标用户没有任何入口
    return (
      <button
        type="button"
        className="tc-head"
        onClick={onRestore}
        aria-label="展开测试用例面板"
        style={{ display: 'block', width: '100%', height: 28 }}
      >
        测试用例（点击展开）
      </button>
    );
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
