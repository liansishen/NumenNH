package com.dwinovo.numen.api.describe;

import com.dwinovo.numen.api.Question;
import com.dwinovo.numen.api.Questions;

/**
 * “这是什么”对应的三类对象。
 */
public enum Subject {

    BLOCK,
    ENTITY,
    ITEM;

    public Question<? extends Describer<?>> question() {
        return switch (this) {
            case BLOCK -> Questions.BLOCK;
            case ENTITY -> Questions.ENTITY;
            case ITEM -> Questions.ITEM;
        };
    }
}
