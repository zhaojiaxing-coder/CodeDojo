package com.codedojo.question.solution.model.dto;

/**
 * 题解区的入口状态：决定前端显示「写题解」还是「编辑我的题解」，
 * 以及是否需要展示「通过本题后可见」。
 *
 * @param canWrite 能否发布新题解（已通过该题或管理员）
 * @param unlocked 能否阅读正文（已通过、管理员，或自己已有一篇）
 * @param questionTitle 题目标题，供页面标题使用
 * @param mine     我已发布的题解；没有则为 null
 */
public record SolutionStateVO(boolean canWrite, boolean unlocked, String questionTitle,
                              SolutionSummaryVO mine) {
}
