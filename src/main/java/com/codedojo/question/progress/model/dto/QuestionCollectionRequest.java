package com.codedojo.question.progress.model.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuestionCollectionRequest {
    @NotBlank(message = "题单名称不能为空")
    @Size(max = 128, message = "题单名称长度不能超过 128")
    private String name;
    @Size(max = 255, message = "描述长度不能超过 255")
    private String description;
    @Min(value = 1, message = "目标天数至少为 1")
    private Integer targetDays;
}
