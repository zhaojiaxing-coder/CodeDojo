package com.codedojo.question.progress.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("favorite")
public class Favorite {
    private Long userId;
    private Long questionId;
    private LocalDateTime createdAt;
}
