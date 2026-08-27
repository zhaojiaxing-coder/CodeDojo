package com.codedojo.model.dto.judge;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RunRequest {
    @NotBlank(message = "代码不能为空")
    private String code;
    private String input;
    private String language;
    /** official（默认，跑官方示例用例）/ single（用 input 调试） */
    private String mode;
}
