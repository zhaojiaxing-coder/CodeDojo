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

    private final QuestionCollectionMapper problemListMapper;
    private final QuestionCollectionItemMapper problemListItemMapper;
    private final QuestionMapper questionMapper;
    private final UserQuestionProgressMapper userQuestionProgressMapper;
    private final Clock clock;

    public QuestionCollectionServiceImpl(QuestionCollectionMapper problemListMapper, QuestionCollectionItemMapper problemListItemMapper,
                                  QuestionMapper questionMapper, UserQuestionProgressMapper userQuestionProgressMapper,
                                  Clock clock) {
        this.problemListMapper = problemListMapper;
        this.problemListItemMapper = problemListItemMapper;
        this.questionMapper = questionMapper;
        this.userQuestionProgressMapper = userQuestionProgressMapper;
        this.clock = clock;
    }

    @Override
    public QuestionCollectionVO create(Long userId, QuestionCollectionRequest request) {
        SecurityUtil.requireLogin(userId);
        QuestionCollection problemList = new QuestionCollection();
        problemList.setUserId(userId);
        problemList.setName(request.getName());
        problemList.setDescription(request.getDescription());
        problemList.setTargetDays(request.getTargetDays());
        problemListMapper.insert(problemList);
        return toVO(problemList, 0, 0);
    }

    @Override
    public List<QuestionCollectionVO> myLists(Long userId) {
        SecurityUtil.requireLogin(userId);
        List<QuestionCollection> lists = problemListMapper.selectList(
                new QueryWrapper<QuestionCollection>().eq("user_id", userId).orderByDesc("id"));
        if (lists.isEmpty()) {
            return List.of();
        }
        List<Long> listIds = lists.stream().map(QuestionCollection::getId).toList();
        Map<Long, List<QuestionCollectionItem>> itemsByList = problemListItemMapper.selectList(
                        new QueryWrapper<QuestionCollectionItem>().in("list_id", listIds))
                .stream()
                .collect(Collectors.groupingBy(QuestionCollectionItem::getListId));
        List<Long> questionIds = itemsByList.values().stream()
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
        List<QuestionCollectionVO> problemListVOs = new ArrayList<>();
        for (QuestionCollection problemList : lists) {
            List<QuestionCollectionItem> items = itemsByList.getOrDefault(problemList.getId(), List.of());
            long solved = items.stream()
                    .filter(item -> solvedQuestionIds.contains(item.getQuestionId()))
                    .count();
            problemListVOs.add(toVO(problemList, items.size(), solved));
        }
        return problemListVOs;
    }

    @Override
    public List<QuestionCollectionItemVO> items(Long listId, Long userId) {
        requireOwnedList(listId, userId);
        List<QuestionCollectionItem> items = problemListItemMapper.selectList(
                new QueryWrapper<QuestionCollectionItem>().eq("list_id", listId).orderByAsc("id"));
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
    public void addItem(Long listId, Long userId, Long questionId) {
        requireOwnedList(listId, userId);
        if (questionMapper.selectById(questionId) == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND);
        }
        long exists = problemListItemMapper.selectCount(new QueryWrapper<QuestionCollectionItem>()
                .eq("list_id", listId).eq("question_id", questionId));
        if (exists == 0) {
            QuestionCollectionItem listItem = new QuestionCollectionItem();
            listItem.setListId(listId);
            listItem.setQuestionId(questionId);
            try {
                problemListItemMapper.insert(listItem);
            } catch (DuplicateKeyException ignored) {
                // 同一道题重复加入是幂等操作；唯一键负责并发下的最终判定。
            }
        }
    }

    @Override
    public void removeItem(Long listId, Long userId, Long questionId) {
        requireOwnedList(listId, userId);
        problemListItemMapper.delete(new QueryWrapper<QuestionCollectionItem>()
                .eq("list_id", listId).eq("question_id", questionId));
    }

    @Override
    @Transactional
    public void deleteList(Long listId, Long userId) {
        requireOwnedList(listId, userId);
        problemListItemMapper.delete(new QueryWrapper<QuestionCollectionItem>().eq("list_id", listId));
        problemListMapper.deleteById(listId);
    }

    private QuestionCollection requireOwnedList(Long listId, Long userId) {
        QuestionCollection problemList = problemListMapper.selectById(listId);
        if (problemList == null) {
            throw new BizException(ErrorCode.LIST_NOT_FOUND);
        }
        // 走到 SecurityUtil 而不是就地比较：就地比较的历史写法把 user_id IS NULL 当成了
        // 「无主所以谁都能改」（现在列是 NOT NULL 撞不到，但这个模式不能留在代码里）。
        SecurityUtil.requireOwner(userId, problemList.getUserId(), ErrorCode.LIST_NOT_FOUND);
        return problemList;
    }

    private QuestionCollectionVO toVO(QuestionCollection problemList, long total, long solved) {
        QuestionCollectionVO problemListVO = new QuestionCollectionVO();
        problemListVO.setId(problemList.getId());
        problemListVO.setName(problemList.getName());
        problemListVO.setDescription(problemList.getDescription());
        problemListVO.setTargetDays(problemList.getTargetDays());
        problemListVO.setCreatedAt(problemList.getCreatedAt());

        problemListVO.setTotal((int) total);
        problemListVO.setSolved(solved);
        problemListVO.setDonePct(total == 0 ? 0 : (int) (solved * 100 / total));

        if (problemList.getCreatedAt() != null) {
            long elapsed = ChronoUnit.DAYS.between(
                    problemList.getCreatedAt().toLocalDate(), LocalDate.now(clock));
            problemListVO.setDaysElapsed(elapsed);
            if (problemList.getTargetDays() != null) {
                problemListVO.setDaysRemaining(problemList.getTargetDays() - elapsed);
            }
        }
        return problemListVO;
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
