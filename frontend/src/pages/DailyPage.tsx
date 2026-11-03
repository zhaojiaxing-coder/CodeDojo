import { useCallback } from 'react';
import { Link } from 'react-router-dom';
import { getDailyChallenge } from '../api/daily';
import type { DailyChallenge } from '../api/types';
import AsyncStateBlock from '../components/AsyncStateBlock';
import DifficultyBadge from '../components/DifficultyBadge';
import StatusBadge from '../components/StatusBadge';
import { useResource } from '../hooks/useResource';

/**
 * 每日一题。
 *
 * 数据是「今天的题 + 最近几天的完成记录」一次取回：两者共用同一套选题与提交统计，
 * 拆成两个请求会在跨日边界上拿到不一致的结果（今天的题配昨天的历史）。
 */
export default function DailyPage() {
  const loadDaily = useCallback(
    (signal: AbortSignal) => getDailyChallenge(undefined, signal),
    [],
  );
  // 致命错误：失败时不能退回「今天还没开始」——那会让后端故障看起来像没做题。
  const { state } = useResource(loadDaily);

  return (
    <div className="plist-page daily-page">
      <h1 className="plist-title">每日一题</h1>
      <p className="plist-sub">
        每天从可判题的题目里轮转一道。同一天无论刷新多少次、换哪台设备，看到的都是同一题。
      </p>
      <AsyncStateBlock state={state} errorLabel="每日一题加载失败">
        {(challenge) => <DailyBody challenge={challenge} />}
      </AsyncStateBlock>
    </div>
  );
}

function DailyBody({ challenge }: { challenge: DailyChallenge }) {
  const question = challenge.question;

  return (
    <>
      <section className="daily-hero">
        <div className="daily-hero-date">{challenge.date}</div>
        {question == null ? (
          <p className="daily-hero-empty">
            题库里还没有可判题的题目。等导入了带用例的题目后，这里会自动出现今日一题。
          </p>
        ) : (
          <>
            <div className="daily-hero-title">
              <Link
                className="daily-hero-link"
                to={`/questions/${question.slug}`}
              >
                {question.frontendId ? (
                  <span className="p-id">{question.frontendId}.</span>
                ) : null}
                {question.title}
              </Link>
            </div>
            <div className="daily-hero-meta">
              <DifficultyBadge difficulty={question.difficulty} />
              <StatusBadge status={question.status} />
              {question.tags.map((tag) => (
                <span key={tag} className="tag">
                  {tag}
                </span>
              ))}
            </div>
            <p className="daily-hero-hint">{todayHint(challenge)}</p>
            <Link className="daily-hero-cta" to={`/questions/${question.slug}`}>
              {challenge.solvedToday ? '再看看题解' : '去挑战'}
            </Link>
          </>
        )}
      </section>

      <section className="daily-history">
        <h2>最近 {challenge.recent.length} 天</h2>
        {challenge.recent.length === 0 ? (
          <div className="p-empty">还没有历史记录</div>
        ) : (
          <div className="p-table">
            <table aria-label="每日一题历史">
              <thead>
                <tr className="p-head">
                  <th scope="col">日期</th>
                  <th scope="col">题目</th>
                  <th scope="col">难度</th>
                  <th scope="col">提交</th>
                  <th scope="col">结果</th>
                </tr>
              </thead>
              <tbody>
                {challenge.recent.map((item) => (
                  <tr key={item.date} className="p-row">
                    <td>{item.date}</td>
                    <td className="p-title">
                      <Link
                        className="p-title-link"
                        to={`/questions/${item.slug}`}
                      >
                        {item.title}
                      </Link>
                    </td>
                    <td>
                      <DifficultyBadge difficulty={item.difficulty} />
                    </td>
                    <td>{item.attempts}</td>
                    <td>
                      <span
                        className={`status ${item.solved ? 'solved' : 'todo'}`}
                      >
                        {item.solved
                          ? '已通过'
                          : item.attempts > 0
                            ? '未通过'
                            : '未做'}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}

function todayHint(challenge: DailyChallenge): string {
  if (challenge.solvedToday) {
    return '今天这题已经通过了。';
  }
  if (challenge.attemptsToday > 0) {
    return `今天已提交 ${challenge.attemptsToday} 次，还没通过。`;
  }
  return '今天还没动过这题。';
}
