package com.codedojo.auth.application;

import com.codedojo.auth.model.dto.AuthVO;
import com.codedojo.auth.model.dto.LoginRequest;
import com.codedojo.auth.model.dto.RegisterRequest;

public interface AuthService {

    AuthVO register(RegisterRequest request);

    AuthVO login(LoginRequest request);
}
