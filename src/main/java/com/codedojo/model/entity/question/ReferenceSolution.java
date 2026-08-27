package com.codedojo.model.entity.question;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("reference_solution")
public class ReferenceSolution {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long questionId;
    private String kind;
    private String code;
}
