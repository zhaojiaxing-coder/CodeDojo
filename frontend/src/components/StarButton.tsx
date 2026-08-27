export interface StarButtonProps {
  favorited: boolean;
  onToggle: () => void;
  /** pill：详情页「☆ 收藏 / ★ 已收藏」；icon：列表页仅星标 */
  variant?: 'pill' | 'icon';
  disabled?: boolean;
}

export default function StarButton({
  favorited,
  onToggle,
  variant = 'pill',
  disabled = false,
}: StarButtonProps) {
  if (variant === 'icon') {
    return (
      <button
        type="button"
        className={`p-star${favorited ? ' on' : ''}`}
        aria-label={favorited ? '取消收藏' : '收藏'}
        title={favorited ? '取消收藏' : '收藏'}
        disabled={disabled}
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          onToggle();
        }}
      >
        {favorited ? '★' : '☆'}
      </button>
    );
  }
  return (
    <button
      type="button"
      className={`star${favorited ? ' on' : ''}`}
      disabled={disabled}
      onClick={onToggle}
    >
      {favorited ? '★ 已收藏' : '☆ 收藏'}
    </button>
  );
}
