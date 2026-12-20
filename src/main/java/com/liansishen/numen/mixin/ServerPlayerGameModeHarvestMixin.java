package com.liansishen.numen.mixin;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.management.ItemInWorldManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.liansishen.numen.api.entity.Harvest;

/**
 * 包住 {@code ItemInWorldManager.tryHarvestBlock}，把挖掘生成的掉落物归属到 {@link Harvest}。
 */
@Mixin(ItemInWorldManager.class)
public abstract class ServerPlayerGameModeHarvestMixin {

    @Shadow
    public EntityPlayerMP thisPlayerMP;

    @Inject(method = "tryHarvestBlock", at = @At("HEAD"))
    private void numen$breakStarts(int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        Harvest.breakStarts(this.thisPlayerMP);
    }

    @Inject(method = "tryHarvestBlock", at = @At("RETURN"))
    private void numen$breakEnds(int x, int y, int z, CallbackInfoReturnable<Boolean> cir) {
        Harvest.breakEnds();
    }
}
