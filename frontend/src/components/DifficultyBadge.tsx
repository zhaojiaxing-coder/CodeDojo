import type { Difficulty } from '../api/types';

const META: Record<Difficulty, { label: string; className: string }> = {
  1: { label: '简单', className: 'easy' },
  2: { label: '中等', className: 'medium' },
  3: { label: '困难', className: 'hard' },
};

export default function DifficultyBadge({
  difficulty,
}: {
  difficulty: Difficulty;
}) {
  const meta = META[difficulty] ?? META[2];
  return <span className={`diff ${meta.className}`}>{meta.label}</span>;
}
