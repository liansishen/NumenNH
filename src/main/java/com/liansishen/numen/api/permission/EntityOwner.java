package com.liansishen.numen.api.permission;

import java.util.UUID;

import net.minecraft.entity.Entity;

@FunctionalInterface
public interface EntityOwner {

    UUID owner(Entity entity);
}
