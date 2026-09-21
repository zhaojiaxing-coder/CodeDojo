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
import com.codedojo.judgecase.AuditPlan;
import com.codedojo.judgecase.ReAuditApplier;
import com.codedojo.judgecase.ReAuditPlanner;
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
    public ReAuditResult reAudit(String slug, boolean dryRun) {
        Question q = requireQuestion(slug);
        AuditPlan plan = reAuditPlanner.plan(q);
        if (!dryRun) {
            reAuditApplier.apply(plan);
            // 重审会改写用例置信度与 convert_status，缓存的详情与列表都要失效；
            // dry-run 不改任何数据，因此不需要失效缓存。
            questionService.evictAll();
        }
        return toResult(plan, dryRun);
    }

    private ReAuditResult toResult(AuditPlan plan, boolean dryRun) {
        ReAuditResult r = new ReAuditResult();
        r.setDryRun(dryRun);
        r.setConvertOk(plan.converted());
        r.setCurrentConvertStatus(plan.currentConvertStatus());
        r.setProjectedConvertStatus(plan.projectedConvertStatus());
        r.setConvertReason(plan.convertReason());
        r.setAnchoredReferences(plan.anchoredReferences());
        r.setConsensusCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_CONSENSUS));
        r.setSuspectCount((int) plan.projectedCount(JudgeCaseService.CONFIDENCE_SUSPECT));
        r.setCasesToDisable(plan.casesToDisable());
        r.setCasesToEnable(plan.casesToEnable());
        r.setExpectedOutputRewrites(plan.expectedOutputRewrites());
        r.setChanges(plan.changes().stream().map(c -> new ReAuditResult.ChangeVO(
                c.caseId(), c.fromEnabled(), c.toEnabled(), c.fromConfidence(),
                c.toConfidence(), c.toExpectedOutput(), c.reason())).toList());
        r.setBlockedReasons(plan.blockedReasons());
        return r;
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
