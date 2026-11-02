package com.codedojo.question.model.enums;

public enum QuestionStatusType {
    TODO("todo"),
    TRIED("tried"),
    SOLVED("solved");

    public final String value;

    QuestionStatusType(String value) {
        this.value = value;
    }
}
