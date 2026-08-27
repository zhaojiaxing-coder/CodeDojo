import { useEffect, useState } from 'react';
import { getStats } from '../api/questions';
import type { Stats } from '../api/types';
import { useToast } from '../components/Toast';

function StatCard({
  label,
  value,
  tone,
}: {
  label: string;
  value: number;
  tone: 'solved' | 'tried' | 'todo' | 'brand';
}) {
  return (
    <div className={`stat-card ${tone}`}>
      <span className="stat-value">{value}</span>
      <span className="stat-label">{label}</span>
    </div>
  );
}

export default function StatsPage() {
  const { push } = useToast();
  const [stats, setStats] = useState<Stats | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    getStats()
      .then((s) => {
        if (!cancelled) setStats(s);
      })
      .catch((err: unknown) => {
        if (!cancelled) push(err instanceof Error ? err.message : '加载失败', 'error');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [push]);

  if (loading) return <div className="loading">加载中…</div>;
  if (!stats) return <div className="loading">暂无统计</div>;

  const byDiff = stats.solvedByDifficulty ?? {};
  const easy = byDiff['1'] ?? 0;
  const medium = byDiff['2'] ?? 0;
  const hard = byDiff['3'] ?? 0;
  const maxDiff = Math.max(1, easy, medium, hard);
  const days = stats.recent14Days ?? [];
  const maxCount = Math.max(1, ...days.map((d) => d.count));

  return (
    <div className="simple-page stats-page">
      <h1>统计</h1>

      <div className="stat-grid">
        <StatCard label="已解决" value={stats.solved} tone="solved" />
        <StatCard label="尝试过" value={stats.tried} tone="tried" />
        <StatCard label="未做" value={stats.todo} tone="todo" />
        <StatCard label="提交总数" value={stats.totalSubmissions} tone="brand" />
      </div>

      <div className="stat-streak">🔥 连续打卡 {stats.streak} 天</div>

      <section className="stat-section">
        <h2>难度分布（已解决）</h2>
        <div className="diff-dist">
          {[
            { label: '简单', value: easy, cls: 'easy' },
            { label: '中等', value: medium, cls: 'medium' },
            { label: '困难', value: hard, cls: 'hard' },
          ].map((d) => (
            <div key={d.label} className="diff-bar-row">
              <span className={`diff-bar-label ${d.cls}`}>{d.label}</span>
              <div className="diff-bar-track">
                <div
                  className={`diff-bar-fill ${d.cls}`}
                  style={{ width: `${(d.value / maxDiff) * 100}%` }}
                />
              </div>
              <span className="diff-bar-count">{d.value}</span>
            </div>
          ))}
        </div>
      </section>

      <section className="stat-section">
        <h2>最近 14 天提交</h2>
        <div className="heatmap">
          {days.map((d) => (
            <div
              key={d.date}
              className="heat-cell"
              title={`${d.date} · ${d.count} 次提交`}
              style={{
                backgroundColor:
                  d.count === 0
                    ? 'var(--border)'
                    : `rgba(44, 187, 93, ${0.25 + 0.75 * (d.count / maxCount)})`,
              }}
            />
          ))}
        </div>
        <div className="heatmap-legend">
          <span>少</span>
          <span className="heat-cell" style={{ backgroundColor: 'var(--border)' }} />
          <span className="heat-cell" style={{ backgroundColor: 'rgba(44,187,93,0.4)' }} />
          <span className="heat-cell" style={{ backgroundColor: 'rgba(44,187,93,0.7)' }} />
          <span className="heat-cell" style={{ backgroundColor: 'rgba(44,187,93,1)' }} />
          <span>多</span>
        </div>
      </section>
    </div>
  );
}
