package com.codedojo.question.judgecase.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.judgecase.model.ReAuditResult;
import com.codedojo.question.judgecase.model.JudgeCaseRequest;
import com.codedojo.question.judgecase.model.JudgeCaseVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.browse.application.QuestionService;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.judgecase.policy.ReAuditApplier;
import com.codedojo.question.judgecase.policy.ReAuditPlanner;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class JudgeCaseServiceImpl implements JudgeCaseService {

    private final QuestionMapper questionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final ReAuditPlanner reAuditPlanner;
    private final ReAuditApplier reAuditApplier;
    private final QuestionService questionService;

    public JudgeCaseServiceImpl(QuestionMapper questionMapper, JudgeCaseMapper judgeCaseMapper,
                                ReAuditPlanner reAuditPlanner, ReAuditApplier reAuditApplier,
                                QuestionService questionService) {
        this.questionMapper = questionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.reAuditPlanner = reAuditPlanner;
        this.reAuditApplier = reAuditApplier;
        this.questionService = questionService;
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
        // 用例变更会影响题目详情的 examples，必须失效缓存
        questionService.evictAll();
        return toVO(judgeCase);
    }

    @Override
    public JudgeCaseVO reject(Long caseId) {
        JudgeCase judgeCase = requireCase(caseId);
        judgeCase.setConfidence(CONFIDENCE_REJECTED);
        judgeCase.setEnabled(0);
        judgeCaseMapper.updateById(judgeCase);
        questionService.evictAll();
        return toVO(judgeCase);
    }

    @Override
    public ReAuditResult reAudit(String slug, boolean dryRun) {
        Question question = requireQuestion(slug);
        AuditPlan plan = reAuditPlanner.plan(question);
        if (!dryRun) {
            reAuditApplier.apply(plan);
            // 重审会改写用例置信度与 convert_status，缓存的详情与列表都要失效；
            // dry-run 不改任何数据，因此不需要失效缓存。
            questionService.evictAll();
        }
        return toResult(plan, dryRun);
    }

    private ReAuditResult toResult(AuditPlan plan, boolean dryRun) {
        ReAuditResult reAuditResult = new ReAuditResult();
        reAuditResult.setDryRun(dryRun);
        reAuditResult.setConvertOk(plan.converted());
        reAuditResult.setCurrentConvertStatus(plan.currentConvertStatus());
        reAuditResult.setProjectedConvertStatus(plan.projectedConvertStatus());
        reAuditResult.setConvertReason(plan.convertReason());
        reAuditResult.setAnchoredReferences(plan.anchoredReferences());
        reAuditResult.setConsensusCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_CONSENSUS));
        reAuditResult.setSuspectCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_SUSPECT));
        reAuditResult.setCasesToDisable(plan.casesToDisable());
        reAuditResult.setCasesToEnable(plan.casesToEnable());
        reAuditResult.setExpectedOutputRewrites(plan.expectedOutputRewrites());
        reAuditResult.setChanges(plan.changes().stream().map(change -> new ReAuditResult.ChangeVO(
                change.caseId(), change.fromEnabled(), change.toEnabled(), change.fromConfidence(),
                change.toConfidence(), change.toExpectedOutput(), change.reason())).toList());
        reAuditResult.setBlockedReasons(plan.blockedReasons());
        return reAuditResult;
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
        Question question = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (question == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return question;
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
