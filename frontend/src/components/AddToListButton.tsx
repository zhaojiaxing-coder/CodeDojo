import { useCallback, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { errorMessage, isAborted } from '../api/client';
import { addCollectionItem, listCollections } from '../api/lists';
import type { QuestionCollection } from '../api/types';
import { useResource } from '../hooks/useResource';
import { useToast } from '../hooks/useToast';

export interface AddToListButtonProps {
  questionId: number;
  /** icon：列表行内的紧凑加号；pill：详情页「＋ 加入题单」 */
  variant?: 'icon' | 'pill';
}

export default function AddToListButton({
  questionId,
  variant = 'pill',
}: AddToListButtonProps) {
  const { push } = useToast();
  const [open, setOpen] = useState(false);
  const [menuStyle, setMenuStyle] = useState<React.CSSProperties>({});
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  /**
   * 错误语义：**致命**（不传 fallback），只在菜单打开时请求（`enabled: open`）。
   *
   * 历史缺陷：`.catch(() => setLists([]))` 把「拉题单失败」吞成空数组，
   * 菜单随后显示「暂无题单，去「题单」页新建」——网络/接口挂了却告诉用户
   * 「你没有题单」，是一句假话，而且用户没有任何重试入口。
   */
  const loadCollections = useCallback(
    (signal: AbortSignal) => listCollections(signal),
    [],
  );
  const { state } = useResource(loadCollections, { enabled: open });

  useEffect(() => {
    function onDocClick(e: MouseEvent) {
      const target = e.target as Node;
      if (
        triggerRef.current?.contains(target) ||
        menuRef.current?.contains(target)
      ) {
        return;
      }
      setOpen(false);
    }
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, []);

  function toggle() {
    setOpen((prev) => {
      if (!prev && triggerRef.current) {
        const rect = triggerRef.current.getBoundingClientRect();
        setMenuStyle({
          position: 'fixed',
          top: rect.bottom + 6,
          left: rect.right,
          transform: 'translateX(-100%)',
        });
      }
      return !prev;
    });
  }

  async function handleAdd(list: QuestionCollection) {
    try {
      await addCollectionItem(list.id, questionId);
      setOpen(false);
      push(`已加入「${list.name}」`);
    } catch (err) {
      if (isAborted(err)) return;
      push(errorMessage(err, '加入失败'), 'error');
    }
  }

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        className={variant === 'icon' ? 'addlist-icon' : 'addlist-pill'}
        title="加入题单"
        // 图标态的可见内容只有一个「＋」，读屏会把它当成按钮名。
        // title 只作为描述，不参与可访问名计算。
        aria-label={variant === 'icon' ? '加入题单' : undefined}
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          toggle();
        }}
      >
        {variant === 'icon' ? '＋' : '＋ 加入题单'}
      </button>
      {open &&
        createPortal(
          <div className="addlist-menu" style={menuStyle} ref={menuRef}>
            {state.status === 'loading' ? (
              <div className="addlist-empty">加载中…</div>
            ) : state.status === 'error' ? (
              // 「拉不到题单」和「你没有题单」是两件事，文案与重试入口都必须分开
              <>
                <div className="addlist-empty">
                  题单加载失败：{state.message}
                </div>
                <button
                  type="button"
                  className="addlist-item"
                  onClick={state.retry}
                >
                  <span className="addlist-name">重试</span>
                </button>
              </>
            ) : state.data.length === 0 ? (
              <div className="addlist-empty">暂无题单，去「题单」页新建</div>
            ) : (
              state.data.map((collection) => (
                <button
                  key={collection.id}
                  type="button"
                  className="addlist-item"
                  onClick={() => void handleAdd(collection)}
                >
                  <span className="addlist-name">{collection.name}</span>
                  <span className="addlist-meta">
                    {collection.solved}/{collection.total}
                  </span>
                </button>
              ))
            )}
          </div>,
          document.body,
        )}
    </>
  );
}
