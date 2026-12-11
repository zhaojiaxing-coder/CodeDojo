import { useState } from 'react';
import { Link } from 'react-router-dom';
import { addJudgeCase } from '../api/judgeCases';
import { errorMessage } from '../api/client';
import type { QuestionNeighbors } from '../api/questions';
import type {
  QuestionDetail,
  QuestionStatus,
  SubmissionVO,
} from '../api/types';
import AddToListButton from './AddToListButton';
import DifficultyBadge from './DifficultyBadge';
import StarButton from './StarButton';
import StatusBadge from './StatusBadge';
import { formatDateTime, formatTimeMs, joinMeta } from '../lib/format';
import { verdictLabel, verdictTone } from '../lib/verdict';

export interface ProblemStatementProps {
  question: QuestionDetail;
  status: QuestionStatus;
  favorite: boolean;
  onToggleFavorite: () => void;
  neighbors: QuestionNeighbors;
  history: SubmissionVO[];
  onNavigate: (slug: string) => void;
  onFilterTag: (tag: string) => void;
}

/**
 * 左栏：题面 + 提交历史 + 上一题/下一题。
 *
 * 从原来 515 行的 `ProblemDetailPage` 里拆出来，只负责渲染，不持有任何请求逻辑。
 *
 * 无障碍修正：标签原来是 `<span onClick>`（不可聚焦、键盘不可用、读屏不识别），
 * 现在是真按钮。
 */
export default function ProblemStatement({
  question,
  status,
  favorite,
  onToggleFavorite,
  neighbors,
  history,
  onNavigate,
  onFilterTag,
}: ProblemStatementProps) {
  const [caseFormOpen, setCaseFormOpen] = useState(false);
  const [caseInput, setCaseInput] = useState('');
  const [caseOutput, setCaseOutput] = useState('');
  const [caseTip, setCaseTip] = useState('');
  const [submittingCase, setSubmittingCase] = useState(false);

  async function submitCase() {
    if (!caseInput.trim() || !caseOutput.trim()) {
      setCaseTip('输入与期望输出都不能为空');
      return;
    }
    setSubmittingCase(true);
    setCaseTip('');
    try {
      await addJudgeCase(question.slug, {
        inputText: caseInput,
        expectedOutput: caseOutput,
      });
      setCaseInput('');
      setCaseOutput('');
      setCaseTip('已提交，管理员审核通过后参与正式判题');
    } catch (err) {
      setCaseTip(errorMessage(err, '提交失败'));
    } finally {
      setSubmittingCase(false);
    }
  }

  return (
    <div className="stmt">
      <div className="title-row">
        <h1>
          {question.frontendId ? `${question.frontendId}. ` : ''}
          {question.title}
        </h1>
        <div className="title-actions">
          <StarButton favorited={favorite} onToggle={onToggleFavorite} />
          <AddToListButton variant="pill" questionId={question.id} />
          <Link
            className="link-pill"
            to={`/questions/${question.slug}/solutions`}
          >
            题解
          </Link>
          <button
            type="button"
            className="link-pill"
            onClick={() => setCaseFormOpen((v) => !v)}
          >
            {caseFormOpen ? '收起用例投稿' : '补充用例'}
          </button>
        </div>
      </div>

      {caseFormOpen && (
        <div className="section">
          <h3>补充测试用例</h3>
          <p className="r-meta">投稿用例默认待审核，不参与正式判题。</p>
          <textarea
            aria-label="用例输入"
            placeholder="输入"
            value={caseInput}
            onChange={(e) => setCaseInput(e.target.value)}
            rows={3}
          />
          <textarea
            aria-label="用例期望输出"
            placeholder="期望输出"
            value={caseOutput}
            onChange={(e) => setCaseOutput(e.target.value)}
            rows={3}
          />
          <div className="subs-actions">
            <button
              type="button"
              disabled={submittingCase}
              onClick={submitCase}
            >
              {submittingCase ? '提交中…' : '提交用例'}
            </button>
            {caseTip && <span className="r-meta">{caseTip}</span>}
          </div>
        </div>
      )}

      <div className="chips">
        <StatusBadge status={status} />
        <DifficultyBadge difficulty={question.difficulty} />
        <span className="freq">🔥 {question.frequency}</span>
        {question.tags.map((t) => (
          <button
            key={t}
            type="button"
            className="tag"
            onClick={() => onFilterTag(t)}
          >
            {t}
          </button>
        ))}
      </div>

      <div className="section">
        <h3>题目描述</h3>
        {question.contentHtml ? (
          // 题面 HTML 在后端出口统一过了白名单（HtmlSanitizer），前端只负责渲染
          <div
            className="problem-html"
            dangerouslySetInnerHTML={{ __html: question.contentHtml }}
          />
        ) : (
          <p>（暂无题目描述）</p>
        )}
      </div>

      {(question.inputFormat || question.outputFormat) && (
        <div className="section">
          {question.inputFormat && (
            <>
              <h3>输入格式</h3>
              <div
                className="io"
                dangerouslySetInnerHTML={{ __html: question.inputFormat }}
              />
            </>
          )}
          {question.outputFormat && (
            <>
              <h3>输出格式</h3>
              <div
                className="io"
                dangerouslySetInnerHTML={{ __html: question.outputFormat }}
              />
            </>
          )}
        </div>
      )}

      {question.examples.length > 0 && (
        <div className="section">
          {question.examples.map((ex, i) => (
            <div key={i}>
              <h3>示例 {i + 1}</h3>
              <pre className="example">
                {`输入：${ex.input}\n输出：${ex.output}${
                  ex.explanation ? `\n解释：${ex.explanation}` : ''
                }`}
              </pre>
            </div>
          ))}
        </div>
      )}

      <div className="section">
        <a
          className="leetcode-link"
          href={`https://leetcode.cn/problems/${question.slug}/`}
          target="_blank"
          rel="noopener noreferrer"
        >
          力扣中文原题
        </a>
      </div>

      {history.length > 0 && (
        <div className="section">
          <h3>提交历史</h3>
          {history.map((s) => (
            <div
              key={s.id}
              className={`sub-history-item ${verdictTone(s.verdict, s.status, s.failureReason)}`}
            >
              <span className="s">
                {verdictLabel(s.verdict, s.failureReason)}
              </span>
              <span className="r-meta">
                {joinMeta([
                  formatTimeMs(s.timeMs),
                  formatDateTime(s.createdAt),
                ])}
              </span>
            </div>
          ))}
        </div>
      )}

      <div className="prevnext">
        <button
          type="button"
          disabled={!neighbors.prev}
          onClick={() => neighbors.prev && onNavigate(neighbors.prev.slug)}
        >
          ← 上一题
        </button>
        <button
          type="button"
          disabled={!neighbors.next}
          onClick={() => neighbors.next && onNavigate(neighbors.next.slug)}
        >
          下一题 →
        </button>
      </div>
    </div>
  );
}
