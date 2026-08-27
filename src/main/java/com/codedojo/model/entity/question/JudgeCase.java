package com.codedojo.model.entity.question;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("judge_case")
public class JudgeCase {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long questionId;
    private String inputText;
    private String expectedOutput;
    private String source;
    private String confidence;
    private Integer enabled;
}
