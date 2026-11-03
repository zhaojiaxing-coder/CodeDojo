package com.codedojo.question.daily.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** 每日一题的历史条目：只带列表需要的字段，不含正文。 */
@Data
@AllArgsConstructor
public class DailyHistoryItemVO {

    private String date;

    private String slug;

    private String title;

    private Integer difficulty;

    /** 当天在该题上是否有通过的提交。 */
    private boolean solved;

    /** 当天在该题上的提交次数。 */
    private long attempts;
}
