package com.codedojo.question.browse.model.dto;

import lombok.Data;

@Data
public class QuestionQuery {
    private Integer page = 1;
    private Integer size = 20;
    private Integer difficulty;
    private String tag;
    private String search;
    private String status;
    /** frequency / difficulty / frontendId，白名单见 {@code QuestionBrowseCache#applySort} */
    private String sort = "frequency";
    /** asc / desc；缺省 desc，这样老的 {@code sort=frequency} 行为不变 */
    private String order = "desc";
}
