package com.codedojo.service.question;

import com.codedojo.model.dto.common.PageResult;
import com.codedojo.model.dto.question.QuestionDetail;
import com.codedojo.model.dto.question.QuestionListItem;
import com.codedojo.model.dto.question.QuestionNeighbors;
import com.codedojo.model.dto.question.QuestionQuery;
import com.codedojo.model.dto.question.TagVO;
import com.codedojo.model.entity.question.Question;

import java.util.List;

public interface QuestionService {

    Question requireQuestion(String slug);

    PageResult<QuestionListItem> page(QuestionQuery query, Long userId);

    QuestionDetail detail(String slug, Long userId);

    /** 上一题 / 下一题：由后端按题号顺序计算，避免前端拉全量题库来找相邻项。 */
    QuestionNeighbors neighbors(String slug, Long userId);

    TagVO[] listTags();

    QuestionDetail random(Integer difficulty, String tag, String status, Long userId);

    /**
     * 按传入顺序把题目组装成列表项，状态/标签口径与题库列表**完全一致**。
     *
     * <p>收藏页等「只换了筛法、展示列没变」的页面必须走这里，不要自己拼一份 status/tags：
     * 历史上收藏页把 status 硬编码成 todo、tags 写成空列表，同一道题在题库页显示「尝试过」、
     * 在收藏页显示「未做」。
     */
    List<QuestionListItem> listItems(List<Question> questions, Long userId);

    List<String> tagsOf(Long questionId);

    /** 判题完成/收藏切换后整缓存失效（单用户平台，allEntries 全清成本可忽略）。 */
    void evictAll();
}
