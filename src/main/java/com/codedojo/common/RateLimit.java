package com.codedojo.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口限流注解：配合 RateLimitAspect 使用，基于 Redis 原子计数器（INCR + EXPIRE）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    /** 窗口内最大请求次数 */
    int limit() default 30;

    /** 窗口时长（秒） */
    int windowSeconds() default 60;
}
