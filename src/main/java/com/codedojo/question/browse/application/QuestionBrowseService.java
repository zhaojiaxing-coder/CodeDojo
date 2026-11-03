package com.codedojo.question.browse.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.browse.model.QuestionDetailSnapshot;
import com.codedojo.question.browse.model.QuestionPageSnapshot;
import com.codedojo.question.browse.model.dto.QuestionDetailVO;
import com.codedojo.question.browse.model.dto.QuestionSummaryVO;
import com.codedojo.question.browse.model.dto.QuestionNeighborsVO;
import com.codedojo.question.browse.model.dto.QuestionQueryRequest;
import com.codedojo.question.browse.model.dto.TagVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.Tag;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.TagMapper;
import com.codedojo.question.support.QuestionLookupService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** 题目浏览用例：分页、详情、随机题、相邻题与标签。 */
@Service
public class QuestionBrowseService {

    private final QuestionLookupService questionLookupService;
    private final QuestionBrowseCache questionBrowseCache;
    private final QuestionSummaryAssembler questionSummaryAssembler;
    private final QuestionMapper questionMapper;
    private final TagMapper tagMapper;

    public QuestionBrowseService(QuestionLookupService questionLookupService,
                                 QuestionBrowseCache questionBrowseCache,
                                 QuestionSummaryAssembler questionSummaryAssembler,
                                 QuestionMapper questionMapper, TagMapper tagMapper) {
        this.questionLookupService = questionLookupService;
        this.questionBrowseCache = questionBrowseCache;
        this.questionSummaryAssembler = questionSummaryAssembler;
        this.questionMapper = questionMapper;
        this.tagMapper = tagMapper;
    }

    public PageResult<QuestionSummaryVO> page(QuestionQueryRequest query, Long userId) {
        if (hasDynamicFilter(query)) {
            return pageFiltered(query, userId);
        }
        QuestionQueryRequest normalized = questionBrowseCache.normalized(query);
        QuestionPageSnapshot cached = questionBrowseCache.page(normalized);
        return new PageResult<>(
                questionSummaryAssembler.toSummaries(cached.summaries(), userId),
                cached.total(),
                cached.page(),
                cached.size());
    }

    public QuestionDetailVO detail(String slug, Long userId) {
        Question question = questionLookupService.requireQuestion(slug);
        QuestionDetailSnapshot cached = questionBrowseCache.detail(question.getId());
        if (cached == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND);
        }
        QuestionDetailVO detail = toDetail(cached);
        detail.setStatus(questionSummaryAssembler.statusOf(question.getId(), userId));
        detail.setFavorite(questionSummaryAssembler.isFavorite(question.getId(), userId));
        return detail;
    }

    public QuestionNeighborsVO neighbors(String slug, Long userId) {
        Question current = questionLookupService.requireQuestion(slug);
        Question previous = questionBrowseCache.adjacent(current, false);
        Question next = questionBrowseCache.adjacent(current, true);
        return new QuestionNeighborsVO(
                previous == null ? null : questionSummaryAssembler.enrich(List.of(previous), userId).get(0),
                next == null ? null : questionSummaryAssembler.enrich(List.of(next), userId).get(0));
    }

    public TagVO[] listTags() {
        return questionBrowseCache.tags();
    }

    public QuestionDetailVO random(Integer difficulty, String tag, String status, Long userId) {
        QueryWrapper<Question> queryWrapper = new QueryWrapper<>();
        if (difficulty != null) {
            queryWrapper.eq("difficulty", difficulty);
        }
        if (!applyTag(queryWrapper, tag)) {
            return null;
        }
        if (status != null && !status.isBlank()) {
            applyStatusFilter(queryWrapper, status.trim(), userId);
        }
        long candidateCount = questionMapper.selectCount(queryWrapper);
        if (candidateCount == 0) {
            return null;
        }
        long offset = ThreadLocalRandom.current().nextLong(candidateCount);
        queryWrapper.last("LIMIT 1 OFFSET " + offset);
        Question question = questionMapper.selectOne(queryWrapper);
        return question == null ? null : detail(question.getSlug(), userId);
    }

    private PageResult<QuestionSummaryVO> pageFiltered(QuestionQueryRequest query, Long userId) {
        int pageNumber = questionBrowseCache.pageNumber(query);
        int pageSize = questionBrowseCache.pageSize(query);
        QueryWrapper<Question> queryWrapper = baseQuery(query);
        if (queryWrapper == null) {
            return new PageResult<>(List.of(), 0, pageNumber, pageSize);
        }
        if (hasStatusFilter(query)) {
            applyStatusFilter(queryWrapper, query.getStatus().trim(), userId);
        }
        QuestionBrowseCache.applySort(queryWrapper, query.getSort(), query.getOrder());
        Page<Question> result = questionMapper.selectPage(new Page<>(pageNumber, pageSize), queryWrapper);
        return new PageResult<>(
                questionSummaryAssembler.enrich(result.getRecords(), userId),
                result.getTotal(),
                result.getCurrent(),
                result.getSize());
    }

    private QueryWrapper<Question> baseQuery(QuestionQueryRequest query) {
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
                return null;
            }
            queryWrapper.exists("SELECT 1 FROM question_tag qt"
                            + " WHERE qt.question_id = question.id AND qt.tag_id = {0}",
                    tag.getId());
        }
        return queryWrapper;
    }

    private boolean applyTag(QueryWrapper<Question> queryWrapper, String tag) {
        if (tag == null || tag.isBlank()) {
            return true;
        }
        Tag matchedTag = tagMapper.selectOne(new QueryWrapper<Tag>().eq("slug", tag.trim()));
        if (matchedTag == null) {
            return false;
        }
        queryWrapper.inSql("id",
                "SELECT question_id FROM question_tag WHERE tag_id = " + matchedTag.getId());
        return true;
    }

    private boolean hasDynamicFilter(QuestionQueryRequest query) {
        return query.getDifficulty() != null
                || (query.getTag() != null && !query.getTag().isBlank())
                || (query.getSearch() != null && !query.getSearch().isBlank())
                || (query.getStatus() != null && !query.getStatus().isBlank());
    }

    private boolean hasStatusFilter(QuestionQueryRequest query) {
        return query.getStatus() != null && !query.getStatus().isBlank();
    }

    private void applyStatusFilter(QueryWrapper<Question> queryWrapper, String status, Long userId) {
        if (QuestionStatus.TODO.value.equals(status)) {
            queryWrapper.notExists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
                            + " AND qs.question_id = question.id AND qs.status IN ('tried','solved')",
                    userId);
        } else if (QuestionStatus.TRIED.value.equals(status)
                || QuestionStatus.SOLVED.value.equals(status)) {
            queryWrapper.exists("SELECT 1 FROM question_status qs WHERE qs.user_id = {0}"
                            + " AND qs.question_id = question.id AND qs.status = {1}",
                    userId, status);
        } else {
            throw new BizException(ErrorCode.INVALID_PARAM, "无效的题目状态: " + status);
        }
    }

    private QuestionDetailVO toDetail(QuestionDetailSnapshot snapshot) {
        QuestionDetailVO detail = new QuestionDetailVO();
        detail.setId(snapshot.id());
        detail.setFrontendId(snapshot.frontendId());
        detail.setSlug(snapshot.slug());
        detail.setTitle(snapshot.title());
        detail.setContentHtml(snapshot.contentHtml());
        detail.setDifficulty(snapshot.difficulty());
        detail.setFrequency(snapshot.frequency());
        detail.setInputFormat(snapshot.inputFormat());
        detail.setOutputFormat(snapshot.outputFormat());
        detail.setMainTemplate(snapshot.mainTemplate());
        detail.setConvertStatus(snapshot.convertStatus());
        detail.setTags(snapshot.tags());
        detail.setExamples(snapshot.examples());
        return detail;
    }
}
