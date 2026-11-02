package com.codedojo.question.judgecase.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class JudgeCaseRequest {
    @NotBlank(message = "输入不能为空")
    @Size(max = 65536, message = "输入长度不能超过 64KB")
    private String inputText;
    @NotBlank(message = "期望输出不能为空")
    @Size(max = 65536, message = "期望输出长度不能超过 64KB")
    private String expectedOutput;
}
