package com.codedojo.question.submission.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RunRequest {
    @NotBlank(message = "代码不能为空")
    @Size(max = 65536, message = "代码长度不能超过 64KB")
    private String code;
    @Size(max = 65536, message = "输入长度不能超过 64KB")
    private String input;
    private String language;
    /** official（默认，跑官方示例用例）/ single（用 input 调试） */
    @NotNull(message = "运行模式不能为空")
    @Pattern(regexp = "official|single", message = "运行模式只能是 official 或 single")
    private String mode = "official";
}
