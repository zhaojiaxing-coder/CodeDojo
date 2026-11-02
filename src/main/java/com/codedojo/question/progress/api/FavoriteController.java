package com.codedojo.question.progress.api;

import com.codedojo.common.Result;
import com.codedojo.question.progress.model.dto.FavoriteVO;
import com.codedojo.security.LoginUser;
import com.codedojo.question.progress.application.FavoriteService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;

    public FavoriteController(FavoriteService favoriteService) {
        this.favoriteService = favoriteService;
    }

    @PostMapping("/{questionId}")
    public Result<Boolean> toggle(@PathVariable Long questionId,
                                  @AuthenticationPrincipal LoginUser user) {
        return Result.ok(favoriteService.toggle(questionId, user == null ? null : user.getId()));
    }

    @GetMapping
    public Result<List<FavoriteVO>> list(@AuthenticationPrincipal LoginUser user) {
        return Result.ok(favoriteService.list(user == null ? null : user.getId()));
    }
}
