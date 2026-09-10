package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 一次判题要用到的一条用例输入。
 *
 * <p>{@code judgeCaseId} 是这条用例的身份：判题结果必须按它回挂到用例上，而不是按
 * 下标猜——下标在「管理员并发增删用例」或「提前退出」时都会错位，而且错位无从发现。
 * 没有身份的使用场景（共识自省的临时输入、单输入调试）用两参构造器。
 */
@Data
@AllArgsConstructor
public class CaseInput {
    private Long judgeCaseId;
    private String input;
    private String expected;

    public CaseInput(String input, String expected) {
        this(null, input, expected);
    }
}
