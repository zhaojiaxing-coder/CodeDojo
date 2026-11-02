package com.codedojo.question.draft.model.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {
    @Size(max = 65536, message = "草稿代码长度不能超过 64KB")
    private String code;
    @Size(max = 16, message = "语言名称过长")
    private String language;
}
