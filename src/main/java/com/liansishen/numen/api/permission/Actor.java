package com.liansishen.numen.api.permission;

import java.util.Set;
import java.util.UUID;

public record Actor(UUID id, String name, UUID owner, Set<UUID> siblings) {

    public static final Actor NOBODY = new Actor(null, null, null);

    public Actor {
        siblings = Set.copyOf(siblings);
    }

    public Actor(UUID id, String name, UUID owner) {
        this(id, name, owner, Set.of());
    }

    public static Actor of(UUID id) {
        return new Actor(id, null, null);
    }
}
