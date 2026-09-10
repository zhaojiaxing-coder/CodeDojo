package com.codedojo.service.question.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.JudgeCaseRequest;
import com.codedojo.model.dto.question.JudgeCaseVO;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.service.question.JudgeCaseService;
import com.codedojo.service.question.QuestionService;
import com.codedojo.judgecase.ConsensusAuditor;
import com.codedojo.judgecase.ReplayValidator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class JudgeCaseServiceImpl implements JudgeCaseService {

    private final QuestionMapper questionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final ReplayValidator replayValidator;
    private final ConsensusAuditor consensusAuditor;
    private final QuestionService questionService;

    public JudgeCaseServiceImpl(QuestionMapper questionMapper, JudgeCaseMapper judgeCaseMapper,
                                ReplayValidator replayValidator, ConsensusAuditor consensusAuditor,
                                QuestionService questionService) {
        this.questionMapper = questionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.replayValidator = replayValidator;
        this.consensusAuditor = consensusAuditor;
        this.questionService = questionService;
    }

    /**
     * 隐藏用例（consensus/approved）不能下发给普通用户，否则可以针对隐藏数据写特判；
     * 管理员需要全量用于审核。
     */
    @Override
    public List<JudgeCaseVO> list(String slug, boolean includeHidden) {
        Question q = requireQuestion(slug);
        QueryWrapper<JudgeCase> qw = includeHidden
                ? new QueryWrapper<JudgeCase>().eq("question_id", q.getId())
                : JudgeCaseService.publicCases(q.getId());
        List<JudgeCase> cases = judgeCaseMapper.selectList(qw.orderByAsc("id"));
        List<JudgeCaseVO> vos = new ArrayList<>();
        for (JudgeCase c : cases) {
            vos.add(includeHidden ? toVO(c) : toPublicVO(c));
        }
        return vos;
    }

    @Override
    public JudgeCaseVO add(String slug, JudgeCaseRequest req) {
        Question q = requireQuestion(slug);
        JudgeCase tc = new JudgeCase();
        tc.setQuestionId(q.getId());
        tc.setInputText(req.getInputText());
        tc.setExpectedOutput(req.getExpectedOutput());
        tc.setSource(SOURCE_MANUAL);
        // 手动用例默认进入待审核（pending），不参与正式判题；管理员审核通过后才启用。
        tc.setConfidence(CONFIDENCE_PENDING);
        tc.setEnabled(0);
        judgeCaseMapper.insert(tc);
        return toVO(tc);
    }

    @Override
    public JudgeCaseVO approve(Long caseId) {
        JudgeCase tc = requireCase(caseId);
        tc.setConfidence(CONFIDENCE_APPROVED);
        tc.setEnabled(1);
        judgeCaseMapper.updateById(tc);
        // 用例变更会影响题目详情的 examples，必须失效缓存
        questionService.evictAll();
        return toVO(tc);
    }

    @Override
    public JudgeCaseVO reject(Long caseId) {
        JudgeCase tc = requireCase(caseId);
        tc.setConfidence(CONFIDENCE_REJECTED);
        tc.setEnabled(0);
        judgeCaseMapper.updateById(tc);
        questionService.evictAll();
        return toVO(tc);
    }

    @Override
    public ReAuditResult reAudit(String slug) {
        Question q = requireQuestion(slug);
        boolean convertOk = replayValidator.validate(q.getId());
        consensusAuditor.audit(q.getId());

        List<JudgeCase> aiCases = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", q.getId()).eq("source", ConsensusAuditor.SOURCE_AI));
        int consensus = 0;
        int suspect = 0;
        for (JudgeCase tc : aiCases) {
            if (ConsensusAuditor.CONFIDENCE_SUSPECT.equals(tc.getConfidence())) {
                suspect++;
            } else if (ConsensusAuditor.CONFIDENCE_CONSENSUS.equals(tc.getConfidence())) {
                consensus++;
            }
        }
        Question after = questionMapper.selectById(q.getId());
        // 重审会改写用例置信度与 convert_status，缓存的详情与列表都要失效
        questionService.evictAll();
        return new ReAuditResult(convertOk, after == null ? q.getConvertStatus() : after.getConvertStatus(),
                consensus, suspect);
    }

    private JudgeCase requireCase(Long caseId) {
        if (caseId == null) {
            throw new BizException(ErrorCode.JUDGE_CASE_NOT_FOUND, "用例不存在");
        }
        JudgeCase tc = judgeCaseMapper.selectById(caseId);
        if (tc == null) {
            throw new BizException(ErrorCode.JUDGE_CASE_NOT_FOUND, "用例不存在");
        }
        return tc;
    }

    private Question requireQuestion(String slug) {
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return q;
    }

    private JudgeCaseVO toVO(JudgeCase tc) {
        JudgeCaseVO vo = new JudgeCaseVO();
        vo.setId(tc.getId());
        vo.setInputText(tc.getInputText());
        vo.setExpectedOutput(tc.getExpectedOutput());
        vo.setSource(tc.getSource());
        vo.setConfidence(tc.getConfidence());
        vo.setEnabled(tc.getEnabled());
        return vo;
    }

    /** 公开视图：不带 confidence/enabled 等内部审核字段。 */
    private JudgeCaseVO toPublicVO(JudgeCase tc) {
        JudgeCaseVO vo = new JudgeCaseVO();
        vo.setId(tc.getId());
        vo.setInputText(tc.getInputText());
        vo.setExpectedOutput(tc.getExpectedOutput());
        vo.setSource(tc.getSource());
        return vo;
    }
}
