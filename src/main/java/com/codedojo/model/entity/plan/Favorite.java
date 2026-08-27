package com.codedojo.model.entity.plan;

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
