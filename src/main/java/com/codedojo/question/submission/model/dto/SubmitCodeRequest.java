package com.codedojo.question.submission.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SubmitCodeRequest {
    @NotBlank(message = "代码不能为空")
    @Size(max = 65536, message = "代码长度不能超过 64KB")
    private String code;
    private String language;
}
