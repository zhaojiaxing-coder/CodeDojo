import type { QuestionStatus } from '../api/types';

const META: Record<QuestionStatus, { label: string; className: string }> = {
  solved: { label: '✓ 已解决', className: 'solved' },
  tried: { label: '尝试过', className: 'tried' },
  todo: { label: '未做', className: 'todo' },
};

export default function StatusBadge({ status }: { status: QuestionStatus }) {
  const meta = META[status] ?? META.todo;
  return <span className={`status ${meta.className}`}>{meta.label}</span>;
}
