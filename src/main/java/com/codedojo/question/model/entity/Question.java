package com.codedojo.question.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("question")
public class Question {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String frontendId;
    private String slug;
    private String title;
    private String contentHtml;
    private Integer difficulty;
    private Integer frequency;
    private Integer heatBoost;
    private String inputFormat;
    private String outputFormat;
    private String mainTemplate;
    private String convertStatus;
}
