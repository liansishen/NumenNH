package com.liansishen.numen.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.liansishen.numen.api.entity.Harvest;

/**
 * 在服务端 {@code World.spawnEntityInWorld} 成功加入实体时通知 {@link Harvest} 记录掉落物。
 */
@Mixin(World.class)
public abstract class ServerLevelHarvestMixin {

    @Shadow
    public boolean isRemote;

    @Inject(method = "spawnEntityInWorld", at = @At("RETURN"))
    private void numen$onSpawnEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!this.isRemote && cir.getReturnValueZ()) {
            Harvest.added(entity);
        }
    }
}
