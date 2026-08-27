package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.ReferenceSolutionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.ReferenceSolution;
import com.codedojo.model.entity.question.JudgeCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ConsensusAuditorTest {

    private static final String SUM_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    private static final String BUGGY_SUM_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    if (a == 4 && b == 5) { System.out.println(999); return; }
                    System.out.println(a + b);
                }
            }
            """;

    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private ReferenceSolutionMapper referenceSolutionMapper;
    @Autowired
    private ConsensusAuditor consensusAuditor;

    private Long questionId;

    @AfterEach
    void cleanup() {
        if (questionId != null) {
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            referenceSolutionMapper.delete(new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
            questionMapper.deleteById(questionId);
        }
    }

    @Test
    void marksConsensusWhenSolutionsAgree() {
        questionId = newQuestion("audit-consensus");
        insertOfficial(questionId, "1 2", "3");
        insertRef(questionId, "optimized", SUM_CODE);
        insertRef(questionId, "brute_force", SUM_CODE);
        Long aiId = insertAi(questionId, "4 5");

        consensusAuditor.audit(questionId);

        JudgeCase ai = judgeCaseMapper.selectById(aiId);
        assertThat(ai.getExpectedOutput()).isEqualTo("9");
        assertThat(ai.getConfidence()).isEqualTo(ConsensusAuditor.CONFIDENCE_CONSENSUS);
        assertThat(ai.getEnabled()).isEqualTo(1);
    }

    @Test
    void marksSuspectWhenSolutionsDisagree() {
        questionId = newQuestion("audit-suspect");
        insertOfficial(questionId, "1 2", "3");
        insertRef(questionId, "optimized", SUM_CODE);
        insertRef(questionId, "brute_force", BUGGY_SUM_CODE);
        Long aiId = insertAi(questionId, "4 5");

        consensusAuditor.audit(questionId);

        JudgeCase ai = judgeCaseMapper.selectById(aiId);
        assertThat(ai.getConfidence()).isEqualTo(ConsensusAuditor.CONFIDENCE_SUSPECT);
        assertThat(ai.getEnabled()).isEqualTo(0);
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

    private Long insertAi(Long questionId, String input) {
        JudgeCase tc = new JudgeCase();
        tc.setQuestionId(questionId);
        tc.setInputText(input);
        tc.setExpectedOutput(null);
        tc.setSource("ai");
        tc.setConfidence(null);
        tc.setEnabled(1);
        judgeCaseMapper.insert(tc);
        return tc.getId();
    }

    private void insertRef(Long questionId, String kind, String code) {
        ReferenceSolution ref = new ReferenceSolution();
        ref.setQuestionId(questionId);
        ref.setKind(kind);
        ref.setCode(code);
        referenceSolutionMapper.insert(ref);
    }
}
