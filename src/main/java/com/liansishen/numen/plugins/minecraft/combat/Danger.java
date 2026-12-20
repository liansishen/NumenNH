package com.liansishen.numen.plugins.minecraft.combat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.Permission;
import com.liansishen.numen.api.sdk.NearbyEntities;

/**
 * 「谁在逼她」的唯一判据（1.7.10）。
 */
public final class Danger {

    public static final double RADIUS = NearbyEntities.RADIUS;

    private Danger() {}

    public static boolean afterHer(EntityLiving mob, EntityLivingBase her) {
        return mob.getAttackTarget() == her || mob == her.getAITarget();
    }

    public static List<EntityLiving> after(NumenPlayer her, double radius) {
        List<EntityLiving> out = new ArrayList<>();
        for (EntityLiving mob : hostilesAndLastAttacker(her, radius)) {
            if (afterHer(mob, her) && permitted(her, mob)) {
                out.add(mob);
            }
        }
        return out;
    }

    public static List<EntityLiving> dangersAmong(NumenPlayer her, List<EntityLiving> after) {
        List<EntityLiving> out = new ArrayList<>();
        for (EntityLiving mob : after) {
            if (mob == her.getAITarget() || Menace.tooClose(mob, her)) {
                out.add(mob);
            }
        }
        return out;
    }

    public static List<EntityLiving> hostilesAndLastAttacker(NumenPlayer her, double radius) {
        List<EntityLiving> mobs = new ArrayList<>(Menace.hostilesAround(her, radius));
        if (her.getAITarget() instanceof EntityLiving last && Menace.hostile(last) && last.isEntityAlive()
            && !mobs.contains(last)) {
            mobs.add(last);
        }
        return mobs;
    }

    private static boolean permitted(NumenPlayer her, EntityLiving mob) {
        return Permission.judge(her, Action.attack(mob)).allowed();
    }
}
