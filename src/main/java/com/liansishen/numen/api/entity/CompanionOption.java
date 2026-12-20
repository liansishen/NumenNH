package com.liansishen.numen.api.entity;

import java.util.List;

/**
 * 主人替一只同伴选的一项设置声明。
 */
public record CompanionOption(String id, String nameKey, String icon, List<Choice> choices, String fallback) {

    public record Choice(String id, String nameKey) {}

    public CompanionOption {
        choices = List.copyOf(choices);
        if (!id.matches("[a-z][a-z0-9_]*\\.[a-z0-9_]+")) {
            throw new IllegalArgumentException("companion option id must be <namespace>.<name> in lower case: " + id);
        }
        if (choices.isEmpty() || choices.stream().noneMatch(c -> c.id().equals(fallback))) {
            throw new IllegalArgumentException(
                "companion option " + id + " needs choices, and its default must be one of them");
        }
    }

    public boolean offers(String choiceId) {
        return this.choices.stream().anyMatch(c -> c.id().equals(choiceId));
    }
}
