package com.codedojo.service.plan.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.mapper.FavoriteMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.model.dto.plan.FavoriteVO;
import com.codedojo.model.entity.plan.Favorite;
import com.codedojo.model.entity.question.Question;
import com.codedojo.service.plan.FavoriteService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class FavoriteServiceImpl implements FavoriteService {

    private final FavoriteMapper favoriteMapper;
    private final QuestionMapper questionMapper;

    public FavoriteServiceImpl(FavoriteMapper favoriteMapper, QuestionMapper questionMapper) {
        this.favoriteMapper = favoriteMapper;
        this.questionMapper = questionMapper;
    }

    @Override
    @CacheEvict(cacheNames = {"questionList", "questionDetail"}, allEntries = true)
    public boolean toggle(Long questionId, Long userId) {
        if (questionMapper.selectById(questionId) == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        Favorite existing = favoriteMapper.selectOne(new QueryWrapper<Favorite>()
                .eq("user_id", userId).eq("question_id", questionId));
        if (existing != null) {
            favoriteMapper.delete(new QueryWrapper<Favorite>()
                    .eq("user_id", userId).eq("question_id", questionId));
            return false;
        }
        Favorite f = new Favorite();
        f.setUserId(userId);
        f.setQuestionId(questionId);
        favoriteMapper.insert(f);
        return true;
    }

    @Override
    public List<FavoriteVO> list(Long userId) {
        List<Favorite> favorites = favoriteMapper.selectList(
                new QueryWrapper<Favorite>().eq("user_id", userId).orderByDesc("created_at"));
        List<FavoriteVO> vos = new ArrayList<>();
        for (Favorite f : favorites) {
            Question q = questionMapper.selectById(f.getQuestionId());
            if (q == null) {
                continue;
            }
            FavoriteVO vo = new FavoriteVO();
            vo.setId(q.getId());
            vo.setQuestionId(q.getId());
            vo.setFrontendId(q.getFrontendId());
            vo.setSlug(q.getSlug());
            vo.setTitle(q.getTitle());
            vo.setDifficulty(q.getDifficulty());
            vo.setFrequency(q.getFrequency());
            vo.setStatus("todo");
            vo.setTags(List.of());
            vo.setFavorite(true);
            vo.setCreatedAt(f.getCreatedAt());
            vos.add(vo);
        }
        return vos;
    }
}
