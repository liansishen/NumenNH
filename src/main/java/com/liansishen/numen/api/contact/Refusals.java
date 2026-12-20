package com.liansishen.numen.api.contact;

import java.util.Optional;

import com.liansishen.numen.api.social.Refusal;

public final class Refusals {

    private Refusals() {}

    public static Optional<Refusal> in(Throwable failed) {
        for (Throwable cause = failed; cause != null; cause = cause.getCause()) {
            if (cause instanceof Refusal refusal) {
                return Optional.of(refusal);
            }
        }
        return Optional.empty();
    }

    public static String say(Refusal refusal, String typed) {
        return switch (refusal.reason()) {
            case UNKNOWN_CHAT -> "\"" + typed + "\" is not one of your contacts. ListContacts shows them.";
            case NOT_A_MEMBER -> "You are no longer in that chat. ListContacts shows the contacts you have.";
            case INVALID_TARGET -> "\"" + typed + "\" matches more than one of your contacts. ListContacts shows them with their full ids.";
            case NOT_A_GROUP -> "\"everyone\" only works in a group; this chat has just the one other contact.";
            case RELAY_LIMIT_REACHED -> "This exchange has gone several messages between companions without a person. "
                + "It stops here: tell your owner what is going on.";
            default -> throw new IllegalStateException("a refusal the contact tools do not expect: " + refusal.reason(), refusal);
        };
    }
}
