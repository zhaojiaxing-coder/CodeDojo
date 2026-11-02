package com.codedojo.question.browse.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.common.HtmlSanitizer;
import com.codedojo.question.browse.model.QuestionDetailSnapshot;
import com.codedojo.question.browse.model.QuestionPageSnapshot;
import com.codedojo.question.browse.model.dto.QuestionExampleVO;
import com.codedojo.question.browse.model.dto.QuestionQueryRequest;
import com.codedojo.question.browse.model.dto.TagVO;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.QuestionTag;
import com.codedojo.question.model.entity.Tag;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.QuestionTagMapper;
import com.codedojo.question.persistence.TagMapper;
import com.codedojo.question.support.QuestionCacheNames;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 题目目录中的稳定内容缓存。
 *
 * <p>用户做题状态和收藏不属于这里的缓存条目，读取时由列表投影按 user 叠加。
 */
@Component
public class QuestionBrowseCache {

    private static final String NEIGHBOR_ORDER =
            "ORDER BY (frontend_id IS NULL), CAST(COALESCE(frontend_id, '0') AS UNSIGNED), id";

    private final QuestionMapper questionMapper;
    private final TagMapper tagMapper;
    private final QuestionTagMapper questionTagMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final HtmlSanitizer htmlSanitizer;
    private final QuestionListAssembler questionListAssembler;

    public QuestionBrowseCache(QuestionMapper questionMapper, TagMapper tagMapper,
                               QuestionTagMapper questionTagMapper, JudgeCaseMapper judgeCaseMapper,
                               HtmlSanitizer htmlSanitizer, QuestionListAssembler questionListAssembler) {
        this.questionMapper = questionMapper;
        this.tagMapper = tagMapper;
        this.questionTagMapper = questionTagMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.htmlSanitizer = htmlSanitizer;
        this.questionListAssembler = questionListAssembler;
    }

    /** 只缓存常见的前 20 页；更大的页码仍可查询，但不能无限制造缓存 key。 */
    @Cacheable(value = QuestionCacheNames.PAGE, key = "#query.toString()",
            condition = "#query.page <= 20")
    public QuestionPageSnapshot page(QuestionQueryRequest query) {
        int pageNumber = pageNumber(query);
        int pageSize = pageSize(query);
        QueryWrapper<Question> queryWrapper = new QueryWrapper<>();
        if (query.getDifficulty() != null) {
            queryWrapper.eq("difficulty", query.getDifficulty());
        }
        if (query.getSearch() != null && !query.getSearch().isBlank()) {
            queryWrapper.like("title", query.getSearch().trim());
        }
        if (query.getTag() != null && !query.getTag().isBlank()) {
            Tag tag = tagMapper.selectOne(new QueryWrapper<Tag>().eq("slug", query.getTag().trim()));
            if (tag == null) {
                return new QuestionPageSnapshot(List.of(), 0, pageNumber, pageSize);
            }
            queryWrapper.exists("SELECT 1 FROM question_tag qt"
                            + " WHERE qt.question_id = question.id AND qt.tag_id = {0}",
                    tag.getId());
        }
        applySort(queryWrapper, query.getSort(), query.getOrder());
        Page<Question> result = questionMapper.selectPage(
                new Page<>(pageNumber, pageSize), queryWrapper);
        return new QuestionPageSnapshot(
                questionListAssembler.baseItems(result.getRecords()),
                result.getTotal(),
                result.getCurrent(),
                result.getSize());
    }

    @Cacheable(value = QuestionCacheNames.DETAIL, key = "#questionId")
    public QuestionDetailSnapshot detail(Long questionId) {
        Question question = questionMapper.selectById(questionId);
        if (question == null) {
            return null;
        }
        List<JudgeCase> cases = judgeCaseMapper.selectList(
                JudgeCaseService.publicCases(question.getId()).orderByAsc("id"));
        List<QuestionExampleVO> examples = cases.stream().limit(5)
                .map(judgeCase -> new QuestionExampleVO(
                        judgeCase.getInputText(), judgeCase.getExpectedOutput()))
                .toList();
        return new QuestionDetailSnapshot(
                question.getId(),
                question.getFrontendId(),
                question.getSlug(),
                question.getTitle(),
                htmlSanitizer.clean(question.getContentHtml()),
                question.getDifficulty(),
                question.getFrequency(),
                htmlSanitizer.clean(question.getInputFormat()),
                htmlSanitizer.clean(question.getOutputFormat()),
                question.getMainTemplate(),
                question.getConvertStatus(),
                questionListAssembler.tagsOf(question.getId()),
                examples);
    }

    @Cacheable(QuestionCacheNames.TAGS)
    public TagVO[] tags() {
        List<Tag> tags = tagMapper.selectList(new QueryWrapper<Tag>().orderByAsc("id"));
        List<QuestionTag> links = questionTagMapper.selectList(new QueryWrapper<QuestionTag>());
        Map<Long, Long> countByTag = links.stream()
                .collect(Collectors.groupingBy(QuestionTag::getTagId, Collectors.counting()));
        return tags.stream().map(tag -> {
            TagVO tagVO = new TagVO();
            tagVO.setId(tag.getId());
            tagVO.setName(tag.getName());
            tagVO.setSlug(tag.getSlug());
            tagVO.setCount(countByTag.getOrDefault(tag.getId(), 0L));
            return tagVO;
        }).toArray(TagVO[]::new);
    }

    Question adjacent(Question current, boolean forward) {
        int nullFlag = current.getFrontendId() == null ? 1 : 0;
        long frontendId = parseFrontendId(current.getFrontendId());
        String operator = forward ? ">" : "<";

        QueryWrapper<Question> queryWrapper = new QueryWrapper<>();
        queryWrapper.apply("((frontend_id IS NULL) " + operator + " {0})"
                        + " OR ((frontend_id IS NULL) = {0}"
                        + " AND CAST(COALESCE(frontend_id, '0') AS UNSIGNED) " + operator + " {1})"
                        + " OR ((frontend_id IS NULL) = {0}"
                        + " AND CAST(COALESCE(frontend_id, '0') AS UNSIGNED) = {1}"
                        + " AND id " + operator + " {2})",
                nullFlag, frontendId, current.getId());
        queryWrapper.last(NEIGHBOR_ORDER + (forward ? " ASC" : " DESC") + " LIMIT 1");
        return questionMapper.selectOne(queryWrapper);
    }

    QuestionQueryRequest normalized(QuestionQueryRequest query) {
        QueryResultLimits limits = limits(query);
        QuestionQueryRequest normalized = new QuestionQueryRequest();
        normalized.setPage(limits.pageNumber());
        normalized.setSize(limits.pageSize());
        normalized.setDifficulty(query.getDifficulty());
        normalized.setSearch(normalizedText(query.getSearch()));
        normalized.setTag(normalizedText(query.getTag()));
        String sort = normalizedSort(query.getSort());
        normalized.setSort(sort);
        normalized.setOrder(normalizedOrder(sort, query.getOrder()));
        return normalized;
    }

    int pageNumber(QuestionQueryRequest query) {
        return limits(query).pageNumber();
    }

    int pageSize(QuestionQueryRequest query) {
        return limits(query).pageSize();
    }

    private QueryResultLimits limits(QuestionQueryRequest query) {
        int page = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 20 : query.getSize();
        return new QueryResultLimits(page, Math.min(size, 500));
    }

    static void applySort(QueryWrapper<Question> queryWrapper, String sort, String order) {
        sort = normalizedSort(sort);
        boolean asc = "asc".equalsIgnoreCase(order);
        if ("frontendId".equals(sort)) {
            queryWrapper.last(NEIGHBOR_ORDER);
            return;
        }
        if ("difficulty".equals(sort)) {
            queryWrapper.orderBy(true, asc, "difficulty")
                    .orderByDesc("frequency")
                    .orderByAsc("id");
            return;
        }
        queryWrapper.orderBy(true, asc, "frequency").orderByAsc("id");
    }

    static String normalizedSort(String sort) {
        if ("frontendId".equals(sort) || "difficulty".equals(sort)) {
            return sort;
        }
        return "frequency";
    }

    static String normalizedOrder(String sort, String order) {
        if ("frontendId".equals(sort)) {
            return "asc";
        }
        return "asc".equalsIgnoreCase(order) ? "asc" : "desc";
    }

    private static String normalizedText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    static long parseFrontendId(String frontendId) {
        if (frontendId == null) {
            return 0L;
        }
        try {
            return Long.parseLong(frontendId.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private record QueryResultLimits(int pageNumber, int pageSize) {
    }
}
