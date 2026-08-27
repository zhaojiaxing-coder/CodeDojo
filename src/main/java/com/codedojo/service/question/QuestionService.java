package com.codedojo.service.question;

import com.codedojo.model.dto.common.PageResult;
import com.codedojo.model.dto.question.QuestionDetail;
import com.codedojo.model.dto.question.QuestionListItem;
import com.codedojo.model.dto.question.QuestionQuery;
import com.codedojo.model.dto.question.TagVO;
import com.codedojo.model.entity.question.Question;

import java.util.List;

public interface QuestionService {

    Question requireQuestion(String slug);

    PageResult<QuestionListItem> page(QuestionQuery query, Long userId);

    QuestionDetail detail(String slug, Long userId);

    List<TagVO> listTags();

    QuestionDetail random(Integer difficulty, String tag, String status, Long userId);

    List<String> tagsOf(Long questionId);

    /** 判题完成/收藏切换后整缓存失效（单用户平台，allEntries 全清成本可忽略）。 */
    void evictAll();
}
