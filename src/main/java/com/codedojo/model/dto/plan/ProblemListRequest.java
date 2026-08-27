package com.codedojo.model.dto.plan;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProblemListRequest {
    private String name;
    private String description;
    private Integer targetDays;
}
