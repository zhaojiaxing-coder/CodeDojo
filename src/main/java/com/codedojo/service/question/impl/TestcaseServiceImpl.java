package com.codedojo.service.question.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.TestCaseMapper;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.TestcaseRequest;
import com.codedojo.model.dto.question.TestcaseVO;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.TestCase;
import com.codedojo.service.question.TestcaseService;
import com.codedojo.testcase.ConsensusAuditor;
import com.codedojo.testcase.ReplayValidator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class TestcaseServiceImpl implements TestcaseService {

    private final QuestionMapper questionMapper;
    private final TestCaseMapper testCaseMapper;
    private final ReplayValidator replayValidator;
    private final ConsensusAuditor consensusAuditor;

    public TestcaseServiceImpl(QuestionMapper questionMapper, TestCaseMapper testCaseMapper,
                               ReplayValidator replayValidator, ConsensusAuditor consensusAuditor) {
        this.questionMapper = questionMapper;
        this.testCaseMapper = testCaseMapper;
        this.replayValidator = replayValidator;
        this.consensusAuditor = consensusAuditor;
    }

    @Override
    public List<TestcaseVO> list(String slug) {
        Question q = requireQuestion(slug);
        List<TestCase> cases = testCaseMapper.selectList(
                new QueryWrapper<TestCase>().eq("question_id", q.getId()).orderByAsc("id"));
        List<TestcaseVO> vos = new ArrayList<>();
        for (TestCase c : cases) {
            vos.add(toVO(c));
        }
        return vos;
    }

    @Override
    public TestcaseVO add(String slug, TestcaseRequest req) {
        Question q = requireQuestion(slug);
        TestCase tc = new TestCase();
        tc.setQuestionId(q.getId());
        tc.setInputText(req.getInputText());
        tc.setExpectedOutput(req.getExpectedOutput());
        tc.setSource(SOURCE_MANUAL);
        tc.setConfidence(CONFIDENCE_SINGLE);
        tc.setEnabled(1);
        testCaseMapper.insert(tc);
        return toVO(tc);
    }

    @Override
    public ReAuditResult reAudit(String slug) {
        Question q = requireQuestion(slug);
        boolean convertOk = replayValidator.validate(q.getId());
        consensusAuditor.audit(q.getId());

        List<TestCase> aiCases = testCaseMapper.selectList(new QueryWrapper<TestCase>()
                .eq("question_id", q.getId()).eq("source", ConsensusAuditor.SOURCE_AI));
        int consensus = 0;
        int suspect = 0;
        for (TestCase tc : aiCases) {
            if (ConsensusAuditor.CONFIDENCE_SUSPECT.equals(tc.getConfidence())) {
                suspect++;
            } else if (ConsensusAuditor.CONFIDENCE_CONSENSUS.equals(tc.getConfidence())) {
                consensus++;
            }
        }
        Question after = questionMapper.selectById(q.getId());
        return new ReAuditResult(convertOk, after == null ? q.getConvertStatus() : after.getConvertStatus(),
                consensus, suspect);
    }

    private Question requireQuestion(String slug) {
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return q;
    }

    private TestcaseVO toVO(TestCase tc) {
        TestcaseVO vo = new TestcaseVO();
        vo.setId(tc.getId());
        vo.setInputText(tc.getInputText());
        vo.setExpectedOutput(tc.getExpectedOutput());
        vo.setSource(tc.getSource());
        vo.setConfidence(tc.getConfidence());
        vo.setEnabled(tc.getEnabled());
        return vo;
    }
}
