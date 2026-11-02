package com.codedojo.question.progress.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class StatsDTO {
    private long totalQuestions;
    private long solved;
    private long tried;
    private long todo;
    private long totalSubmissions;
    private Map<Integer, Long> solvedByDifficulty;
    private List<DayCount> recent14Days;
    private int streak;

    @Data
    @AllArgsConstructor
    public static class DayCount {
        private String date;
        private long count;
    }
}
