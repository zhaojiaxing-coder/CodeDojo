package com.codedojo.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口限流注解：按路由模板、HTTP 方法和调用主体计数；具体存储由 RateLimiter 适配器决定。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {

    /** 窗口内最大请求次数 */
    int limit() default 30;

    /** 窗口时长（秒） */
    int windowSeconds() default 60;
}
