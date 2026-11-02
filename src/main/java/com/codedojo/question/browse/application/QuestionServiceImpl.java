package com.codedojo.question.browse.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.common.HtmlSanitizer;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.QuestionStatusMapper;
import com.codedojo.question.persistence.QuestionTagMapper;
import com.codedojo.question.persistence.TagMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.browse.model.dto.QuestionDetail;
import com.codedojo.question.browse.model.dto.QuestionExample;
import com.codedojo.question.browse.model.dto.QuestionListItem;
import com.codedojo.question.browse.model.dto.QuestionNeighbors;
import com.codedojo.question.browse.model.dto.QuestionQuery;
import com.codedojo.question.browse.model.dto.TagVO;
import com.codedojo.question.progress.model.entity.Favorite;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.QuestionStatus;
import com.codedojo.question.model.entity.QuestionTag;
import com.codedojo.question.model.entity.Tag;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.enums.QuestionStatusType;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.browse.application.QuestionService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class QuestionServiceImpl implements QuestionService {

    private final QuestionMapper questionMapper;
    private final TagMapper tagMapper;
    private final QuestionTagMapper questionTagMapper;
    private final QuestionStatusMapper questionStatusMapper;
    private final FavoriteMapper favoriteMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final HtmlSanitizer htmlSanitizer;

    public QuestionServiceImpl(QuestionMapper questionMapper, TagMapper tagMapper,
                               QuestionTagMapper questionTagMapper, QuestionStatusMapper questionStatusMapper,
                               FavoriteMapper favoriteMapper, JudgeCaseMapper judgeCaseMapper,
                               HtmlSanitizer htmlSanitizer) {
        this.questionMapper = questionMapper;
        this.tagMapper = tagMapper;
        this.questionTagMapper = questionTagMapper;
        this.questionStatusMapper = questionStatusMapper;
        this.favoriteMapper = favoriteMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.htmlSanitizer = htmlSanitizer;
    }

    @Override
    public Question requireQuestion(String slug) {
        Question question = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (question == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return question;
    }

    @Override
    @Cacheable(value = "questionList", key = "#query.toString() + ':' + #userId")
    public PageResult<QuestionListItem> page(QuestionQuery query, Long userId) {
        int page = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 20 : query.getSize();
        if (size > 500) {
            size = 500;
        }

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
                return new PageResult<>(List.of(), 0, page, size);
            }
            queryWrapper.exists("SELECT 1 FROM question_tag qt WHERE qt.question_id = question.id AND qt.tag_id = {0}",
                    tag.getId());
        }
        if (query.getStatus() != null && !query.getStatus().isBlank() && userId != null) {
            applyStatusFilter(queryWrapper, query.getStatus().trim(), userId);
        }
        applySort(queryWrapper, query.getSort(), query.getOrder());

        Page<Question> result = questionMapper.selectPage(new Page<>(page, size), queryWrapper);
        List<QuestionListItem> items = listItems(result.getRecords(), userId);
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /**
     * 排序白名单：只认这三种键，别的一律回落「频次降序」。
     *
     * <p>{@code sort} 与 {@code order} 都不会被拼进 SQL——先在这里查表，落到的是固定的
     * orderBy 调用，所以多一个参数不会多一个注入面。
     *
     * <p>两条刻意的取法：
     * <ul>
     *   <li><b>题号固定升序、忽略 {@code order}</b>：题目详情的「上一题/下一题」用的是同一个
     *       顺序（见 {@link #NEIGHBOR_ORDER}），让列表能反序会把这两个顺序拆开。</li>
     *   <li><b>难度排序内部按频次降序</b>：刷题时同一难度先看高频，和默认排序取向一致；
     *       末位统一 {@code id} 升序兜底——并列的行没有稳定次序时，分页边界上会重复出现或整个漏掉。</li>
     * </ul>
     */
    private void applySort(QueryWrapper<Question> queryWrapper, String sort, String order) {
        boolean asc = "asc".equalsIgnoreCase(order);
        if ("frontendId".equals(sort)) {
            queryWrapper.last(NEIGHBOR_ORDER);
            return;
        }
        if ("difficulty".equals(sort)) {
            queryWrapper.orderBy(true, asc, "difficulty").orderByDesc("frequency").orderByAsc("id");
            return;
        }
        queryWrapper.orderBy(true, asc, "frequency").orderByAsc("id");
    }

    @Override
    public QuestionNeighbors neighbors(String slug, Long userId) {
        Question current = requireQuestion(slug);
        Question prev = adjacent(current, false);
        Question next = adjacent(current, true);
        return new QuestionNeighbors(
                prev == null ? null : listItems(List.of(prev), userId).get(0),
                next == null ? null : listItems(List.of(next), userId).get(0));
    }

    /**
     * 题号顺序的排序键，必须与 {@link #page} 在 {@code sort=frontendId} 时使用的完全一致，
     * 否则「上一题/下一题」会和题库列表的顺序对不上。
     */
    private static final String NEIGHBOR_ORDER =
            "ORDER BY (frontend_id IS NULL), CAST(COALESCE(frontend_id, '0') AS UNSIGNED), id";

    /**
     * 取排序键上紧邻的题目（forward=true 取下一题，false 取上一题）。
     *
     * 用一次 LIMIT 1 的定位查询代替「拉全表再找下标」：查询条件就是排序键的三元组比较，
     * 三种情况（题号是否为空 / 题号大小 / id 大小）分别对应排序键的三段。
     */
    private Question adjacent(Question current, boolean forward) {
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

    private static long parseFrontendId(String frontendId) {
        if (frontendId == null) {
            return 0L;
        }
        try {
            return Long.parseLong(frontendId.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    @Override
    @Cacheable(value = "questionDetail", key = "#slug + ':' + #userId")
    public QuestionDetail detail(String slug, Long userId) {
        Question question = requireQuestion(slug);
        QuestionDetail detail = new QuestionDetail();
        detail.setId(question.getId());
        detail.setFrontendId(question.getFrontendId());
        detail.setSlug(question.getSlug());
        detail.setTitle(question.getTitle());
        // 题面会以 dangerouslySetInnerHTML 渲染，出口统一过白名单
        detail.setContentHtml(htmlSanitizer.clean(question.getContentHtml()));
        detail.setDifficulty(question.getDifficulty());
        detail.setFrequency(question.getFrequency());
        detail.setInputFormat(htmlSanitizer.clean(question.getInputFormat()));
        detail.setOutputFormat(htmlSanitizer.clean(question.getOutputFormat()));
        detail.setMainTemplate(question.getMainTemplate());
        detail.setConvertStatus(question.getConvertStatus());
        detail.setTags(tagsOf(question.getId()));
        detail.setStatus(statusOf(question.getId(), userId));
        detail.setFavorite(isFavorite(question.getId(), userId));
        // 只暴露题目自带的官方示例：consensus/approved 属于隐藏判题用例，不能当示例下发
        List<JudgeCase> cases = judgeCaseMapper.selectList(
                JudgeCaseService.publicCases(question.getId()).orderByAsc("id"));
        detail.setExamples(cases.stream().limit(5)
                .map(judgeCase -> new QuestionExample(judgeCase.getInputText(), judgeCase.getExpectedOutput()))
                .toList());
        return detail;
    }

    @Override
    @Cacheable("questionTagsV2")
    public TagVO[] listTags() {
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

    @Override
    public QuestionDetail random(Integer difficulty, String tag, String status, Long userId) {
        QueryWrapper<Question> queryWrapper = new QueryWrapper<>();
        if (difficulty != null) {
            queryWrapper.eq("difficulty", difficulty);
        }
        if (tag != null && !tag.isBlank()) {
            Tag matchedTag = tagMapper.selectOne(new QueryWrapper<Tag>().eq("slug", tag.trim()));
            if (matchedTag == null) {
                return null;
            }
            queryWrapper.inSql("id", "SELECT question_id FROM question_tag WHERE tag_id = " + matchedTag.getId());
        }
        if (status != null && !status.isBlank() && userId != null) {
            applyStatusFilter(queryWrapper, status.trim(), userId);
        }
        queryWrapper.last("ORDER BY RAND() LIMIT 1");
        Question question = questionMapper.selectOne(queryWrapper);
        return question == null ? null : detail(question.getSlug(), userId);
    }

    /**
     * 状态筛选（列表与随机共用同一语义，杜绝注入）：
     * todo = 没有任何状态记录或状态不是 tried/solved；tried/solved 走状态表精确匹配。
     * 非法状态直接抛参数错误。
     */
    private void applyStatusFilter(QueryWrapper<Question> queryWrapper, String status, Long userId) {
        if (QuestionStatusType.TODO.value.equals(status)) {
            queryWrapper.notExists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
                            + " AND qs.question_id = question.id AND qs.status IN ('tried','solved')",
                    userId);
        } else if (QuestionStatusType.TRIED.value.equals(status)
                || QuestionStatusType.SOLVED.value.equals(status)) {
            queryWrapper.exists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
                            + " AND qs.question_id = question.id AND qs.status = {1}",
                    userId, status);
        } else {
            throw new BizException(ErrorCode.INVALID_PARAM, "无效的题目状态: " + status);
        }
    }

    @Override
    public List<QuestionListItem> listItems(List<Question> questions, Long userId) {
        if (questions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, List<String>> tagsByQuestion = tagsByQuestion(ids);
        Map<Long, String> statusByQuestion = statusByQuestion(ids, userId);
        Set<Long> favorites = favoriteIds(ids, userId);

        List<QuestionListItem> items = new ArrayList<>();
        for (Question question : questions) {
            QuestionListItem item = new QuestionListItem();
            item.setId(question.getId());
            item.setFrontendId(question.getFrontendId());
            item.setSlug(question.getSlug());
            item.setTitle(question.getTitle());
            item.setDifficulty(question.getDifficulty());
            item.setFrequency(question.getFrequency());
            item.setConvertStatus(question.getConvertStatus());
            item.setTags(tagsByQuestion.getOrDefault(question.getId(), List.of()));
            item.setStatus(statusByQuestion.getOrDefault(question.getId(), QuestionStatusType.TODO.value));
            item.setFavorite(favorites.contains(question.getId()));
            items.add(item);
        }
        return items;
    }

    private Map<Long, List<String>> tagsByQuestion(List<Long> questionIds) {
        List<QuestionTag> links = questionTagMapper.selectList(
                new QueryWrapper<QuestionTag>().in("question_id", questionIds));
        if (links.isEmpty()) {
            return Map.of();
        }
        List<Long> tagIds = links.stream().map(QuestionTag::getTagId).distinct().toList();
        Map<Long, Tag> tagMap = tagMapper.selectList(new QueryWrapper<Tag>().in("id", tagIds))
                .stream().collect(Collectors.toMap(Tag::getId, Function.identity()));

        Map<Long, List<String>> result = new HashMap<>();
        for (QuestionTag link : links) {
            Tag tag = tagMap.get(link.getTagId());
            if (tag != null) {
                result.computeIfAbsent(link.getQuestionId(), k -> new ArrayList<>()).add(tag.getName());
            }
        }
        return result;
    }

    private Map<Long, String> statusByQuestion(List<Long> questionIds, Long userId) {
        if (userId == null) {
            return Map.of();
        }
        List<QuestionStatus> statuses = questionStatusMapper.selectList(
                new QueryWrapper<QuestionStatus>().eq("user_id", userId).in("question_id", questionIds));
        return statuses.stream().collect(Collectors.toMap(
                QuestionStatus::getQuestionId, questionStatus -> questionStatus.getStatus() == null
                        ? QuestionStatusType.TODO.value : questionStatus.getStatus(), (a, b) -> a));
    }

    private Set<Long> favoriteIds(List<Long> questionIds, Long userId) {
        if (userId == null) {
            return Set.of();
        }
        List<Favorite> favorites = favoriteMapper.selectList(
                new QueryWrapper<Favorite>().eq("user_id", userId).in("question_id", questionIds));
        return favorites.stream().map(Favorite::getQuestionId).collect(Collectors.toCollection(HashSet::new));
    }

    private String statusOf(Long questionId, Long userId) {
        if (userId == null) {
            return QuestionStatusType.TODO.value;
        }
        QuestionStatus questionStatus = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId));
        return questionStatus == null || questionStatus.getStatus() == null ? QuestionStatusType.TODO.value : questionStatus.getStatus();
    }

    private boolean isFavorite(Long questionId, Long userId) {
        if (userId == null) {
            return false;
        }
        return favoriteMapper.selectCount(new QueryWrapper<Favorite>()
                .eq("user_id", userId).eq("question_id", questionId)) > 0;
    }

    @Override
    public List<String> tagsOf(Long questionId) {
        List<QuestionTag> links = questionTagMapper.selectList(
                new QueryWrapper<QuestionTag>().eq("question_id", questionId));
        if (links.isEmpty()) {
            return List.of();
        }
        List<Long> tagIds = links.stream().map(QuestionTag::getTagId).toList();
        return tagMapper.selectList(new QueryWrapper<Tag>().in("id", tagIds))
                .stream().map(Tag::getName).toList();
    }

    @Override
    @CacheEvict(cacheNames = {"questionDetail", "questionList", "questionTagsV2"}, allEntries = true)
    public void evictAll() {
        // 判题完成 / 收藏切换后由调用方触发：单用户平台全清成本可忽略
    }
}
