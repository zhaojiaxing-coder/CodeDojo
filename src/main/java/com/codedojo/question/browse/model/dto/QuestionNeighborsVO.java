package com.codedojo.question.browse.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 题目的上一题 / 下一题（按题号顺序，与题库列表 sort=frontendId 的排序一致）。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuestionNeighborsVO {
    private QuestionSummaryVO prev;
    private QuestionSummaryVO next;
}
