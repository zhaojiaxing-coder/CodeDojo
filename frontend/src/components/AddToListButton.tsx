import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { addListItem, listLists } from '../api/lists';
import type { ProblemList } from '../api/types';
import { useToast } from './Toast';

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
  const [lists, setLists] = useState<ProblemList[]>([]);
  const [menuStyle, setMenuStyle] = useState<React.CSSProperties>({});
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    listLists()
      .then((res) => setLists(res ?? []))
      .catch(() => setLists([]));
  }, [open]);

  useEffect(() => {
    function onDocClick(e: MouseEvent) {
      const t = e.target as Node;
      if (triggerRef.current?.contains(t) || menuRef.current?.contains(t)) {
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
        const r = triggerRef.current.getBoundingClientRect();
        setMenuStyle({
          position: 'fixed',
          top: r.bottom + 6,
          left: r.right,
          transform: 'translateX(-100%)',
        });
      }
      return !prev;
    });
  }

  async function handleAdd(list: ProblemList) {
    try {
      await addListItem(list.id, questionId);
      setOpen(false);
      push(`已加入「${list.name}」`);
    } catch (err) {
      push(err instanceof Error ? err.message : '加入失败', 'error');
    }
  }

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        className={variant === 'icon' ? 'addlist-icon' : 'addlist-pill'}
        title="加入题单"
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
            {lists.length === 0 ? (
              <div className="addlist-empty">暂无题单，去「题单」页新建</div>
            ) : (
              lists.map((l) => (
                <button
                  key={l.id}
                  type="button"
                  className="addlist-item"
                  onClick={() => void handleAdd(l)}
                >
                  <span className="addlist-name">{l.name}</span>
                  <span className="addlist-meta">
                    {l.solved}/{l.total}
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
