package com.codedojo.service.judge;

import com.codedojo.judge.model.JudgeReport;

public interface JudgeService {

    JudgeReport judge(String slug, String code, String language);
}
