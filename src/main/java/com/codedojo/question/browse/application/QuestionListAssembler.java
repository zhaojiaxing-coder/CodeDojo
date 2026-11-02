package com.codedojo.question.browse.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.browse.model.dto.QuestionListItemVO;
import com.codedojo.question.browse.model.QuestionListItemSnapshot;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.entity.QuestionTag;
import com.codedojo.question.model.entity.Tag;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.QuestionTagMapper;
import com.codedojo.question.persistence.TagMapper;
import com.codedojo.question.model.entity.Favorite;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 题库列表的统一投影：基础字段一次缓存，用户状态在读取时批量叠加。 */
@Component
public class QuestionListAssembler {

    private final QuestionTagMapper questionTagMapper;
    private final TagMapper tagMapper;
    private final UserQuestionProgressMapper userQuestionProgressMapper;
    private final FavoriteMapper favoriteMapper;

    public QuestionListAssembler(QuestionTagMapper questionTagMapper, TagMapper tagMapper,
                                 UserQuestionProgressMapper userQuestionProgressMapper, FavoriteMapper favoriteMapper) {
        this.questionTagMapper = questionTagMapper;
        this.tagMapper = tagMapper;
        this.userQuestionProgressMapper = userQuestionProgressMapper;
        this.favoriteMapper = favoriteMapper;
    }

    public List<QuestionListItemVO> enrich(List<Question> questions, Long userId) {
        return toListItems(baseItems(questions), userId);
    }

    public List<QuestionListItemSnapshot> baseItems(List<Question> questions) {
        if (questions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, List<String>> tagsByQuestion = tagsByQuestion(ids);
        List<QuestionListItemSnapshot> items = new ArrayList<>();
        for (Question question : questions) {
            items.add(baseItem(question, tagsByQuestion.getOrDefault(question.getId(), List.of())));
        }
        return items;
    }

    public List<QuestionListItemVO> toListItems(List<QuestionListItemSnapshot> snapshots, Long userId) {
        List<QuestionListItemVO> items = snapshots.stream()
                .map(this::toListItem)
                .toList();
        if (items.isEmpty()) {
            return items;
        }
        List<Long> ids = items.stream().map(QuestionListItemVO::getId).toList();
        Map<Long, String> statusByQuestion = statusByQuestion(ids, userId);
        Set<Long> favorites = favoriteIds(ids, userId);
        for (QuestionListItemVO item : items) {
            item.setStatus(statusByQuestion.getOrDefault(item.getId(), QuestionStatus.TODO.value));
            item.setFavorite(favorites.contains(item.getId()));
        }
        return items;
    }

    public String statusOf(Long questionId, Long userId) {
        if (userId == null) {
            return QuestionStatus.TODO.value;
        }
        UserQuestionProgress userQuestionProgress = userQuestionProgressMapper.selectOne(new QueryWrapper<UserQuestionProgress>()
                .eq("user_id", userId).eq("question_id", questionId));
        return userQuestionProgress == null || userQuestionProgress.getStatus() == null
                ? QuestionStatus.TODO.value
                : userQuestionProgress.getStatus();
    }

    public boolean isFavorite(Long questionId, Long userId) {
        if (userId == null) {
            return false;
        }
        return favoriteMapper.selectCount(new QueryWrapper<Favorite>()
                .eq("user_id", userId).eq("question_id", questionId)) > 0;
    }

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

    private QuestionListItemSnapshot baseItem(Question question, List<String> tags) {
        return new QuestionListItemSnapshot(
                question.getId(),
                question.getFrontendId(),
                question.getSlug(),
                question.getTitle(),
                question.getDifficulty(),
                question.getFrequency(),
                question.getConvertStatus(),
                tags);
    }

    private QuestionListItemVO toListItem(QuestionListItemSnapshot snapshot) {
        QuestionListItemVO item = new QuestionListItemVO();
        item.setId(snapshot.id());
        item.setFrontendId(snapshot.frontendId());
        item.setSlug(snapshot.slug());
        item.setTitle(snapshot.title());
        item.setDifficulty(snapshot.difficulty());
        item.setFrequency(snapshot.frequency());
        item.setConvertStatus(snapshot.convertStatus());
        item.setTags(snapshot.tags());
        return item;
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
                result.computeIfAbsent(link.getQuestionId(), ignored -> new ArrayList<>()).add(tag.getName());
            }
        }
        return result;
    }

    private Map<Long, String> statusByQuestion(List<Long> questionIds, Long userId) {
        if (userId == null) {
            return Map.of();
        }
        List<UserQuestionProgress> statuses = userQuestionProgressMapper.selectList(
                new QueryWrapper<UserQuestionProgress>().eq("user_id", userId).in("question_id", questionIds));
        return statuses.stream().collect(Collectors.toMap(
                UserQuestionProgress::getQuestionId,
                userQuestionProgress -> userQuestionProgress.getStatus() == null
                        ? QuestionStatus.TODO.value
                        : userQuestionProgress.getStatus(),
                (first, ignored) -> first));
    }

    private Set<Long> favoriteIds(List<Long> questionIds, Long userId) {
        if (userId == null) {
            return Set.of();
        }
        List<Favorite> favorites = favoriteMapper.selectList(
                new QueryWrapper<Favorite>().eq("user_id", userId).in("question_id", questionIds));
        return favorites.stream().map(Favorite::getQuestionId)
                .collect(Collectors.toCollection(HashSet::new));
    }
}
