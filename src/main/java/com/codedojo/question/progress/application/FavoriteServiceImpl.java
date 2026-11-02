package com.codedojo.question.progress.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.progress.model.dto.FavoriteVO;
import com.codedojo.question.browse.model.dto.QuestionListItemVO;
import com.codedojo.question.model.entity.Favorite;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.browse.application.QuestionListAssembler;
import com.codedojo.security.SecurityUtil;
import com.codedojo.question.progress.application.FavoriteService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FavoriteServiceImpl implements FavoriteService {

    private final FavoriteMapper favoriteMapper;
    private final QuestionMapper questionMapper;
    private final QuestionListAssembler questionListAssembler;

    public FavoriteServiceImpl(FavoriteMapper favoriteMapper, QuestionMapper questionMapper,
                               QuestionListAssembler questionListAssembler) {
        this.favoriteMapper = favoriteMapper;
        this.questionMapper = questionMapper;
        this.questionListAssembler = questionListAssembler;
    }

    @Override
    public boolean toggle(Long questionId, Long userId) {
        SecurityUtil.requireLogin(userId);
        if (questionMapper.selectById(questionId) == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND);
        }
        Favorite existing = favoriteMapper.selectOne(new QueryWrapper<Favorite>()
                .eq("user_id", userId).eq("question_id", questionId));
        if (existing != null) {
            favoriteMapper.delete(new QueryWrapper<Favorite>()
                    .eq("user_id", userId).eq("question_id", questionId));
            return false;
        }
        Favorite favorite = new Favorite();
        favorite.setUserId(userId);
        favorite.setQuestionId(questionId);
        try {
            favoriteMapper.insert(favorite);
        } catch (DuplicateKeyException ignored) {
            // 并发首次收藏由主键决定赢家；当前请求的语义仍是“已收藏”。
        }
        return true;
    }

    @Override
    public List<FavoriteVO> list(Long userId) {
        // 未登录回 401，而不是一份空列表：空列表与「你真的没有收藏」在前端长得一样，
        // 登录过期时会安静地显示成「收藏是空的」，用户不会知道该重新登录。
        SecurityUtil.requireLogin(userId);
        // 顺序由收藏时间决定（favorite.created_at desc），不是题目顺序
        List<Favorite> favorites = favoriteMapper.selectList(
                new QueryWrapper<Favorite>().eq("user_id", userId).orderByDesc("created_at"));
        if (favorites.isEmpty()) {
            return List.of();
        }
        // 一次把题目取回来：原来这里是每行一次 selectById（N+1）
        Map<Long, Question> byId = questionMapper.selectList(new QueryWrapper<Question>()
                        .in("id", favorites.stream().map(Favorite::getQuestionId).distinct().toList()))
                .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        // 状态与标签交给题库列表那份投影：收藏页的列集和题库页是同一套，
        // 各拼一份的下场是同一道题在题库页「尝试过」、在收藏页「未做」
        Map<Long, QuestionListItemVO> items = questionListAssembler.enrich(
                        favorites.stream().map(favorite -> byId.get(favorite.getQuestionId()))
                                .filter(Objects::nonNull).toList(), userId)
                .stream().collect(Collectors.toMap(QuestionListItemVO::getId, Function.identity()));

        List<FavoriteVO> favoriteVOs = new ArrayList<>();
        for (Favorite favorite : favorites) {
            QuestionListItemVO item = items.get(favorite.getQuestionId());
            if (item == null) {
                continue; // 题目已下架：投影里没有，跳过（不能塞个只有 id 的假行）
            }
            FavoriteVO favoriteVO = new FavoriteVO();
            favoriteVO.setId(item.getId());
            favoriteVO.setQuestionId(item.getId());
            favoriteVO.setFrontendId(item.getFrontendId());
            favoriteVO.setSlug(item.getSlug());
            favoriteVO.setTitle(item.getTitle());
            favoriteVO.setDifficulty(item.getDifficulty());
            favoriteVO.setFrequency(item.getFrequency());
            favoriteVO.setStatus(item.getStatus());
            favoriteVO.setTags(item.getTags());
            favoriteVO.setFavorite(true);
            favoriteVO.setCreatedAt(favorite.getCreatedAt());
            favoriteVOs.add(favoriteVO);
        }
        return favoriteVOs;
    }
}
