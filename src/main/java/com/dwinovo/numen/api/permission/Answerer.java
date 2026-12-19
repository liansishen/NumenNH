package com.dwinovo.numen.api.permission;

@FunctionalInterface
public interface Answerer {

    Answer answer(Action action, Facts facts);
}
