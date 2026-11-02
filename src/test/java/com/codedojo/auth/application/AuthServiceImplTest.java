package com.codedojo.auth.application;

import com.codedojo.auth.model.UserStatus;
import com.codedojo.auth.model.dto.LoginRequest;
import com.codedojo.auth.model.dto.RegisterRequest;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceImplTest {

    @Test
    void duplicateUsernameRaceReturnsBusinessConflictInsteadOfServerError() {
        AppUserMapper appUserMapper = mock(AppUserMapper.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuthService service = new AuthServiceImpl(appUserMapper, passwordEncoder, mock(JwtUtil.class));
        when(appUserMapper.selectCount(any())).thenReturn(0L);
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(appUserMapper.insert(any(AppUser.class)))
                .thenThrow(new DuplicateKeyException("app_user.username"));

        RegisterRequest request = new RegisterRequest();
        request.setUsername("alice");
        request.setPassword("secret123");

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(BizException.class)
                .satisfies(error -> {
                    BizException businessError = (BizException) error;
                    assertThat(businessError.code).isEqualTo(ErrorCode.USERNAME_EXISTS.code);
                    assertThat(businessError.httpStatus.value()).isEqualTo(409);
                });
    }

    @Test
    void disabledAccountCannotObtainANewTokenEvenWithTheCorrectPassword() {
        AppUserMapper appUserMapper = mock(AppUserMapper.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        JwtUtil jwtUtil = mock(JwtUtil.class);
        AuthService service = new AuthServiceImpl(appUserMapper, passwordEncoder, jwtUtil);
        AppUser user = new AppUser();
        user.setId(7L);
        user.setUsername("disabled-user");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setStatus(UserStatus.DISABLED.value());
        when(appUserMapper.selectOne(any())).thenReturn(user);
        when(passwordEncoder.matches("secret123", "hash")).thenReturn(true);

        LoginRequest request = new LoginRequest();
        request.setUsername("disabled-user");
        request.setPassword("secret123");

        assertThatThrownBy(() -> service.login(request))
                .isInstanceOf(BizException.class)
                .satisfies(error -> {
                    BizException businessError = (BizException) error;
                    assertThat(businessError.code).isEqualTo(ErrorCode.FORBIDDEN.code);
                    assertThat(businessError.httpStatus.value()).isEqualTo(403);
                });
        verify(jwtUtil, never()).generate(any(), any());
    }
}
