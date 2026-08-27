package com.codedojo.model.entity.question;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("question_tag")
public class QuestionTag {
    private Long questionId;
    private Long tagId;
}
