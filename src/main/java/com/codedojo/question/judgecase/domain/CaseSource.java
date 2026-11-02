package com.codedojo.question.judgecase.domain;

/** 用例来源的规范取值（此前散落在 JudgeCaseService 与 ConsensusAuditor 两处）。 */
public final class CaseSource {

    public static final String OFFICIAL = "official";
    public static final String AI = "ai";
    public static final String MANUAL = "manual";

    private CaseSource() {
    }
}
