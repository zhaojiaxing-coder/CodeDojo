package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.enums.Verdict;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 回放校验：用题目的 mainTemplate 跑官方示例，验证 ACM 转换是否正确。
 * 全过 → convert_status=ok；否则 → 待修复。
 */
@Component
public class ReplayValidator {

    public static final String CONVERT_OK = "ok";
    public static final String CONVERT_BROKEN = "待修复";
    public static final String SOURCE_OFFICIAL = "official";

    private final QuestionMapper questionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final JudgeEngine judgeEngine;
    private final JavaLanguage javaLanguage;

    public ReplayValidator(QuestionMapper questionMapper, JudgeCaseMapper judgeCaseMapper,
                           JudgeEngine judgeEngine, JavaLanguage javaLanguage) {
        this.questionMapper = questionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.judgeEngine = judgeEngine;
        this.javaLanguage = javaLanguage;
    }

    public boolean validate(Long questionId) {
        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            return false;
        }
        List<JudgeCase> officials = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).eq("source", SOURCE_OFFICIAL));
        if (officials.isEmpty()) {
            // 无官方示例，无法回放；不判定为转换失败
            return true;
        }
        if (q.getMainTemplate() == null || q.getMainTemplate().isBlank()) {
            markBroken(q);
            return false;
        }
        List<CaseInput> inputs = officials.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                .toList();
        JudgeReport report = judgeEngine.judge(javaLanguage, q.getMainTemplate(), inputs);
        if (report.getVerdict() == Verdict.AC) {
            q.setConvertStatus(CONVERT_OK);
            questionMapper.updateById(q);
            return true;
        }
        markBroken(q);
        return false;
    }

    private void markBroken(Question q) {
        q.setConvertStatus(CONVERT_BROKEN);
        questionMapper.updateById(q);
    }
}
