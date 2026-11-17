package com.codedojo.question.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codedojo.question.model.entity.QuestionSolution;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface QuestionSolutionMapper extends BaseMapper<QuestionSolution> {

    /** 点赞数用 SQL 自增，避免「读-改-写」丢更新。 */
    @Update("UPDATE question_solution SET like_count = like_count + 1 WHERE id = #{id}")
    int incrementLikeCount(@Param("id") Long id);

    /** 取消点赞；GREATEST 兜住历史脏数据，计数不会变成负数。 */
    @Update("UPDATE question_solution SET like_count = GREATEST(like_count - 1, 0) WHERE id = #{id}")
    int decrementLikeCount(@Param("id") Long id);
}
