package com.codedojo.auth.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.auth.model.dto.AuthResponse;
import com.codedojo.auth.model.dto.LoginRequest;
import com.codedojo.auth.model.dto.RegisterRequest;
import com.codedojo.auth.application.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @RateLimit(limit = 20, windowSeconds = 60)
    public Result<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return Result.ok(authService.register(request));
    }

    @PostMapping("/login")
    @RateLimit(limit = 20, windowSeconds = 60)
    public Result<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.ok(authService.login(request));
    }
}
