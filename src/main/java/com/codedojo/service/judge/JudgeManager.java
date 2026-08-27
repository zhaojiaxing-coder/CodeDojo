package com.codedojo.service.judge;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.enums.QuestionStatusType;
import com.codedojo.model.enums.Verdict;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * 异步判题管理器：内存队列 + 固定并发线程池（并发闸门 = 2），复用 JudgeEngine。
 */
@Component
public class JudgeManager {

    public static final String STATUS_QUEUED = "queued";
    public static final String STATUS_RUNNING = "running";
    private static final int CONCURRENCY = 2;

    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper submissionResultMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionStatusMapper questionStatusMapper;

    private final BlockingQueue<Long> queue = new LinkedBlockingQueue<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY, r -> {
        Thread t = new Thread(r, "judge-worker");
        t.setDaemon(true);
        return t;
    });

    public JudgeManager(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                        SubmissionMapper submissionMapper, SubmissionResultMapper submissionResultMapper,
                        JudgeCaseMapper judgeCaseMapper, QuestionStatusMapper questionStatusMapper) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.submissionResultMapper = submissionResultMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionStatusMapper = questionStatusMapper;
    }

    @PostConstruct
    public void start() {
        for (int i = 0; i < CONCURRENCY; i++) {
            pool.submit(this::consumeLoop);
        }
    }

    @PreDestroy
    public void shutdown() {
        pool.shutdownNow();
    }

    public void enqueue(Long submissionId) {
        queue.add(submissionId);
    }

    private void consumeLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                Long submissionId = queue.take();
                process(submissionId);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // 单次处理异常不中断消费循环
            }
        }
    }

    private void process(Long submissionId) {
        Submission s = submissionMapper.selectById(submissionId);
        if (s == null) {
            return;
        }
        s.setVerdict(STATUS_RUNNING);
        submissionMapper.updateById(s);

        try {
            List<JudgeCase> cases = judgeCaseMapper.selectList(
                    new QueryWrapper<JudgeCase>().eq("question_id", s.getQuestionId()).eq("enabled", 1));
            List<CaseInput> inputs = cases.stream()
                    .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                    .toList();

            JudgeReport report = judgeEngine.judge(languageRegistry.resolve(s.getLanguage()), s.getCode(), inputs);

            List<CaseResult> caseResults = report.getCases();
            for (int i = 0; i < caseResults.size() && i < cases.size(); i++) {
                CaseResult cr = caseResults.get(i);
                SubmissionResult sr = new SubmissionResult();
                sr.setSubmissionId(s.getId());
                sr.setJudgeCaseId(cases.get(i).getId());
                sr.setVerdict(cr.getVerdict().name());
                sr.setActualOutput(cr.getActualOutput());
                sr.setTimeMs(cr.getTimeMs());
                submissionResultMapper.insert(sr);
            }

            long maxMs = caseResults.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0);
            s.setVerdict(report.getVerdict().name());
            s.setTimeMs(maxMs);
            submissionMapper.updateById(s);
            updateQuestionStatus(s.getUserId(), s.getQuestionId(), s.getId(), report.getVerdict());
        } catch (Exception e) {
            s.setVerdict(Verdict.SYSTEM_ERROR.name());
            submissionMapper.updateById(s);
        }
    }

    private void updateQuestionStatus(Long userId, Long questionId, Long submissionId, Verdict verdict) {
        if (userId == null) {
            return;
        }
        QuestionStatus st = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId));
        String target = verdict == Verdict.AC
                ? QuestionStatusType.SOLVED.value : QuestionStatusType.TRIED.value;
        if (st == null) {
            st = new QuestionStatus();
            st.setUserId(userId);
            st.setQuestionId(questionId);
            st.setStatus(target);
            st.setLastSubmissionId(submissionId);
            questionStatusMapper.insert(st);
        } else {
            // solved 一旦达成不回退
            if (verdict == Verdict.AC || !QuestionStatusType.SOLVED.value.equals(st.getStatus())) {
                st.setStatus(target);
            }
            st.setLastSubmissionId(submissionId);
            questionStatusMapper.update(st, new QueryWrapper<QuestionStatus>()
                    .eq("user_id", userId).eq("question_id", questionId));
        }
    }
}
