package com.codedojo.model.dto.question;

import lombok.Data;

@Data
public class TagVO {
    private Long id;
    private String name;
    private String slug;
    private long count;
}
