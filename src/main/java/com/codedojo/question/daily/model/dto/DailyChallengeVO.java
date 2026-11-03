package com.codedojo.question.daily.model.dto;

import com.codedojo.question.browse.model.dto.QuestionListItemVO;
import lombok.Data;

import java.util.List;

/**
 * 每日一题：今天的题目 + 当天的完成情况 + 最近几天的记录。
 *
 * <p>「今天」按应用时区（{@code app.time-zone}）算，与 {@code StatsService} 的连续打卡、
 * {@code recent14Days} 用同一个 {@link java.time.Clock}，避免同一份数据在两个页面上按不同时区切日。
 */
@Data
public class DailyChallengeVO {

    /** 题目归属的自然日，yyyy-MM-dd。 */
    private String date;

    /** 今天的题目；题库里没有可判题时为 null，前端按空态处理。 */
    private QuestionListItemVO question;

    /** 该题的整体状态（todo / tried / solved），不是「今天」的状态。 */
    private String status;

    /** 今天是否已有通过的提交。 */
    private boolean solvedToday;

    /** 今天的提交次数（含未通过）；用来区分「还没做」和「做了没对」。 */
    private long attemptsToday;

    /** 最近若干天（含今天）的每日一题记录，按日期升序。 */
    private List<DailyHistoryItemVO> recent;
}
