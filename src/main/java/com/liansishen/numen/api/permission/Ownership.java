package com.liansishen.numen.api.permission;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.data.ModLanguageData;

public final class Ownership implements Answerer {

    public static final String NAME = "ownership";

    private static final Answer OWNERS = Answer
        .ask("belongs to the owner", McText.translatable(ModLanguageData.Keys.PERMISSION_OWNERS));

    @Override
    public Answer answer(Action action, Facts facts) {
        Whose whose = action.entity() != null ? Whose.ofEntity(action.entity(), facts)
            : action.pos() != null ? Whose.ofBlock(action.pos(), facts) : Whose.NATURE;
        return whose == Whose.OWNER ? OWNERS : Answer.ABSTAIN;
    }
}
