package com.codedojo.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RunRequest {
    @NotBlank(message = "代码不能为空")
    private String code;
    private String input;
}
