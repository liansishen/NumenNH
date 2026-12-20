package com.liansishen.numen.api.sdk;

@Doc("A dropped item lying on the ground: an Entity with what it is.")
public record ItemInfo(@Flatten EntityInfo entity, @Doc("The item id, minecraft:iron_ingot.") String item,
    @Doc("How many.") int count, @Doc("Ticks before anyone can pick it up; 0 = now.") int pickupDelay) implements Seen {}
