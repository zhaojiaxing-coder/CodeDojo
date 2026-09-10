package com.codedojo.judge;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.kafka.JudgeConstants;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judgecase.ReplayDecision;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.enums.SubmissionStatus;
import com.codedojo.model.enums.Verdict;
import com.codedojo.service.judge.impl.JudgeResultWriter;
import com.codedojo.service.question.JudgeCaseService;
import com.codedojo.service.question.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/** 共享判题任务处理逻辑，避免 local/deploy 两套行为漂移。 */
@Slf4j
@Component
public class JudgeTaskProcessor {
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final SubmissionMapper submissionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;
    private final QuestionService questionService;
    private final JudgeResultWriter judgeResultWriter;

    public JudgeTaskProcessor(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                              SubmissionMapper submissionMapper, JudgeCaseMapper judgeCaseMapper,
                              QuestionMapper questionMapper, QuestionService questionService,
                              JudgeResultWriter judgeResultWriter) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.questionService = questionService;
        this.judgeResultWriter = judgeResultWriter;
    }

    public void process(Long submissionId) {
        Submission s = submissionMapper.selectById(submissionId);
        if (s == null || isTerminal(s)) {
            return;
        }
        int claimed = submissionMapper.update(null, new LambdaUpdateWrapper<Submission>()
                .eq(Submission::getId, submissionId)
                .eq(Submission::getStatus, JudgeConstants.STATUS_QUEUED)
                .set(Submission::getStatus, JudgeConstants.STATUS_RUNNING));
        if (claimed == 0) {
            return;
        }

        boolean persisted = false;
        try {
            Question q = questionMapper.selectById(s.getQuestionId());
            if (q == null || !ReplayDecision.CONVERT_OK.equals(q.getConvertStatus())) {
                finishWithoutCases(s, Verdict.CONVERT_BROKEN);
                return;
            }
            List<JudgeCase> cases = judgeCaseMapper.selectList(
                    JudgeCaseService.trustedCases(s.getQuestionId()));
            if (cases.isEmpty()) {
                finishWithoutCases(s, Verdict.NO_TEST_CASE);
                return;
            }
            List<CaseInput> inputs = cases.stream()
                    .map(c -> new CaseInput(c.getId(), c.getInputText(), c.getExpectedOutput()))
                    .toList();
            JudgeReport report = judgeEngine.judge(
                    languageRegistry.resolve(s.getLanguage()), s.getCode(), inputs);
            judgeResultWriter.persist(s, report, cases);
            persisted = true;
            questionService.evictAll();
        } catch (Exception e) {
            if (!persisted) {
                log.error("judge failed: submissionId={}", submissionId, e);
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(Verdict.SYSTEM_ERROR.name());
                submissionMapper.updateById(s);
            } else {
                log.error("cache evict failed after judge: submissionId={}", submissionId, e);
            }
        }
    }

    private void finishWithoutCases(Submission s, Verdict verdict) {
        s.setStatus(JudgeConstants.STATUS_DONE);
        s.setVerdict(verdict.name());
        submissionMapper.updateById(s);
    }

    private boolean isTerminal(Submission s) {
        if (SubmissionStatus.isValid(s.getStatus())) {
            return !JudgeConstants.STATUS_QUEUED.equals(s.getStatus())
                    && !JudgeConstants.STATUS_RUNNING.equals(s.getStatus());
        }
        String verdict = s.getVerdict();
        return verdict != null
                && !JudgeConstants.STATUS_QUEUED.equals(verdict)
                && !JudgeConstants.STATUS_RUNNING.equals(verdict);
    }
}
