package com.codedojo.auth.application;

import com.codedojo.auth.model.dto.AuthResponse;
import com.codedojo.auth.model.dto.LoginRequest;
import com.codedojo.auth.model.dto.RegisterRequest;

public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);
}
