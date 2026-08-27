package com.codedojo.service.question;

import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.JudgeCaseRequest;
import com.codedojo.model.dto.question.JudgeCaseVO;

import java.util.List;

public interface JudgeCaseService {

    String SOURCE_MANUAL = "manual";
    String CONFIDENCE_SINGLE = "single";

    List<JudgeCaseVO> list(String slug);

    JudgeCaseVO add(String slug, JudgeCaseRequest req);

    ReAuditResult reAudit(String slug);
}
