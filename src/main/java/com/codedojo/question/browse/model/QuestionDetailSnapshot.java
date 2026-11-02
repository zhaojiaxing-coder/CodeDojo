package com.codedojo.question.browse.model;

import com.codedojo.question.browse.model.dto.QuestionExampleVO;

import java.util.List;

/** 缓存中的题目详情，不包含用户状态与收藏。 */
public record QuestionDetailSnapshot(
        Long id,
        String frontendId,
        String slug,
        String title,
        String contentHtml,
        Integer difficulty,
        Integer frequency,
        String inputFormat,
        String outputFormat,
        String mainTemplate,
        String convertStatus,
        List<String> tags,
        List<QuestionExampleVO> examples) {

    public QuestionDetailSnapshot {
        tags = List.copyOf(tags);
        examples = List.copyOf(examples);
    }
}
