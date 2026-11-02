package com.codedojo.question.support;

public final class QuestionCacheNames {

    public static final String PAGE = "questionPage";
    /** V2：缓存值中的示例类型改成 QuestionExampleVO，避免读取旧类型名时反序列化失败。 */
    public static final String DETAIL = "questionDetailV2";
    public static final String TAGS = "questionTags";

    private QuestionCacheNames() {
    }
}
