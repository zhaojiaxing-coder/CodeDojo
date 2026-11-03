package com.codedojo.question.browse.model;

import java.util.List;

/** 一页题目内容，不含用户状态与收藏。 */
public record QuestionPageSnapshot(
        List<QuestionSummarySnapshot> summaries,
        long total,
        long page,
        long size) {

    public QuestionPageSnapshot {
        summaries = List.copyOf(summaries);
    }
}
