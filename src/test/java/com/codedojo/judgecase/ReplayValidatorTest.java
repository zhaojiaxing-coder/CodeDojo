package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.JudgeCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ReplayValidatorTest {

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

    private static final String BROKEN_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    System.out.println(0);
                }
            }
            """;

    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private ReplayValidator replayValidator;

    private Long questionId;

    @AfterEach
    void cleanup() {
        if (questionId != null) {
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            questionMapper.deleteById(questionId);
        }
    }

    @Test
    void marksOkWhenReplayPasses() {
        questionId = newQuestion("replay-ac", AC_CODE);
        insertOfficial(questionId, "1 2", "3");

        assertThat(replayValidator.validate(questionId)).isTrue();
        assertThat(questionMapper.selectById(questionId).getConvertStatus()).isEqualTo(ReplayValidator.CONVERT_OK);
    }

    @Test
    void marksBrokenWhenReplayFails() {
        questionId = newQuestion("replay-broken", BROKEN_CODE);
        insertOfficial(questionId, "1 2", "3");

        assertThat(replayValidator.validate(questionId)).isFalse();
        assertThat(questionMapper.selectById(questionId).getConvertStatus())
                .isEqualTo(ReplayValidator.CONVERT_BROKEN);
    }

    private Long newQuestion(String slug, String mainTemplate) {
        Question q = new Question();
        q.setSlug(slug);
        q.setTitle(slug);
        q.setDifficulty(1);
        q.setFrequency(0);
        q.setMainTemplate(mainTemplate);
        q.setConvertStatus("pending");
        questionMapper.insert(q);
        return q.getId();
    }

    private void insertOfficial(Long questionId, String input, String expected) {
        JudgeCase tc = new JudgeCase();
        tc.setQuestionId(questionId);
        tc.setInputText(input);
        tc.setExpectedOutput(expected);
        tc.setSource("official");
        tc.setConfidence("official");
        tc.setEnabled(1);
        judgeCaseMapper.insert(tc);
    }
}
