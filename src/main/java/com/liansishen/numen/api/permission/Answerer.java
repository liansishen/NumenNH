package com.liansishen.numen.api.permission;

@FunctionalInterface
public interface Answerer {

    Answer answer(Action action, Facts facts);
}
