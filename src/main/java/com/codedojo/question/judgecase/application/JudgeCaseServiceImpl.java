package com.codedojo.question.judgecase.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.support.QuestionLookupService;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.judgecase.model.dto.ReAuditVO;
import com.codedojo.question.judgecase.model.dto.JudgeCaseRequest;
import com.codedojo.question.judgecase.model.dto.JudgeCaseVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.judgecase.policy.ReAuditApplier;
import com.codedojo.question.judgecase.policy.ReAuditPlanner;
import com.codedojo.question.support.QuestionCacheInvalidator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class JudgeCaseServiceImpl implements JudgeCaseService {

    private final JudgeCaseMapper judgeCaseMapper;
    private final ReAuditPlanner reAuditPlanner;
    private final ReAuditApplier reAuditApplier;
    private final QuestionLookupService questionLookupService;
    private final QuestionCacheInvalidator questionCacheInvalidator;

    public JudgeCaseServiceImpl(JudgeCaseMapper judgeCaseMapper,
                                ReAuditPlanner reAuditPlanner, ReAuditApplier reAuditApplier,
                                QuestionLookupService questionLookupService,
                                QuestionCacheInvalidator questionCacheInvalidator) {
        this.judgeCaseMapper = judgeCaseMapper;
        this.reAuditPlanner = reAuditPlanner;
        this.reAuditApplier = reAuditApplier;
        this.questionLookupService = questionLookupService;
        this.questionCacheInvalidator = questionCacheInvalidator;
    }

    /**
     * 普通用户只看得到题目自带的官方示例，管理员看全量（含审核字段）。
     *
     * <p>这条口径**刻意**比提交结果更窄：提交结果里所有用例的内容都下发（只用一枚来源徽章
     * 标出非官方用例），而这里只给官方示例。理由是「用例不是题目材料」——做题前把整套判题数据
     * 一次列全，等于取消判题「遇到第一个非 AC 就返回」带来的天然节流；而结果面板下发的是
     * 用户**已经撞上**的那一条，性质是判题反馈。两者不要为了「看起来一致」而合并。
     */
    @Override
    public List<JudgeCaseVO> list(String slug, boolean includeHidden) {
        Question question = requireQuestion(slug);
        QueryWrapper<JudgeCase> queryWrapper = includeHidden
                ? new QueryWrapper<JudgeCase>().eq("question_id", question.getId())
                : JudgeCaseService.publicCases(question.getId());
        List<JudgeCase> cases = judgeCaseMapper.selectList(queryWrapper.orderByAsc("id"));
        List<JudgeCaseVO> judgeCaseVOs = new ArrayList<>();
        for (JudgeCase judgeCase : cases) {
            judgeCaseVOs.add(includeHidden ? toVO(judgeCase) : toPublicVO(judgeCase));
        }
        return judgeCaseVOs;
    }

    @Override
    public JudgeCaseVO add(String slug, JudgeCaseRequest request) {
        Question question = requireQuestion(slug);
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(question.getId());
        judgeCase.setInputText(request.getInputText());
        judgeCase.setExpectedOutput(request.getExpectedOutput());
        judgeCase.setSource(SOURCE_MANUAL);
        // 手动用例默认进入待审核（pending），不参与正式判题；管理员审核通过后才启用。
        judgeCase.setConfidence(CONFIDENCE_PENDING);
        judgeCase.setEnabled(0);
        judgeCaseMapper.insert(judgeCase);
        return toVO(judgeCase);
    }

    @Override
    public JudgeCaseVO approve(Long caseId) {
        JudgeCase judgeCase = requireCase(caseId);
        judgeCase.setConfidence(CONFIDENCE_APPROVED);
        judgeCase.setEnabled(1);
        judgeCaseMapper.updateById(judgeCase);
        questionCacheInvalidator.evictDetail(judgeCase.getQuestionId());
        return toVO(judgeCase);
    }

    @Override
    public JudgeCaseVO reject(Long caseId) {
        JudgeCase judgeCase = requireCase(caseId);
        judgeCase.setConfidence(CONFIDENCE_REJECTED);
        judgeCase.setEnabled(0);
        judgeCaseMapper.updateById(judgeCase);
        questionCacheInvalidator.evictDetail(judgeCase.getQuestionId());
        return toVO(judgeCase);
    }

    @Override
    public ReAuditVO reAudit(String slug, boolean dryRun) {
        Question question = requireQuestion(slug);
        AuditPlan plan = reAuditPlanner.plan(question);
        if (!dryRun) {
            reAuditApplier.apply(plan);
            questionCacheInvalidator.evictCatalog();
        }
        return toResult(plan, dryRun);
    }

    private ReAuditVO toResult(AuditPlan plan, boolean dryRun) {
        ReAuditVO reAuditVO = new ReAuditVO();
        reAuditVO.setDryRun(dryRun);
        reAuditVO.setConvertOk(plan.converted());
        reAuditVO.setCurrentConvertStatus(plan.currentConvertStatus());
        reAuditVO.setProjectedConvertStatus(plan.projectedConvertStatus());
        reAuditVO.setConvertReason(plan.convertReason());
        reAuditVO.setAnchoredReferences(plan.anchoredReferences());
        reAuditVO.setConsensusCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_CONSENSUS));
        reAuditVO.setSuspectCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_SUSPECT));
        reAuditVO.setCasesToDisable(plan.casesToDisable());
        reAuditVO.setCasesToEnable(plan.casesToEnable());
        reAuditVO.setExpectedOutputRewrites(plan.expectedOutputRewrites());
        reAuditVO.setChanges(plan.changes().stream().map(change -> new ReAuditVO.ChangeVO(
                change.caseId(), change.fromEnabled(), change.toEnabled(), change.fromConfidence(),
                change.toConfidence(), change.toExpectedOutput(), change.reason())).toList());
        reAuditVO.setBlockedReasons(plan.blockedReasons());
        return reAuditVO;
    }

    private JudgeCase requireCase(Long caseId) {
        if (caseId == null) {
            throw new BizException(ErrorCode.JUDGE_CASE_NOT_FOUND, "用例不存在");
        }
        JudgeCase judgeCase = judgeCaseMapper.selectById(caseId);
        if (judgeCase == null) {
            throw new BizException(ErrorCode.JUDGE_CASE_NOT_FOUND, "用例不存在");
        }
        return judgeCase;
    }

    private Question requireQuestion(String slug) {
        return questionLookupService.requireQuestion(slug);
    }

    private JudgeCaseVO toVO(JudgeCase judgeCase) {
        JudgeCaseVO judgeCaseVO = new JudgeCaseVO();
        judgeCaseVO.setId(judgeCase.getId());
        judgeCaseVO.setInputText(judgeCase.getInputText());
        judgeCaseVO.setExpectedOutput(judgeCase.getExpectedOutput());
        judgeCaseVO.setSource(judgeCase.getSource());
        judgeCaseVO.setConfidence(judgeCase.getConfidence());
        judgeCaseVO.setEnabled(judgeCase.getEnabled());
        return judgeCaseVO;
    }

    /** 公开视图：不带 confidence/enabled 等内部审核字段。 */
    private JudgeCaseVO toPublicVO(JudgeCase judgeCase) {
        JudgeCaseVO judgeCaseVO = new JudgeCaseVO();
        judgeCaseVO.setId(judgeCase.getId());
        judgeCaseVO.setInputText(judgeCase.getInputText());
        judgeCaseVO.setExpectedOutput(judgeCase.getExpectedOutput());
        judgeCaseVO.setSource(judgeCase.getSource());
        return judgeCaseVO;
    }
}
