package com.liansishen.numen.plugins.minecraft.combat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.item.EntityEnderCrystal;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.IMob;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.sdk.NearbyEntities;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Threat;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goals;

/**
 * 1.7.10 威胁半径计算（基于碰撞箱宽度、苦力怕引信、末影水晶爆炸范围）。
 */
public final class Menace {

    private static final double CREEPER_BLAST_RADIUS = 3.0;
    private static final double CRYSTAL_BLAST_RADIUS = 6.0;
    private static final double MOB_ATTACK_REACH = Math.sqrt(2.04) - 0.6;
    private static final double CELL_SLACK = Math.sqrt(2.0) / 2.0;

    public static final double FLEE_DISTANCE = 32.0;

    private Menace() {}

    public static boolean explodes(Entity entity) {
        return entity instanceof EntityCreeper || entity instanceof EntityEnderCrystal;
    }

    public static boolean armed(Entity entity) {
        return entity instanceof EntityEnderCrystal || fusing(entity);
    }

    public static boolean threatens(Entity foe, Entity self) {
        if (hostile(foe) || explodes(foe)) {
            return true;
        }
        return foe instanceof EntityLiving mob && mob.getAttackTarget() == self;
    }

    public static boolean fusing(Entity entity) {
        return entity instanceof EntityCreeper creeper
            && (creeper.getCreeperState() > 0 || creeper.func_146078_ca());
    }

    public static double dangerRadius(Entity foe, Entity self) {
        return rawDangerRadius(foe, self) + CELL_SLACK;
    }

    public static double rawDangerRadius(Entity foe, Entity self) {
        if (!threatens(foe, self)) {
            return 0.0;
        }
        if (armed(foe)) {
            return blastSpanOf(foe);
        }
        return strikeRangeOf(foe, self);
    }

    public static double strikeRangeOf(Entity attacker, Entity victim) {
        double perAxis = attacker.width / 2.0 + MOB_ATTACK_REACH + victim.width / 2.0;
        return perAxis * Math.sqrt(2.0);
    }

    public static double blastSpanOf(Entity entity) {
        if (entity instanceof EntityCreeper creeper) {
            return (creeper.getPowered() ? CREEPER_BLAST_RADIUS * 2.0 : CREEPER_BLAST_RADIUS) * 2.0;
        }
        return entity instanceof EntityEnderCrystal ? CRYSTAL_BLAST_RADIUS * 2.0 : 0.0;
    }

    public static boolean hostile(Entity entity) {
        return entity instanceof IMob || entity instanceof EntityDragon || entity instanceof EntityWither;
    }

    public static List<EntityLiving> hostilesAround(Entity self, double radius) {
        return NearbyEntities.within(self, radius, EntityLiving.class, m -> hostile(m) && m.isEntityAlive());
    }

    public static List<Threat> field(EntityLivingBase victim, Iterable<? extends Entity> mobs) {
        List<Threat> threats = new ArrayList<>();
        for (Entity mob : mobs) {
            if (mob != null && mob.isEntityAlive()) {
                threats.add(new Threat(mob.posX, mob.posY, mob.posZ, rawDangerRadius(mob, victim)));
            }
        }
        return threats;
    }

    public static List<Threat> dangers(EntityLivingBase self, double radius) {
        List<Threat> out = new ArrayList<>();
        for (EntityLiving mob : hostilesAround(self, radius)) {
            out.add(new Threat(mob.posX, mob.posY, mob.posZ, dangerRadius(mob, self)));
        }
        return out;
    }

    public static boolean tooClose(Entity foe, EntityLivingBase self) {
        Threat threat = new Threat(foe.posX, foe.posY, foe.posZ, dangerRadius(foe, self));
        BlockPos pos = BlockPos.of(self.posX, self.posY, self.posZ);
        return !Goals.awayFrom(List.of(threat)).contains(pos.x(), pos.y(), pos.z(), null);
    }
}
