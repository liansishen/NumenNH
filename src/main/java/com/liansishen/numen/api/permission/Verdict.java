package com.liansishen.numen.api.permission;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.permission.Merge;
import com.liansishen.numen.permission.Tier;

public record Verdict(Tier tier, Merge.Step step, String cause, IChatComponent shown) {

    private static final Verdict ALLOW = new Verdict(Tier.ALLOW, Merge.Step.TIER, "", McText.literal(""));

    public static Verdict allow() {
        return ALLOW;
    }

    public static Verdict allow(Merge.Step step) {
        return new Verdict(Tier.ALLOW, step, "", McText.literal(""));
    }

    public static Verdict deny(String cause) {
        return new Verdict(Tier.DENY, Merge.Step.TIER, cause, McText.literal(cause));
    }

    public boolean allowed() {
        return this.tier == Tier.ALLOW;
    }

    public boolean denies() {
        return this.tier == Tier.DENY;
    }

    public boolean asks() {
        return this.tier == Tier.ASK;
    }

    public String reason() {
        return switch (this.tier) {
            case ALLOW -> "";
            case DENY -> this.cause;
            case ASK -> this.cause + ": needs the owner's consent";
        };
    }
}
