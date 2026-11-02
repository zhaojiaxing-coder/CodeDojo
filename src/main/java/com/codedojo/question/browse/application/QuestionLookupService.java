package com.codedojo.question.browse.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.persistence.QuestionMapper;
import org.springframework.stereotype.Service;

/** 题目存在性查询；不承载缓存与个性化投影。 */
@Service
public class QuestionLookupService {

    private final QuestionMapper questionMapper;

    public QuestionLookupService(QuestionMapper questionMapper) {
        this.questionMapper = questionMapper;
    }

    public Question requireQuestion(String slug) {
        Question question = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (question == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return question;
    }
}
