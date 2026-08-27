package com.codedojo.model.entity.question;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("testcase")
public class TestCase {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long questionId;
    private String inputText;
    private String expectedOutput;
    private String source;
    private String confidence;
    private Integer enabled;
}
