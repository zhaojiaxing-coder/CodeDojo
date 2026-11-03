package com.codedojo.question.progress.api;

import com.codedojo.common.Result;
import com.codedojo.question.progress.model.dto.AddItemRequest;
import com.codedojo.question.progress.model.dto.QuestionCollectionItemVO;
import com.codedojo.question.progress.model.dto.QuestionCollectionRequest;
import com.codedojo.question.progress.model.dto.QuestionCollectionVO;
import com.codedojo.security.AuthenticatedPrincipal;
import com.codedojo.question.progress.application.QuestionCollectionService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/lists")
public class QuestionCollectionController {

    private final QuestionCollectionService problemListService;

    public QuestionCollectionController(QuestionCollectionService problemListService) {
        this.problemListService = problemListService;
    }

    @PostMapping
    public Result<QuestionCollectionVO> create(@Valid @RequestBody QuestionCollectionRequest request,
                                        @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(problemListService.create(user.getId(), request));
    }

    @GetMapping
    public Result<List<QuestionCollectionVO>> list(@AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(problemListService.myLists(user.getId()));
    }

    @GetMapping("/{id}/items")
    public Result<List<QuestionCollectionItemVO>> items(@PathVariable Long id,
                                                 @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(problemListService.items(id, user.getId()));
    }

    @PostMapping("/{id}/items")
    public Result<Void> addItem(@PathVariable Long id,
                                @Valid @RequestBody AddItemRequest request,
                                @AuthenticationPrincipal AuthenticatedPrincipal user) {
        problemListService.addItem(id, user.getId(), request.getQuestionId());
        return Result.ok(null);
    }

    @DeleteMapping("/{id}/items/{questionId}")
    public Result<Void> removeItem(@PathVariable Long id,
                                   @PathVariable Long questionId,
                                   @AuthenticationPrincipal AuthenticatedPrincipal user) {
        problemListService.removeItem(id, user.getId(), questionId);
        return Result.ok(null);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id,
                               @AuthenticationPrincipal AuthenticatedPrincipal user) {
        problemListService.deleteList(id, user.getId());
        return Result.ok(null);
    }
}
