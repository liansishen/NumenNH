package com.liansishen.numen.api.permission;

import java.util.Objects;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.permission.Say;

public record Answer(Say say, String reason, IChatComponent shown) {

    public static final Answer ABSTAIN = new Answer(Say.ABSTAIN, "", McText.literal(""));
    public static final Answer ALLOW = new Answer(Say.ALLOW, "", McText.literal(""));

    public Answer {
        Objects.requireNonNull(say, "say");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(shown, "shown");
    }

    public static Answer deny(String reason, IChatComponent shown) {
        return new Answer(Say.DENY, reason, shown);
    }

    public static Answer ask(String reason, IChatComponent shown) {
        return new Answer(Say.ASK, reason, shown);
    }
}
