package com.codedojo.config;

import com.codedojo.question.support.QuestionCacheNames;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** local profile 使用进程内缓存，不需要 Redis。 */
@Configuration
@EnableCaching
@Profile("local")
public class LocalCacheConfig {
    @Bean
    public ConcurrentMapCacheManager cacheManager() {
        return new ConcurrentMapCacheManager(
                QuestionCacheNames.PAGE, QuestionCacheNames.DETAIL, QuestionCacheNames.TAGS);
    }
}
