package com.liansishen.numen.mixin;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 在 {@code EntityItem.onCollideWithPlayer} 入口感知假人因背包已满而无法拾取的掉落物。
 */
@Mixin(EntityItem.class)
public abstract class ItemEntityTouchMixin {

    @Shadow
    public int delayBeforeCanPickup;

    @Shadow
    public int age;

    @Inject(method = "onCollideWithPlayer", at = @At("HEAD"))
    private void numen$onTouch(EntityPlayer entityIn, CallbackInfo ci) {
        EntityItem self = (EntityItem) (Object) this;
        if (!self.worldObj.isRemote && this.delayBeforeCanPickup <= 0 && entityIn instanceof NumenPlayer np) {
            String owner = self.func_145798_i();
            if (owner == null || self.lifespan - this.age <= 200 || owner.equals(entityIn.getCommandSenderName())) {
                np.touchedItem(self);
            }
        }
    }
}
