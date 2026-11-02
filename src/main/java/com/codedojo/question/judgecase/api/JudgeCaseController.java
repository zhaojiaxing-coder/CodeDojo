package com.codedojo.question.judgecase.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.question.judgecase.model.dto.ReAuditVO;
import com.codedojo.question.judgecase.model.dto.JudgeCaseRequest;
import com.codedojo.question.judgecase.model.dto.JudgeCaseVO;
import com.codedojo.security.AuthenticatedPrincipal;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class JudgeCaseController {

    private final JudgeCaseService judgeCaseService;

    public JudgeCaseController(JudgeCaseService judgeCaseService) {
        this.judgeCaseService = judgeCaseService;
    }

    /**
     * 普通用户只拿得到题目自带的官方示例；非官方用例与审核字段仅管理员可见。
     *
     * <p>这个布尔值是**服务端从 principal 算出来的**，不是请求参数——否则任何人加一个
     * {@code ?includeHidden=true} 就能看到隐藏用例，而隐藏用例正是「不能给做题人看的判题数据」。
     *
     * <p>提交结果那边会更宽（内容全下发 + 来源徽章），两边口径不同是刻意的，
     * 原因写在 {@code JudgeCaseServiceImpl#list}。
     */
    @GetMapping("/api/questions/{slug}/judge-cases")
    public Result<List<JudgeCaseVO>> list(@PathVariable String slug,
                                          @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(judgeCaseService.list(slug, user.isAdmin()));
    }

    /**
     * 任意登录用户可提交候选用例：默认 pending、不参与正式判题，管理员审核通过后才启用。
     *
     * <p>用例不记提交人（表里没有这一列），所以这里拿不到 {@code user} 也没传——
     * 「谁提的」目前没有落点，属于待决的产品问题，不是漏写。
     */
    @RateLimit(limit = 20, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/judge-cases")
    public Result<JudgeCaseVO> add(@PathVariable String slug,
                                   @Valid @RequestBody JudgeCaseRequest request) {
        return Result.ok(judgeCaseService.add(slug, request));
    }

    /** 管理员审核：通过用例，参与正式判题。 */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/api/judge-cases/{id}/approve")
    public Result<JudgeCaseVO> approve(@PathVariable Long id) {
        return Result.ok(judgeCaseService.approve(id));
    }

    /** 管理员审核：驳回用例。 */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/api/judge-cases/{id}/reject")
    public Result<JudgeCaseVO> reject(@PathVariable Long id) {
        return Result.ok(judgeCaseService.reject(id));
    }

    /**
     * 重型操作（重放参考解 + AI 共识审计）：仅管理员，且限流。
     *
     * <p><b>默认 dry-run</b>：只返回「会发生什么」（哪些用例会被停用/启用、期望输出会被改写、
     * convert_status 会变成什么），一列都不写。要真正落地必须显式 {@code ?dryRun=false}。
     * 这样做的原因是改造前的 re-audit 会不可逆地改写题库：点一次就可能把带官方示例的题目
     * 全部翻成「待修复」（进而拒绝一切提交），同时把该题 AI 用例整批停用。
     */
    @PreAuthorize("hasRole('ADMIN')")
    @RateLimit(limit = 5, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/re-audit")
    public Result<ReAuditVO> reAudit(@PathVariable String slug,
                                         @RequestParam(name = "dryRun", defaultValue = "true") boolean dryRun) {
        return Result.ok(judgeCaseService.reAudit(slug, dryRun));
    }
}
