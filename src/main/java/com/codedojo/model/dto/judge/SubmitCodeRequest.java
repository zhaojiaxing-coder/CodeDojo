package com.codedojo.model.dto.judge;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SubmitCodeRequest {
    @NotBlank(message = "代码不能为空")
    private String code;
    private String language;
}
