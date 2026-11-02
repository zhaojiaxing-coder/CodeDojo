package com.codedojo.security;

import com.codedojo.auth.model.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** BUG-003：JWT 密钥必须由配置注入，缺失或过短都要拒绝启动。 */
class JwtUtilTest {
    private static final String SECRET = "unit-test-secret-key-at-least-32-bytes-long";

    @Test
    void rejectsBlankSecret() {
        assertThatThrownBy(() -> new JwtUtil("", 60_000)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtUtil("too-short", 60_000)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void roundTripsToken() {
        JwtUtil util = new JwtUtil(SECRET, 60_000);
        String token = util.generate(7L, "someone", UserRole.ADMIN);
        var claims = util.parse(token);
        assertThat(util.parseUserId(claims)).isEqualTo(7L);
        assertThat(util.parseRole(claims)).isEqualTo(UserRole.ADMIN);
    }

    @Test
    void contextFailsFastWhenSecretMissing() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtUtil.class)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void contextStartsWhenSecretProvided() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtUtil.class)
                .withPropertyValues("jwt.secret=" + SECRET)
                .run(context -> assertThat(context).hasSingleBean(JwtUtil.class));
    }
}
