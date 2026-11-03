package com.codedojo.question.progress.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("problem_list_item")
public class QuestionCollectionItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("list_id")
    private Long collectionId;
    private Long questionId;
    private LocalDateTime createdAt;
}
