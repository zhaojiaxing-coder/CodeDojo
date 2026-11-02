package com.codedojo.config;

import com.codedojo.question.support.QuestionCacheNames;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;
import java.util.Map;

/**
 * Redis 缓存配置（Spring Cache 抽象）：
 * - 题目详情/标签默认 TTL 10 分钟；分页结果受筛选条件影响，缩短到 60s
 * - 用户做题状态与收藏不进入缓存
 * - 值序列化用 GenericJackson2JsonRedisSerializer（带类型信息，可反序列化回 DTO）
 */
@Configuration
@EnableCaching
@Profile("deploy")
public class CacheConfig {

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory factory) {
        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(10))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer()));

        RedisCacheConfiguration questionPage = defaults.entryTtl(Duration.ofSeconds(60));
        return RedisCacheManager.builder(factory)
                .cacheDefaults(defaults)
                .withInitialCacheConfigurations(Map.of(QuestionCacheNames.PAGE, questionPage))
                .build();
    }
}
