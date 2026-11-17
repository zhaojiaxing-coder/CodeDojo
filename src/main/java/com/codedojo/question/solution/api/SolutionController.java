package com.codedojo.question.solution.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.solution.application.SolutionService;
import com.codedojo.question.solution.model.dto.SolutionSaveRequest;
import com.codedojo.question.solution.model.dto.SolutionStateVO;
import com.codedojo.question.solution.model.dto.SolutionSummaryVO;
import com.codedojo.question.solution.model.dto.SolutionVO;
import com.codedojo.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class SolutionController {

    private final SolutionService solutionService;

    public SolutionController(SolutionService solutionService) {
        this.solutionService = solutionService;
    }

    /** 题目下的题解列表；未通过该题时 unlocked=false，正文不下发。 */
    @GetMapping("/api/questions/{slug}/solutions")
    @RateLimit(limit = 120, windowSeconds = 60)
    public Result<PageResult<SolutionSummaryVO>> list(
            @PathVariable String slug,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "hot") String sort,
            @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.page(slug, page, size, sort, user.getId()));
    }

    /** 题解区状态：能不能写、正文解锁没有、我的是哪一篇。 */
    @GetMapping("/api/questions/{slug}/solutions/state")
    public Result<SolutionStateVO> state(@PathVariable String slug,
                                         @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.state(slug, user.getId()));
    }

    /** 我写过的题解：GET /api/my/solutions */
    @GetMapping("/api/my/solutions")
    public Result<PageResult<SolutionSummaryVO>> mine(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.mine(page, size, user.getId()));
    }

    @GetMapping("/api/solutions/{id}")
    public Result<SolutionVO> detail(@PathVariable Long id,
                                     @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.get(id, user.getId()));
    }

    @RateLimit(limit = 10, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/solutions")
    public Result<SolutionVO> create(@PathVariable String slug,
                                     @Valid @RequestBody SolutionSaveRequest request,
                                     @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.create(slug, request, user.getId()));
    }

    @PutMapping("/api/solutions/{id}")
    public Result<SolutionVO> update(@PathVariable Long id,
                                     @Valid @RequestBody SolutionSaveRequest request,
                                     @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.update(id, request, user.getId()));
    }

    /** 作者或管理员可删。 */
    @DeleteMapping("/api/solutions/{id}")
    public Result<Void> delete(@PathVariable Long id,
                               @AuthenticationPrincipal AuthenticatedPrincipal user) {
        solutionService.delete(id, user.getId());
        return Result.ok(null);
    }

    /** 点赞开关：返回 true 表示已赞，false 表示已取消。 */
    @PostMapping("/api/solutions/{id}/like")
    public Result<Boolean> like(@PathVariable Long id,
                                @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(solutionService.toggleLike(id, user.getId()));
    }
}
