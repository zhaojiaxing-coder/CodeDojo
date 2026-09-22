package com.codedojo.service.auth;

import com.codedojo.model.dto.auth.AuthResponse;
import com.codedojo.model.dto.auth.LoginRequest;
import com.codedojo.model.dto.auth.RegisterRequest;

public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);
}
