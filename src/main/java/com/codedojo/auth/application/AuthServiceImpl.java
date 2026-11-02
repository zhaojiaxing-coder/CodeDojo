package com.codedojo.auth.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.auth.model.dto.AuthVO;
import com.codedojo.auth.model.dto.LoginRequest;
import com.codedojo.auth.model.dto.RegisterRequest;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.auth.model.UserRole;
import com.codedojo.auth.model.UserStatus;
import com.codedojo.security.JwtUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthServiceImpl implements AuthService {

    private final AppUserMapper appUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthServiceImpl(AppUserMapper appUserMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.appUserMapper = appUserMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    @Override
    public AuthVO register(RegisterRequest request) {
        Long count = appUserMapper.selectCount(
                new QueryWrapper<AppUser>().eq("username", request.getUsername()));
        if (count != null && count > 0) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }
        AppUser user = new AppUser();
        user.setUsername(request.getUsername());
        user.setEmail(request.getEmail());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(UserRole.USER.value());
        try {
            appUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }
        return buildAuthVO(user);
    }

    @Override
    public AuthVO login(LoginRequest request) {
        AppUser user = appUserMapper.selectOne(
                new QueryWrapper<AppUser>().eq("username", request.getUsername()));
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.WRONG_PASSWORD);
        }
        if (UserStatus.from(user.getStatus()) != UserStatus.ACTIVE) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已停用");
        }
        return buildAuthVO(user);
    }

    private AuthVO buildAuthVO(AppUser user) {
        UserRole role = UserRole.from(user.getRole());
        String token = jwtUtil.generate(user.getId(), user.getUsername());
        return new AuthVO(token, user.getId(), user.getUsername(), user.getEmail(), role.value());
    }
}
