package com.codedojo.service.question.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.common.HtmlSanitizer;
import com.codedojo.mapper.FavoriteMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.QuestionTagMapper;
import com.codedojo.mapper.TagMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.dto.common.PageResult;
import com.codedojo.model.dto.question.QuestionDetail;
import com.codedojo.model.dto.question.QuestionExample;
import com.codedojo.model.dto.question.QuestionListItem;
import com.codedojo.model.dto.question.QuestionNeighbors;
import com.codedojo.model.dto.question.QuestionQuery;
import com.codedojo.model.dto.question.TagVO;
import com.codedojo.model.entity.plan.Favorite;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.entity.question.QuestionTag;
import com.codedojo.model.entity.question.Tag;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.enums.QuestionStatusType;
import com.codedojo.service.question.JudgeCaseService;
import com.codedojo.service.question.QuestionService;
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
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return q;
    }

    @Override
    @Cacheable(value = "questionList", key = "#query.toString() + ':' + #userId")
    public PageResult<QuestionListItem> page(QuestionQuery query, Long userId) {
        int page = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 20 : query.getSize();
        if (size > 500) {
            size = 500;
        }

        QueryWrapper<Question> qw = new QueryWrapper<>();
        if (query.getDifficulty() != null) {
            qw.eq("difficulty", query.getDifficulty());
        }
        if (query.getSearch() != null && !query.getSearch().isBlank()) {
            qw.like("title", query.getSearch().trim());
        }
        if (query.getTag() != null && !query.getTag().isBlank()) {
            Tag tag = tagMapper.selectOne(new QueryWrapper<Tag>().eq("slug", query.getTag().trim()));
            if (tag == null) {
                return new PageResult<>(List.of(), 0, page, size);
            }
            qw.exists("SELECT 1 FROM question_tag qt WHERE qt.question_id = question.id AND qt.tag_id = {0}",
                    tag.getId());
        }
        if (query.getStatus() != null && !query.getStatus().isBlank() && userId != null) {
            applyStatusFilter(qw, query.getStatus().trim(), userId);
        }
        if ("frontendId".equals(query.getSort())) {
            qw.last("ORDER BY (frontend_id IS NULL), CAST(frontend_id AS UNSIGNED), id");
        } else {
            qw.orderByDesc("frequency").orderByAsc("id");
        }

        Page<Question> result = questionMapper.selectPage(new Page<>(page, size), qw);
        List<QuestionListItem> items = listItems(result.getRecords(), userId);
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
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
        String op = forward ? ">" : "<";

        QueryWrapper<Question> qw = new QueryWrapper<>();
        qw.apply("((frontend_id IS NULL) " + op + " {0})"
                        + " OR ((frontend_id IS NULL) = {0}"
                        + " AND CAST(COALESCE(frontend_id, '0') AS UNSIGNED) " + op + " {1})"
                        + " OR ((frontend_id IS NULL) = {0}"
                        + " AND CAST(COALESCE(frontend_id, '0') AS UNSIGNED) = {1}"
                        + " AND id " + op + " {2})",
                nullFlag, frontendId, current.getId());
        qw.last(NEIGHBOR_ORDER + (forward ? " ASC" : " DESC") + " LIMIT 1");
        return questionMapper.selectOne(qw);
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
        Question q = requireQuestion(slug);
        QuestionDetail d = new QuestionDetail();
        d.setId(q.getId());
        d.setFrontendId(q.getFrontendId());
        d.setSlug(q.getSlug());
        d.setTitle(q.getTitle());
        // 题面会以 dangerouslySetInnerHTML 渲染，出口统一过白名单
        d.setContentHtml(htmlSanitizer.clean(q.getContentHtml()));
        d.setDifficulty(q.getDifficulty());
        d.setFrequency(q.getFrequency());
        d.setInputFormat(htmlSanitizer.clean(q.getInputFormat()));
        d.setOutputFormat(htmlSanitizer.clean(q.getOutputFormat()));
        d.setMainTemplate(q.getMainTemplate());
        d.setConvertStatus(q.getConvertStatus());
        d.setTags(tagsOf(q.getId()));
        d.setStatus(statusOf(q.getId(), userId));
        d.setFavorite(isFavorite(q.getId(), userId));
        // 只暴露题目自带的官方示例：consensus/approved 属于隐藏判题用例，不能当示例下发
        List<JudgeCase> cases = judgeCaseMapper.selectList(
                JudgeCaseService.publicCases(q.getId()).orderByAsc("id"));
        d.setExamples(cases.stream().limit(5)
                .map(c -> new QuestionExample(c.getInputText(), c.getExpectedOutput()))
                .toList());
        return d;
    }

    @Override
    @Cacheable("questionTagsV2")
    public TagVO[] listTags() {
        List<Tag> tags = tagMapper.selectList(new QueryWrapper<Tag>().orderByAsc("id"));
        List<QuestionTag> links = questionTagMapper.selectList(new QueryWrapper<QuestionTag>());
        Map<Long, Long> countByTag = links.stream()
                .collect(Collectors.groupingBy(QuestionTag::getTagId, Collectors.counting()));
        return tags.stream().map(t -> {
            TagVO vo = new TagVO();
            vo.setId(t.getId());
            vo.setName(t.getName());
            vo.setSlug(t.getSlug());
            vo.setCount(countByTag.getOrDefault(t.getId(), 0L));
            return vo;
        }).toArray(TagVO[]::new);
    }

    @Override
    public QuestionDetail random(Integer difficulty, String tag, String status, Long userId) {
        QueryWrapper<Question> qw = new QueryWrapper<>();
        if (difficulty != null) {
            qw.eq("difficulty", difficulty);
        }
        if (tag != null && !tag.isBlank()) {
            Tag t = tagMapper.selectOne(new QueryWrapper<Tag>().eq("slug", tag.trim()));
            if (t == null) {
                return null;
            }
            qw.inSql("id", "SELECT question_id FROM question_tag WHERE tag_id = " + t.getId());
        }
        if (status != null && !status.isBlank() && userId != null) {
            applyStatusFilter(qw, status.trim(), userId);
        }
        qw.last("ORDER BY RAND() LIMIT 1");
        Question q = questionMapper.selectOne(qw);
        return q == null ? null : detail(q.getSlug(), userId);
    }

    /**
     * 状态筛选（列表与随机共用同一语义，杜绝注入）：
     * todo = 没有任何状态记录或状态不是 tried/solved；tried/solved 走状态表精确匹配。
     * 非法状态直接抛参数错误。
     */
    private void applyStatusFilter(QueryWrapper<Question> qw, String status, Long userId) {
        if (QuestionStatusType.TODO.value.equals(status)) {
            qw.notExists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
                            + " AND qs.question_id = question.id AND qs.status IN ('tried','solved')",
                    userId);
        } else if (QuestionStatusType.TRIED.value.equals(status)
                || QuestionStatusType.SOLVED.value.equals(status)) {
            qw.exists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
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
        for (Question q : questions) {
            QuestionListItem item = new QuestionListItem();
            item.setId(q.getId());
            item.setFrontendId(q.getFrontendId());
            item.setSlug(q.getSlug());
            item.setTitle(q.getTitle());
            item.setDifficulty(q.getDifficulty());
            item.setFrequency(q.getFrequency());
            item.setConvertStatus(q.getConvertStatus());
            item.setTags(tagsByQuestion.getOrDefault(q.getId(), List.of()));
            item.setStatus(statusByQuestion.getOrDefault(q.getId(), QuestionStatusType.TODO.value));
            item.setFavorite(favorites.contains(q.getId()));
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
                QuestionStatus::getQuestionId, s -> s.getStatus() == null
                        ? QuestionStatusType.TODO.value : s.getStatus(), (a, b) -> a));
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
        QuestionStatus s = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId));
        return s == null || s.getStatus() == null ? QuestionStatusType.TODO.value : s.getStatus();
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
