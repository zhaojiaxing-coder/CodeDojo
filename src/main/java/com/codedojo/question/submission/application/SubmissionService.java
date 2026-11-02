package com.codedojo.question.submission.application;

import com.codedojo.question.submission.model.dto.RunResult;
import com.codedojo.question.submission.model.dto.SubmissionVO;

import java.util.List;

public interface SubmissionService {

    RunResult run(String slug, String code, String input, String language, String mode);

    RunResult runOfficial(String slug, String code, String language);

    Long submit(String slug, String code, Long userId, String language);

    SubmissionVO getSubmission(Long id, Long userId);

    List<SubmissionVO> listSubmissions(String slug, Long userId);

    List<SubmissionVO> listAllSubmissions(Long userId);
}
