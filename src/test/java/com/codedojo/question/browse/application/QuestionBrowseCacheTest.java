package com.codedojo.question.browse.application;

import com.codedojo.question.browse.model.dto.QuestionQueryRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuestionBrowseCacheTest {

    private final QuestionBrowseCache cache =
            new QuestionBrowseCache(null, null, null, null, null, null);

    @Test
    void cacheKeyInputIsCanonicalizedWithoutChangingFallbackBehavior() {
        QuestionQueryRequest query = new QuestionQueryRequest();
        query.setPage(0);
        query.setSize(1000);
        query.setSearch("   ");
        query.setTag("\t");
        query.setSort("arbitrary-cache-key");
        query.setOrder("ASC");

        QuestionQueryRequest normalized = cache.normalized(query);

        assertThat(normalized.getPage()).isEqualTo(1);
        assertThat(normalized.getSize()).isEqualTo(500);
        assertThat(normalized.getSearch()).isNull();
        assertThat(normalized.getTag()).isNull();
        assertThat(normalized.getSort()).isEqualTo("frequency");
        assertThat(normalized.getOrder()).isEqualTo("asc");

        QuestionQueryRequest canonical = new QuestionQueryRequest();
        canonical.setPage(1);
        canonical.setSize(500);
        canonical.setSort("frequency");
        canonical.setOrder("asc");
        assertThat(normalized.toString())
                .as("等价请求必须落到同一个缓存 key")
                .isEqualTo(cache.normalized(canonical).toString());
    }

    @Test
    void frontendIdOrderIsCanonicalizedToItsFixedAscendingOrder() {
        QuestionQueryRequest query = new QuestionQueryRequest();
        query.setSort("frontendId");
        query.setOrder("desc");

        QuestionQueryRequest normalized = cache.normalized(query);

        assertThat(normalized.getSort()).isEqualTo("frontendId");
        assertThat(normalized.getOrder()).isEqualTo("asc");
    }
}
