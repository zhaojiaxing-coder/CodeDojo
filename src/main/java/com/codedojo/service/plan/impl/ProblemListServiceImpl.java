package com.codedojo.service.plan.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.mapper.ProblemListItemMapper;
import com.codedojo.mapper.ProblemListMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.model.dto.plan.ProblemListItemVO;
import com.codedojo.model.dto.plan.ProblemListRequest;
import com.codedojo.model.dto.plan.ProblemListVO;
import com.codedojo.model.entity.plan.ProblemList;
import com.codedojo.model.entity.plan.ProblemListItem;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.enums.QuestionStatusType;
import com.codedojo.security.SecurityUtil;
import com.codedojo.service.plan.ProblemListService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ProblemListServiceImpl implements ProblemListService {

    private final ProblemListMapper problemListMapper;
    private final ProblemListItemMapper problemListItemMapper;
    private final QuestionMapper questionMapper;
    private final QuestionStatusMapper questionStatusMapper;

    public ProblemListServiceImpl(ProblemListMapper problemListMapper, ProblemListItemMapper problemListItemMapper,
                                  QuestionMapper questionMapper, QuestionStatusMapper questionStatusMapper) {
        this.problemListMapper = problemListMapper;
        this.problemListItemMapper = problemListItemMapper;
        this.questionMapper = questionMapper;
        this.questionStatusMapper = questionStatusMapper;
    }

    @Override
    public ProblemListVO create(Long userId, ProblemListRequest req) {
        ProblemList l = new ProblemList();
        l.setUserId(userId);
        l.setName(req.getName());
        l.setDescription(req.getDescription());
        l.setTargetDays(req.getTargetDays());
        problemListMapper.insert(l);
        return toVO(l, userId);
    }

    @Override
    public List<ProblemListVO> myLists(Long userId) {
        List<ProblemList> lists = problemListMapper.selectList(
                new QueryWrapper<ProblemList>().eq("user_id", userId).orderByDesc("id"));
        List<ProblemListVO> vos = new ArrayList<>();
        for (ProblemList l : lists) {
            vos.add(toVO(l, userId));
        }
        return vos;
    }

    @Override
    public List<ProblemListItemVO> items(Long listId, Long userId) {
        requireOwnedList(listId, userId);
        List<ProblemListItem> items = problemListItemMapper.selectList(
                new QueryWrapper<ProblemListItem>().eq("list_id", listId).orderByAsc("id"));
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> qids = items.stream().map(ProblemListItem::getQuestionId).toList();
        List<Question> qs = questionMapper.selectList(new QueryWrapper<Question>().in("id", qids));
        Map<Long, Question> qMap = qs.stream().collect(Collectors.toMap(Question::getId, q -> q));
        Map<Long, String> statusMap = statusByQuestion(qids, userId);

        List<ProblemListItemVO> vos = new ArrayList<>();
        for (ProblemListItem it : items) {
            Question q = qMap.get(it.getQuestionId());
            if (q == null) {
                continue;
            }
            ProblemListItemVO vo = new ProblemListItemVO();
            vo.setQuestionId(q.getId());
            vo.setSlug(q.getSlug());
            vo.setTitle(q.getTitle());
            vo.setDifficulty(q.getDifficulty());
            vo.setStatus(statusMap.getOrDefault(q.getId(), QuestionStatusType.TODO.value));
            vos.add(vo);
        }
        return vos;
    }

    @Override
    public void addItem(Long listId, Long userId, Long questionId) {
        requireOwnedList(listId, userId);
        if (questionMapper.selectById(questionId) == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        long exists = problemListItemMapper.selectCount(new QueryWrapper<ProblemListItem>()
                .eq("list_id", listId).eq("question_id", questionId));
        if (exists == 0) {
            ProblemListItem it = new ProblemListItem();
            it.setListId(listId);
            it.setQuestionId(questionId);
            problemListItemMapper.insert(it);
        }
    }

    @Override
    public void removeItem(Long listId, Long userId, Long questionId) {
        requireOwnedList(listId, userId);
        problemListItemMapper.delete(new QueryWrapper<ProblemListItem>()
                .eq("list_id", listId).eq("question_id", questionId));
    }

    @Override
    public void deleteList(Long listId, Long userId) {
        requireOwnedList(listId, userId);
        problemListItemMapper.delete(new QueryWrapper<ProblemListItem>().eq("list_id", listId));
        problemListMapper.deleteById(listId);
    }

    private ProblemList requireOwnedList(Long listId, Long userId) {
        ProblemList l = problemListMapper.selectById(listId);
        if (l == null) {
            throw new BizException(ErrorCode.LIST_NOT_FOUND, "题单不存在");
        }
        // 走到 SecurityUtil 而不是就地比较：就地比较的历史写法把 user_id IS NULL 当成了
        // 「无主所以谁都能改」（现在列是 NOT NULL 撞不到，但这个模式不能留在代码里）。
        SecurityUtil.requireOwner(userId, l.getUserId(), ErrorCode.LIST_NOT_FOUND, "题单不存在");
        return l;
    }

    private ProblemListVO toVO(ProblemList l, Long userId) {
        ProblemListVO vo = new ProblemListVO();
        vo.setId(l.getId());
        vo.setName(l.getName());
        vo.setDescription(l.getDescription());
        vo.setTargetDays(l.getTargetDays());
        vo.setCreatedAt(l.getCreatedAt());

        List<ProblemListItem> items = problemListItemMapper.selectList(
                new QueryWrapper<ProblemListItem>().eq("list_id", l.getId()));
        vo.setTotal(items.size());
        long solved = 0;
        if (!items.isEmpty()) {
            List<Long> qids = items.stream().map(ProblemListItem::getQuestionId).toList();
            solved = questionStatusMapper.selectCount(new QueryWrapper<QuestionStatus>()
                    .eq("user_id", userId).in("question_id", qids)
                    .eq("status", QuestionStatusType.SOLVED.value));
        }
        vo.setSolved(solved);
        vo.setDonePct(items.isEmpty() ? 0 : (int) (solved * 100 / items.size()));

        if (l.getCreatedAt() != null) {
            long elapsed = ChronoUnit.DAYS.between(l.getCreatedAt().toLocalDate(), LocalDate.now());
            vo.setDaysElapsed(elapsed);
            if (l.getTargetDays() != null) {
                vo.setDaysRemaining(l.getTargetDays() - elapsed);
            }
        }
        return vo;
    }

    private Map<Long, String> statusByQuestion(List<Long> questionIds, Long userId) {
        if (userId == null || questionIds.isEmpty()) {
            return Map.of();
        }
        List<QuestionStatus> statuses = questionStatusMapper.selectList(
                new QueryWrapper<QuestionStatus>().eq("user_id", userId).in("question_id", questionIds));
        return statuses.stream().collect(Collectors.toMap(
                QuestionStatus::getQuestionId,
                s -> s.getStatus() == null ? QuestionStatusType.TODO.value : s.getStatus(),
                (a, b) -> a));
    }
}
