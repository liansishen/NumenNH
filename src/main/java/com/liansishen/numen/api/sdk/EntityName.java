package com.liansishen.numen.api.sdk;

import net.minecraft.entity.Entity;

@FunctionalInterface
public interface EntityName {

    String name(Entity entity);
}
