package com.codedojo.common;

import java.time.Duration;

public interface RateLimiter {

    /** 原子增加计数，并在窗口首次创建时设置过期时间。 */
    long increment(String key, Duration window);
}
