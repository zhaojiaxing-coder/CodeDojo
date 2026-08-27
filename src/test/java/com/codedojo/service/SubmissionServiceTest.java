package com.codedojo.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.AppUserMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.dto.judge.RunResult;
import com.codedojo.model.dto.judge.SubmissionVO;
import com.codedojo.model.entity.auth.AppUser;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.service.judge.SubmissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

@SpringBootTest
class SubmissionServiceTest {

    private static final String AC_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    @Autowired
    private SubmissionService submissionService;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private QuestionStatusMapper questionStatusMapper;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private SubmissionMapper submissionMapper;
    @Autowired
    private SubmissionResultMapper submissionResultMapper;

    private Long questionId;
    private Long userId;
    private Long submissionId;

    @AfterEach
    void cleanup() {
        if (submissionId != null) {
            submissionResultMapper.delete(new QueryWrapper<SubmissionResult>().eq("submission_id", submissionId));
            submissionMapper.deleteById(submissionId);
        }
        if (questionId != null) {
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            if (userId != null) {
                questionStatusMapper.delete(new QueryWrapper<QuestionStatus>()
                        .eq("question_id", questionId).eq("user_id", userId));
            }
            questionMapper.deleteById(questionId);
        }
        if (userId != null) {
            appUserMapper.deleteById(userId);
        }
    }

    @Test
    void runReturnsOutput() {
        questionId = newQuestion("run-slug");
        RunResult result = submissionService.run("run-slug", AC_CODE, "7 8", "Java", "single");
        assertThat(result.getVerdict()).isEqualTo("OK");
        assertThat(result.getStdout().trim()).isEqualTo("15");
    }

    @Test
    void submitThenPollUntilAccepted() throws InterruptedException {
        userId = newUser();
        questionId = newQuestion("submit-slug");
        insertJudgeCase(questionId, "1 2", "3");

        submissionId = submissionService.submit("submit-slug", AC_CODE, userId, "Java");
        assertThat(submissionId).isNotNull();

        SubmissionVO vo = pollUntilDone(submissionId, userId, 60_000);
        assertThat(vo.getStatus()).isEqualTo("done");
        assertThat(vo.getVerdict()).isEqualTo("AC");
        assertThat(vo.getResults()).hasSize(1);

        QuestionStatus status = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId));
        assertThat(status).isNotNull();
        assertThat(status.getStatus()).isEqualTo("solved");
    }

    private SubmissionVO pollUntilDone(Long id, Long uid, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            SubmissionVO vo = submissionService.getSubmission(id, uid);
            if ("done".equals(vo.getStatus())) {
                return vo;
            }
            Thread.sleep(100);
        }
        fail("submission did not reach done state within timeout");
        return null;
    }

    private Long newQuestion(String slug) {
        Question q = new Question();
        q.setSlug(slug);
        q.setTitle(slug);
        q.setDifficulty(1);
        q.setFrequency(0);
        q.setConvertStatus("ok");
        questionMapper.insert(q);
        return q.getId();
    }

    private void insertJudgeCase(Long questionId, String input, String expected) {
        JudgeCase tc = new JudgeCase();
        tc.setQuestionId(questionId);
        tc.setInputText(input);
        tc.setExpectedOutput(expected);
        tc.setSource("official");
        tc.setConfidence("official");
        tc.setEnabled(1);
        judgeCaseMapper.insert(tc);
    }

    private Long newUser() {
        AppUser u = new AppUser();
        u.setUsername("judge_user_" + System.nanoTime());
        u.setPasswordHash("x");
        appUserMapper.insert(u);
        return u.getId();
    }
}
