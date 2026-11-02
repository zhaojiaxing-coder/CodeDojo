package com.codedojo.question.model.enums;

public enum QuestionStatus {
    TODO("todo"),
    TRIED("tried"),
    SOLVED("solved");

    public final String value;

    QuestionStatus(String value) {
        this.value = value;
    }
}
