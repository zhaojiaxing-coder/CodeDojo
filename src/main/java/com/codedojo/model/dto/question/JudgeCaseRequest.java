package com.codedojo.model.dto.question;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class JudgeCaseRequest {
    @NotBlank(message = "输入不能为空")
    private String inputText;
    private String expectedOutput;
}
