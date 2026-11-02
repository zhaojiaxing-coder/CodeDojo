package com.codedojo.question.submission.integration;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.submission.application.RunCodeService;
import com.codedojo.question.submission.application.SubmitCodeService;
import com.codedojo.question.submission.application.SubmissionQueryService;
import com.codedojo.question.submission.model.dto.RunResultVO;
import com.codedojo.question.submission.model.dto.SubmissionVO;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.model.entity.JudgeCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

@SpringBootTest
class SubmissionFlowIntegrationTest {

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
    private RunCodeService runCodeService;
    @Autowired
    private SubmitCodeService submitCodeService;
    @Autowired
    private SubmissionQueryService submissionQueryService;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private UserQuestionProgressMapper userQuestionProgressMapper;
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
                userQuestionProgressMapper.delete(new QueryWrapper<UserQuestionProgress>()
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
        RunResultVO result = runCodeService.run("run-slug", AC_CODE, "7 8", "Java", "single");
        assertThat(result.getVerdict()).isEqualTo("OK");
        assertThat(result.getStdout().trim()).isEqualTo("15");
    }

    @Test
    void submitThenPollUntilAccepted() throws InterruptedException {
        userId = newUser();
        questionId = newQuestion("submit-slug");
        insertJudgeCase(questionId, "1 2", "3");

        submissionId = submitCodeService.submit("submit-slug", AC_CODE, userId, "Java");
        assertThat(submissionId).isNotNull();

        SubmissionVO submissionVO = pollUntilDone(submissionId, userId, 60_000);
        assertThat(submissionVO.getStatus()).isEqualTo("done");
        assertThat(submissionVO.getVerdict()).isEqualTo("AC");
        assertThat(submissionVO.getResults()).hasSize(1);

        UserQuestionProgress status = userQuestionProgressMapper.selectOne(new QueryWrapper<UserQuestionProgress>()
                .eq("user_id", userId).eq("question_id", questionId));
        assertThat(status).isNotNull();
        assertThat(status.getStatus()).isEqualTo("solved");
    }

    private SubmissionVO pollUntilDone(Long id, Long userId, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            SubmissionVO submissionVO = submissionQueryService.getSubmission(id, userId);
            if ("done".equals(submissionVO.getStatus())) {
                return submissionVO;
            }
            Thread.sleep(100);
        }
        fail("submission did not reach done state within timeout");
        return null;
    }

    private Long newQuestion(String slug) {
        Question question = new Question();
        question.setSlug(slug);
        question.setTitle(slug);
        question.setDifficulty(1);
        question.setFrequency(0);
        question.setConvertStatus("ok");
        questionMapper.insert(question);
        return question.getId();
    }

    private void insertJudgeCase(Long questionId, String input, String expected) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(questionId);
        judgeCase.setInputText(input);
        judgeCase.setExpectedOutput(expected);
        judgeCase.setSource("official");
        judgeCase.setConfidence("official");
        judgeCase.setEnabled(1);
        judgeCaseMapper.insert(judgeCase);
    }

    private Long newUser() {
        AppUser user = new AppUser();
        user.setUsername("judge_user_" + System.nanoTime());
        user.setPasswordHash("x");
        appUserMapper.insert(user);
        return user.getId();
    }
}
