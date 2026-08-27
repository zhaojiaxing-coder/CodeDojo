package com.codedojo.service.judge;

import com.codedojo.judge.kafka.JudgeConstants;
import com.codedojo.model.dto.judge.RunResult;
import com.codedojo.model.dto.judge.SubmissionVO;

import java.util.List;

public interface SubmissionService {

    RunResult run(String slug, String code, String input, String language, String mode);

    RunResult runOfficial(String slug, String code, String language);

    Long submit(String slug, String code, Long userId, String language);

    SubmissionVO getSubmission(Long id, Long userId);

    List<SubmissionVO> listSubmissions(String slug, Long userId);

    List<SubmissionVO> listAllSubmissions(Long userId);

    static String statusOf(String verdict) {
        if (JudgeConstants.STATUS_QUEUED.equals(verdict)) {
            return JudgeConstants.STATUS_QUEUED;
        }
        if (JudgeConstants.STATUS_RUNNING.equals(verdict)) {
            return JudgeConstants.STATUS_RUNNING;
        }
        return "done";
    }
}
