package com.liansishen.numen.mixin;

import net.minecraft.entity.projectile.EntityFishHook;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 1.7.10 {@link EntityFishHook} 咬钩倒计时访问器（SRG 字段 {@code field_146045_ax}，大于 0 时收线有效）。
 */
@Mixin(EntityFishHook.class)
public interface FishingHookAccessor {

    @Accessor("field_146045_ax")
    int numen$getNibble();
}
