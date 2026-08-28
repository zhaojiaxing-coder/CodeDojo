package com.codedojo.service.judge.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.judgecase.ReplayValidator;
import com.codedojo.service.judge.JudgeService;
import com.codedojo.service.question.JudgeCaseService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class JudgeServiceImpl implements JudgeService {

    private final QuestionMapper questionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;

    public JudgeServiceImpl(QuestionMapper questionMapper, JudgeCaseMapper judgeCaseMapper,
                            JudgeEngine judgeEngine, LanguageRegistry languageRegistry) {
        this.questionMapper = questionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
    }

    @Override
    public JudgeReport judge(String slug, String code, String language) {
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        if (!ReplayValidator.CONVERT_OK.equals(q.getConvertStatus())) {
            throw new BizException(ErrorCode.QUESTION_NOT_READY, "题目转换校验未通过，暂不可判题");
        }
        // 只允许可信用例（official/consensus/approved）参与判题
        List<JudgeCase> cases = judgeCaseMapper.selectList(JudgeCaseService.trustedCases(q.getId()));
        List<CaseInput> inputs = cases.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                .toList();
        return judgeEngine.judge(languageRegistry.resolve(language), code, inputs);
    }
}
