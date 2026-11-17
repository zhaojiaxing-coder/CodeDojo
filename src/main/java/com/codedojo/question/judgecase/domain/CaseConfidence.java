package com.codedojo.question.judgecase.domain;

/** 用例可信度的唯一取值来源；只有 official / consensus / approved 参与判题。 */
public final class CaseConfidence {

    public static final String OFFICIAL = "official";
    public static final String CONSENSUS = "consensus";
    public static final String APPROVED = "approved";
    public static final String PENDING = "pending";
    public static final String REJECTED = "rejected";
    public static final String SUSPECT = "suspect";
    public static final String SINGLE = "single";

    private CaseConfidence() {
    }
}
