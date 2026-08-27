package com.codedojo.service.judge;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.TestCaseMapper;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.TestCase;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class JudgeService {

    private final QuestionMapper questionMapper;
    private final TestCaseMapper testCaseMapper;
    private final JudgeEngine judgeEngine;

    public JudgeService(QuestionMapper questionMapper, TestCaseMapper testCaseMapper, JudgeEngine judgeEngine) {
        this.questionMapper = questionMapper;
        this.testCaseMapper = testCaseMapper;
        this.judgeEngine = judgeEngine;
    }

    public JudgeReport judge(String slug, String code) {
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        List<TestCase> cases = testCaseMapper.selectList(
                new QueryWrapper<TestCase>().eq("question_id", q.getId()).eq("enabled", 1));
        List<CaseInput> inputs = cases.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                .toList();
        return judgeEngine.judge(new JavaLanguage(), code, inputs);
    }
}
