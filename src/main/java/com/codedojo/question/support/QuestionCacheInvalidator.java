package com.codedojo.question.support;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.Objects;

/** 题目内容变更时唯一的缓存失效入口。用户状态与收藏不进入这些缓存。 */
@Component
public class QuestionCacheInvalidator {

    private final CacheManager cacheManager;

    public QuestionCacheInvalidator(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public void evictDetail(Long questionId) {
        cache(QuestionCacheNames.DETAIL).evict(questionId);
    }

    public void evictCatalog() {
        clear(QuestionCacheNames.PAGE);
        clear(QuestionCacheNames.DETAIL);
        clear(QuestionCacheNames.TAGS);
    }

    private void clear(String cacheName) {
        cache(cacheName).clear();
    }

    private Cache cache(String cacheName) {
        return Objects.requireNonNull(cacheManager.getCache(cacheName), cacheName);
    }
}
