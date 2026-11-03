package com.codedojo.question.progress.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.mapper.QuestionCollectionItemMapper;
import com.codedojo.question.mapper.QuestionCollectionMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.UserQuestionProgressMapper;
import com.codedojo.question.progress.model.dto.QuestionCollectionItemVO;
import com.codedojo.question.progress.model.dto.QuestionCollectionRequest;
import com.codedojo.question.progress.model.dto.QuestionCollectionVO;
import com.codedojo.question.progress.model.entity.QuestionCollection;
import com.codedojo.question.progress.model.entity.QuestionCollectionItem;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.security.SecurityUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionCollectionServiceImpl implements QuestionCollectionService {

    private final QuestionCollectionMapper questionCollectionMapper;
    private final QuestionCollectionItemMapper questionCollectionItemMapper;
    private final QuestionMapper questionMapper;
    private final UserQuestionProgressMapper userQuestionProgressMapper;
    private final Clock clock;

    public QuestionCollectionServiceImpl(
            QuestionCollectionMapper questionCollectionMapper,
            QuestionCollectionItemMapper questionCollectionItemMapper,
            QuestionMapper questionMapper,
            UserQuestionProgressMapper userQuestionProgressMapper,
            Clock clock) {
        this.questionCollectionMapper = questionCollectionMapper;
        this.questionCollectionItemMapper = questionCollectionItemMapper;
        this.questionMapper = questionMapper;
        this.userQuestionProgressMapper = userQuestionProgressMapper;
        this.clock = clock;
    }

    @Override
    public QuestionCollectionVO create(Long userId, QuestionCollectionRequest request) {
        SecurityUtil.requireLogin(userId);
        QuestionCollection collection = new QuestionCollection();
        collection.setUserId(userId);
        collection.setName(request.getName());
        collection.setDescription(request.getDescription());
        collection.setTargetDays(request.getTargetDays());
        questionCollectionMapper.insert(collection);
        return toVO(collection, 0, 0);
    }

    @Override
    public List<QuestionCollectionVO> listMine(Long userId) {
        SecurityUtil.requireLogin(userId);
        List<QuestionCollection> collections = questionCollectionMapper.selectList(
                new QueryWrapper<QuestionCollection>().eq("user_id", userId).orderByDesc("id"));
        if (collections.isEmpty()) {
            return List.of();
        }
        List<Long> collectionIds = collections.stream().map(QuestionCollection::getId).toList();
        Map<Long, List<QuestionCollectionItem>> itemsByCollection = questionCollectionItemMapper.selectList(
                        new QueryWrapper<QuestionCollectionItem>().in("list_id", collectionIds))
                .stream()
                .collect(Collectors.groupingBy(QuestionCollectionItem::getCollectionId));
        List<Long> questionIds = itemsByCollection.values().stream()
                .flatMap(List::stream)
                .map(QuestionCollectionItem::getQuestionId)
                .distinct()
                .toList();
        Set<Long> solvedQuestionIds = questionIds.isEmpty()
                ? Set.of()
                : userQuestionProgressMapper.selectList(new QueryWrapper<UserQuestionProgress>()
                                .eq("user_id", userId)
                                .in("question_id", questionIds)
                                .eq("status", QuestionStatus.SOLVED.value))
                        .stream()
                        .map(UserQuestionProgress::getQuestionId)
                        .collect(Collectors.toSet());
        List<QuestionCollectionVO> collectionVOs = new ArrayList<>();
        for (QuestionCollection collection : collections) {
            List<QuestionCollectionItem> items = itemsByCollection.getOrDefault(collection.getId(), List.of());
            long solved = items.stream()
                    .filter(item -> solvedQuestionIds.contains(item.getQuestionId()))
                    .count();
            collectionVOs.add(toVO(collection, items.size(), solved));
        }
        return collectionVOs;
    }

    @Override
    public List<QuestionCollectionItemVO> listItems(Long collectionId, Long userId) {
        requireOwnedCollection(collectionId, userId);
        List<QuestionCollectionItem> items = questionCollectionItemMapper.selectList(
                new QueryWrapper<QuestionCollectionItem>().eq("list_id", collectionId).orderByAsc("id"));
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> questionIds = items.stream().map(QuestionCollectionItem::getQuestionId).toList();
        List<Question> questions = questionMapper.selectList(
                new QueryWrapper<Question>().in("id", questionIds));
        Map<Long, Question> questionById = questions.stream().collect(Collectors.toMap(Question::getId, question -> question));
        Map<Long, String> statusMap = statusByQuestion(questionIds, userId);

        List<QuestionCollectionItemVO> itemVOs = new ArrayList<>();
        for (QuestionCollectionItem listItem : items) {
            Question question = questionById.get(listItem.getQuestionId());
            if (question == null) {
                continue;
            }
            QuestionCollectionItemVO itemVO = new QuestionCollectionItemVO();
            itemVO.setQuestionId(question.getId());
            itemVO.setSlug(question.getSlug());
            itemVO.setTitle(question.getTitle());
            itemVO.setDifficulty(question.getDifficulty());
            itemVO.setStatus(statusMap.getOrDefault(question.getId(), QuestionStatus.TODO.value));
            itemVOs.add(itemVO);
        }
        return itemVOs;
    }

    @Override
    public void addItem(Long collectionId, Long userId, Long questionId) {
        requireOwnedCollection(collectionId, userId);
        if (questionMapper.selectById(questionId) == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND);
        }
        long exists = questionCollectionItemMapper.selectCount(new QueryWrapper<QuestionCollectionItem>()
                .eq("list_id", collectionId).eq("question_id", questionId));
        if (exists == 0) {
            QuestionCollectionItem collectionItem = new QuestionCollectionItem();
            collectionItem.setCollectionId(collectionId);
            collectionItem.setQuestionId(questionId);
            try {
                questionCollectionItemMapper.insert(collectionItem);
            } catch (DuplicateKeyException ignored) {
                // 同一道题重复加入是幂等操作；唯一键负责并发下的最终判定。
            }
        }
    }

    @Override
    public void removeItem(Long collectionId, Long userId, Long questionId) {
        requireOwnedCollection(collectionId, userId);
        questionCollectionItemMapper.delete(new QueryWrapper<QuestionCollectionItem>()
                .eq("list_id", collectionId).eq("question_id", questionId));
    }

    @Override
    @Transactional
    public void deleteCollection(Long collectionId, Long userId) {
        requireOwnedCollection(collectionId, userId);
        questionCollectionItemMapper.delete(
                new QueryWrapper<QuestionCollectionItem>().eq("list_id", collectionId));
        questionCollectionMapper.deleteById(collectionId);
    }

    private QuestionCollection requireOwnedCollection(Long collectionId, Long userId) {
        QuestionCollection collection = questionCollectionMapper.selectById(collectionId);
        if (collection == null) {
            throw new BizException(ErrorCode.QUESTION_COLLECTION_NOT_FOUND);
        }
        // 走到 SecurityUtil 而不是就地比较：就地比较的历史写法把 user_id IS NULL 当成了
        // 「无主所以谁都能改」（现在列是 NOT NULL 撞不到，但这个模式不能留在代码里）。
        SecurityUtil.requireOwner(userId, collection.getUserId(), ErrorCode.QUESTION_COLLECTION_NOT_FOUND);
        return collection;
    }

    private QuestionCollectionVO toVO(QuestionCollection collection, long total, long solved) {
        QuestionCollectionVO collectionVO = new QuestionCollectionVO();
        collectionVO.setId(collection.getId());
        collectionVO.setName(collection.getName());
        collectionVO.setDescription(collection.getDescription());
        collectionVO.setTargetDays(collection.getTargetDays());
        collectionVO.setCreatedAt(collection.getCreatedAt());

        collectionVO.setTotal((int) total);
        collectionVO.setSolved(solved);
        collectionVO.setDonePct(total == 0 ? 0 : (int) (solved * 100 / total));

        if (collection.getCreatedAt() != null) {
            long elapsed = ChronoUnit.DAYS.between(
                    collection.getCreatedAt().toLocalDate(), LocalDate.now(clock));
            collectionVO.setDaysElapsed(elapsed);
            if (collection.getTargetDays() != null) {
                collectionVO.setDaysRemaining(collection.getTargetDays() - elapsed);
            }
        }
        return collectionVO;
    }

    private Map<Long, String> statusByQuestion(List<Long> questionIds, Long userId) {
        if (userId == null || questionIds.isEmpty()) {
            return Map.of();
        }
        List<UserQuestionProgress> statuses = userQuestionProgressMapper.selectList(
                new QueryWrapper<UserQuestionProgress>().eq("user_id", userId).in("question_id", questionIds));
        return statuses.stream().collect(Collectors.toMap(
                UserQuestionProgress::getQuestionId,
                userQuestionProgress -> userQuestionProgress.getStatus() == null ? QuestionStatus.TODO.value : userQuestionProgress.getStatus(),
                (a, b) -> a));
    }
}
