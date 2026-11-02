package com.codedojo.question.browse.model.dto;

import lombok.Data;

@Data
public class TagVO {
    private Long id;
    private String name;
    private String slug;
    private long count;
}
