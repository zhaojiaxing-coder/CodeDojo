package com.codedojo.question.browse.model.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class QuestionQuery {
    @Min(1)
    private Integer page = 1;
    @Min(1)
    @Max(500)
    private Integer size = 20;
    @Min(1)
    @Max(3)
    private Integer difficulty;
    @Size(max = 100)
    private String tag;
    @Size(max = 100)
    private String search;
    @Pattern(regexp = "todo|tried|solved")
    private String status;
    /** frequency / difficulty / frontendId，白名单见 {@code QuestionBrowseCache#applySort} */
    private String sort = "frequency";
    /** asc / desc；缺省 desc，这样老的 {@code sort=frequency} 行为不变 */
    private String order = "desc";
}
