package com.codedojo.service.question;

import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.TestcaseRequest;
import com.codedojo.model.dto.question.TestcaseVO;

import java.util.List;

public interface TestcaseService {

    String SOURCE_MANUAL = "manual";
    String CONFIDENCE_SINGLE = "single";

    List<TestcaseVO> list(String slug);

    TestcaseVO add(String slug, TestcaseRequest req);

    ReAuditResult reAudit(String slug);
}
