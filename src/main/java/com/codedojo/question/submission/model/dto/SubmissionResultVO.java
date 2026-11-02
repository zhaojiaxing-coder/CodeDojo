package com.codedojo.question.submission.model.dto;

import lombok.Data;

@Data
public class SubmissionResultVO {
    private Long judgeCaseId;
    /**
     * 用例来源（official / ai / manual），仅用于在结果面板上标出「这不是题目自带的示例」。
     *
     * <p>为 {@code null} 只有一种情况：这条明细指向的用例已经被删除，来源无处可查。
     * 它与「输入为 null」必须分开看待——前者是标不出来源，后者是这条用例本来就没有输入。
     */
    private String source;
    private String input;
    private String expected;
    private String verdict;
    private String actualOutput;
    private Long timeMs;
}
