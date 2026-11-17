package com.codedojo.question.solution.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.auth.UserDirectory;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.common.model.PageResult;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.QuestionSolutionMapper;
import com.codedojo.question.mapper.SolutionLikeMapper;
import com.codedojo.question.mapper.UserQuestionProgressMapper;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.QuestionSolution;
import com.codedojo.question.model.entity.SolutionLike;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.solution.model.dto.SolutionSaveRequest;
import com.codedojo.question.solution.model.dto.SolutionStateVO;
import com.codedojo.question.solution.model.dto.SolutionSummaryVO;
import com.codedojo.question.solution.model.dto.SolutionVO;
import com.codedojo.question.support.QuestionLookupService;
import com.codedojo.security.SecurityUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 题解：一人一题一篇，正文只对「已通过该题 / 作者本人 / 管理员」开放。
 *
 * <p>正文加锁不是为了保密，而是防止照着题解抄过题——这是 OJ 题解区的常规做法。
 * 标题、作者、点赞数仍然公开，未解锁的人知道这里有多少篇题解。</p>
 */
@Service
public class SolutionService {

    private static final int MAX_PAGE_SIZE = 50;

    private final QuestionSolutionMapper solutionMapper;
    private final SolutionLikeMapper solutionLikeMapper;
    private final QuestionMapper questionMapper;
    private final UserQuestionProgressMapper progressMapper;
    private final QuestionLookupService questionLookupService;
    private final LanguageRegistry languageRegistry;
    private final UserDirectory userDirectory;

    public SolutionService(QuestionSolutionMapper solutionMapper,
                           SolutionLikeMapper solutionLikeMapper,
                           QuestionMapper questionMapper,
                           UserQuestionProgressMapper progressMapper,
                           QuestionLookupService questionLookupService,
                           LanguageRegistry languageRegistry,
                           UserDirectory userDirectory) {
        this.solutionMapper = solutionMapper;
        this.solutionLikeMapper = solutionLikeMapper;
        this.questionMapper = questionMapper;
        this.progressMapper = progressMapper;
        this.questionLookupService = questionLookupService;
        this.languageRegistry = languageRegistry;
        this.userDirectory = userDirectory;
    }

    /** 题目下的题解列表；sort=hot 按点赞，sort=new 按时间倒序。 */
    public PageResult<SolutionSummaryVO> page(String slug, int page, int size, String sort, Long userId) {
        Question question = questionLookupService.requireQuestion(slug);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        QueryWrapper<QuestionSolution> query = new QueryWrapper<QuestionSolution>()
                .eq("question_id", question.getId());
        if ("new".equalsIgnoreCase(sort)) {
            query.orderByDesc("id");
        } else {
            query.orderByDesc("like_count").orderByDesc("id");
        }
        Page<QuestionSolution> result = solutionMapper.selectPage(new Page<>(safePage, safeSize), query);

        boolean unlocked = canReadAll(question.getId(), userId);
        List<SolutionSummaryVO> records = summaries(result.getRecords(),
                Map.of(question.getId(), question), userId, unlocked);
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 我写过的题解，按时间倒序，附带题目信息。 */
    public PageResult<SolutionSummaryVO> mine(int page, int size, Long userId) {
        SecurityUtil.requireLogin(userId);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<QuestionSolution> result = solutionMapper.selectPage(new Page<>(safePage, safeSize),
                new QueryWrapper<QuestionSolution>().eq("user_id", userId).orderByDesc("id"));

        List<Long> questionIds = result.getRecords().stream()
                .map(QuestionSolution::getQuestionId).distinct().toList();
        Map<Long, Question> questions = questionIds.isEmpty() ? Map.of()
                : questionMapper.selectBatchIds(questionIds).stream()
                        .collect(Collectors.toMap(Question::getId, question -> question));
        // 自己的题解全部可读，不必再查通过状态
        List<SolutionSummaryVO> records = summaries(result.getRecords(), questions, userId, true);
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 题解区入口状态：能否写、能否读、我写过的哪一篇。 */
    public SolutionStateVO state(String slug, Long userId) {
        SecurityUtil.requireLogin(userId);
        Question question = questionLookupService.requireQuestion(slug);
        QuestionSolution mine = solutionMapper.selectOne(new QueryWrapper<QuestionSolution>()
                .eq("question_id", question.getId()).eq("user_id", userId));
        boolean canWrite = SecurityUtil.isAdmin() || hasSolved(question.getId(), userId);
        SolutionSummaryVO mineVO = mine == null ? null
                : summaries(List.of(mine), Map.of(question.getId(), question), userId, true).get(0);
        return new SolutionStateVO(canWrite, canWrite || mine != null, question.getTitle(), mineVO);
    }

    /** 题解详情；未解锁直接拒绝，不返回空正文让人误以为「题解是空的」。 */
    public SolutionVO get(Long id, Long userId) {
        QuestionSolution solution = requireSolution(id);
        if (!canRead(solution, userId)) {
            throw new BizException(ErrorCode.SOLUTION_LOCKED);
        }
        return detail(solution, userId);
    }

    /** 发布题解：必须已通过该题（管理员除外），一题一篇。 */
    @Transactional
    public SolutionVO create(String slug, SolutionSaveRequest request, Long userId) {
        SecurityUtil.requireLogin(userId);
        Question question = questionLookupService.requireQuestion(slug);
        requireSolved(question.getId(), userId);

        Long existing = solutionMapper.selectCount(new QueryWrapper<QuestionSolution>()
                .eq("question_id", question.getId()).eq("user_id", userId));
        if (existing != null && existing > 0) {
            throw new BizException(ErrorCode.SOLUTION_EXISTS);
        }

        QuestionSolution solution = new QuestionSolution();
        solution.setQuestionId(question.getId());
        solution.setUserId(userId);
        solution.setLikeCount(0);
        applyContent(solution, request);
        try {
            solutionMapper.insert(solution);
        } catch (DuplicateKeyException e) {
            // 并发重复提交由唯一键兜底，语义仍是「已经写过」
            throw new BizException(ErrorCode.SOLUTION_EXISTS);
        }
        return get(solution.getId(), userId);
    }

    /** 编辑自己的题解；题解是公开内容，这里不隐藏它的存在，直接回 403。 */
    @Transactional
    public SolutionVO update(Long id, SolutionSaveRequest request, Long userId) {
        QuestionSolution solution = requireSolution(id);
        SecurityUtil.requireLogin(userId);
        if (!userId.equals(solution.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能编辑自己的题解");
        }
        QuestionSolution changed = new QuestionSolution();
        applyContent(changed, request);
        // 用显式 set：MyBatis-Plus 默认忽略 null，删掉代码片段时 language/code 清不掉
        solutionMapper.update(null, new UpdateWrapper<QuestionSolution>()
                .eq("id", id)
                .set("title", changed.getTitle())
                .set("content", changed.getContent())
                .set("language", changed.getLanguage())
                .set("code", changed.getCode())
                .set("updated_at", LocalDateTime.now()));
        return get(id, userId);
    }

    /** 删除题解：作者本人或管理员；点赞记录一起清掉。 */
    @Transactional
    public void delete(Long id, Long userId) {
        QuestionSolution solution = requireSolution(id);
        SecurityUtil.requireLogin(userId);
        if (!userId.equals(solution.getUserId()) && !SecurityUtil.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能删除自己的题解");
        }
        solutionMapper.deleteById(id);
        solutionLikeMapper.delete(new QueryWrapper<SolutionLike>().eq("solution_id", id));
    }

    /** 点赞开关；未解锁的人不能盲赞。 */
    @Transactional
    public boolean toggleLike(Long id, Long userId) {
        SecurityUtil.requireLogin(userId);
        QuestionSolution solution = requireSolution(id);
        if (!canRead(solution, userId)) {
            throw new BizException(ErrorCode.SOLUTION_LOCKED, "先通过这道题才能给题解点赞");
        }
        QueryWrapper<SolutionLike> key = new QueryWrapper<SolutionLike>()
                .eq("solution_id", id).eq("user_id", userId);
        Long liked = solutionLikeMapper.selectCount(key);
        if (liked != null && liked > 0) {
            if (solutionLikeMapper.delete(key) > 0) {
                solutionMapper.decrementLikeCount(id);
            }
            return false;
        }
        SolutionLike like = new SolutionLike();
        like.setSolutionId(id);
        like.setUserId(userId);
        try {
            solutionLikeMapper.insert(like);
        } catch (DuplicateKeyException e) {
            // 并发点赞：另一个请求已经写入，当前语义仍是「已赞」，不能把计数加两次
            return true;
        }
        solutionMapper.incrementLikeCount(id);
        return true;
    }

    private SolutionVO detail(QuestionSolution solution, Long userId) {
        Question question = questionMapper.selectById(solution.getQuestionId());
        Map<Long, String> authors = userDirectory.usernames(Set.of(solution.getUserId()));
        boolean liked = likedIds(List.of(solution.getId()), userId).contains(solution.getId());
        SolutionVO vo = new SolutionVO();
        fill(vo, solution, question, true, liked, authors.get(solution.getUserId()));
        vo.setContent(solution.getContent());
        vo.setCode(solution.getCode());
        return vo;
    }

    private List<SolutionSummaryVO> summaries(List<QuestionSolution> solutions,
                                              Map<Long, Question> questions,
                                              Long userId,
                                              boolean unlocked) {
        if (solutions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = solutions.stream().map(QuestionSolution::getId).toList();
        Set<Long> liked = likedIds(ids, userId);
        Map<Long, String> authors = userDirectory.usernames(
                solutions.stream().map(QuestionSolution::getUserId).collect(Collectors.toSet()));

        List<SolutionSummaryVO> records = new ArrayList<>(solutions.size());
        for (QuestionSolution solution : solutions) {
            SolutionSummaryVO vo = new SolutionSummaryVO();
            // 作者永远能看自己的正文，哪怕做题状态被重置过
            boolean readable = unlocked || (userId != null && userId.equals(solution.getUserId()));
            fill(vo, solution, questions.get(solution.getQuestionId()), readable,
                    liked.contains(solution.getId()), authors.get(solution.getUserId()));
            records.add(vo);
        }
        return records;
    }

    private void fill(SolutionSummaryVO vo, QuestionSolution solution, Question question,
                      boolean unlocked, boolean liked, String authorName) {
        vo.setId(solution.getId());
        vo.setQuestionId(solution.getQuestionId());
        if (question != null) {
            vo.setQuestionSlug(question.getSlug());
            vo.setQuestionTitle(question.getTitle());
        }
        vo.setTitle(solution.getTitle());
        vo.setLanguage(solution.getLanguage());
        vo.setLikeCount(solution.getLikeCount() == null ? 0 : solution.getLikeCount());
        vo.setLiked(liked);
        vo.setUnlocked(unlocked);
        vo.setAuthorId(solution.getUserId());
        vo.setAuthorName(authorName);
        vo.setCreatedAt(solution.getCreatedAt());
        vo.setUpdatedAt(solution.getUpdatedAt());
    }

    private Set<Long> likedIds(List<Long> solutionIds, Long userId) {
        if (userId == null || solutionIds.isEmpty()) {
            return Set.of();
        }
        return solutionLikeMapper.selectList(new QueryWrapper<SolutionLike>()
                        .eq("user_id", userId).in("solution_id", solutionIds))
                .stream().map(SolutionLike::getSolutionId).collect(Collectors.toSet());
    }

    private void applyContent(QuestionSolution solution, SolutionSaveRequest request) {
        solution.setTitle(request.getTitle().trim());
        solution.setContent(request.getContent());
        // 长度由 SolutionSaveRequest 的 @Size 统一校验，这里只做归一化
        String code = request.getCode() == null || request.getCode().isBlank() ? null : request.getCode();
        solution.setCode(code);
        if (code == null) {
            solution.setLanguage(null);
            return;
        }
        if (request.getLanguage() == null || request.getLanguage().isBlank()) {
            throw new BizException(ErrorCode.INVALID_PARAM, "带代码时请选择语言");
        }
        solution.setLanguage(languageRegistry.resolve(request.getLanguage()).name());
    }

    private QuestionSolution requireSolution(Long id) {
        QuestionSolution solution = solutionMapper.selectById(id);
        if (solution == null) {
            throw new BizException(ErrorCode.SOLUTION_NOT_FOUND);
        }
        return solution;
    }

    private boolean canRead(QuestionSolution solution, Long userId) {
        if (userId == null) {
            return false;
        }
        if (userId.equals(solution.getUserId()) || SecurityUtil.isAdmin()) {
            return true;
        }
        return hasSolved(solution.getQuestionId(), userId);
    }

    private boolean canReadAll(Long questionId, Long userId) {
        return userId != null && (SecurityUtil.isAdmin() || hasSolved(questionId, userId));
    }

    private void requireSolved(Long questionId, Long userId) {
        if (SecurityUtil.isAdmin() || hasSolved(questionId, userId)) {
            return;
        }
        throw new BizException(ErrorCode.SOLUTION_LOCKED, "先通过这道题才能写题解");
    }

    private boolean hasSolved(Long questionId, Long userId) {
        Long count = progressMapper.selectCount(new QueryWrapper<UserQuestionProgress>()
                .eq("user_id", userId)
                .eq("question_id", questionId)
                .eq("status", QuestionStatus.SOLVED.value));
        return count != null && count > 0;
    }
}
