package com.codedojo.question.browse.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 题目的上一题 / 下一题（按题号顺序，与题库列表 sort=frontendId 的排序一致）。
 *
 * 由后端计算而不是让前端拉全量列表：前端原先用
 * {@code listQuestions({page: 1, size: 500})} 把整个题库拉下来再找相邻项，
 * 而 size 上限恰好是 500 —— 题库超过 500 题后「下一题」会静默错位。
 *
 * 首题/末题对应的方向为 {@code null}。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuestionNeighborsVO {
    private QuestionListItemVO prev;
    private QuestionListItemVO next;
}
