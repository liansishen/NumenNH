package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;

public final class NearbyEntities {

    public static final double RADIUS = 16.0;

    private NearbyEntities() {}

    @SuppressWarnings("unchecked")
    public static <T extends Entity> List<T> within(Entity self, double radius, Class<T> type,
        Predicate<? super T> filter) {
        double radiusSqr = radius * radius;
        AxisAlignedBB box = self.boundingBox.expand(radius, radius, radius);
        List<?> candidates = self.worldObj.getEntitiesWithinAABB(type, box);
        List<T> out = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            T entity = (T) candidates.get(i);
            if (entity != self && self.getDistanceSqToEntity(entity) <= radiusSqr && filter.test(entity)) {
                out.add(entity);
            }
        }
        return out;
    }
}
