package com.liansishen.numen.plugins.minecraft.pathing.util;

import net.minecraft.block.material.Material;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;

/**
 * 1.7.10 服务端 {@link EntityPlayerMP} 坐标/速度/状态读取辅助。
 *
 * <p>1.7.10 服务端玩家的 {@code posY} 与 {@code boundingBox.minY} 在正常站立时一致，优先读 {@code boundingBox.minY}
 * 以规避客户端/服务端 eyeHeight 偏移差异。
 */
public final class Entities17 {

    public static final double DEFAULT_GRAVITY = 0.08D;

    private Entities17() {}

    public static double feetY(EntityPlayerMP entity) {
        if (entity.boundingBox != null) {
            return entity.boundingBox.minY;
        }
        return entity.posY;
    }

    public static Vec3d position(EntityPlayerMP entity) {
        return new Vec3d(entity.posX, feetY(entity), entity.posZ);
    }

    public static Vec3d velocity(EntityPlayerMP entity) {
        return new Vec3d(entity.motionX, entity.motionY, entity.motionZ);
    }

    public static BlockPos cell(EntityPlayerMP entity) {
        return BlockPos.of(entity.posX, feetY(entity), entity.posZ);
    }

    public static double moveSpeed(EntityPlayerMP entity) {
        IAttributeInstance attr = entity.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        if (attr != null) {
            return attr.getAttributeValue();
        }
        return entity.getAIMoveSpeed();
    }

    public static boolean isEyeInWater(EntityPlayerMP entity) {
        return entity.isInsideOfMaterial(Material.water);
    }

    public static boolean isClimbing(EntityPlayerMP entity) {
        return entity.isOnLadder();
    }
}
