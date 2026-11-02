package com.codedojo.question.browse.model;

import java.util.List;

/** 缓存中的题目列表项，不包含任何用户状态。 */
public record QuestionListItemSnapshot(
        Long id,
        String frontendId,
        String slug,
        String title,
        Integer difficulty,
        Integer frequency,
        String convertStatus,
        List<String> tags) {

    public QuestionListItemSnapshot {
        tags = List.copyOf(tags);
    }
}
