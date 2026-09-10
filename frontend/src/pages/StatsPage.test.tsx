import { render, screen } from '@testing-library/react';
import { HttpResponse, http } from 'msw';
import { describe, expect, it } from 'vitest';
import { server } from '../test/server';
import statsFixture from '../test/fixtures/stats.json';
import StatsPage from './StatsPage';

describe('StatsPage', () => {
  it('渲染真实抓包的统计数据', async () => {
    server.use(http.get('*/api/stats', () => HttpResponse.json(statsFixture)));

    render(<StatsPage />);

    expect(await screen.findByText('已解决')).toBeInTheDocument();
    expect(screen.getByText('🔥 连续打卡 0 天')).toBeInTheDocument();
    // fixture 里 recent14Days 是 14 天
    expect(screen.getByText('最近 14 天提交')).toBeInTheDocument();
  });

  it('请求失败 → 显示错误与「重试」，不谎报「暂无统计」', async () => {
    server.use(http.get('*/api/stats', () => HttpResponse.error()));

    render(<StatsPage />);

    expect(await screen.findByText(/统计加载失败/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '重试' })).toBeInTheDocument();
    expect(screen.queryByText('暂无统计')).not.toBeInTheDocument();
  });
});
